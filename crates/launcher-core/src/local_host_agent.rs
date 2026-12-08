//! Protocol v1: opaque Minecraft bytes, authenticated server-scoped loopback sockets.
use crate::{
    diagnostics::MutexExt,
    local_host::{AgentCredential, LocalHost, ServerSettings},
    security::redact,
    spudzware_account::{tunnel_url, PROTOCOL_VERSION},
    tasks, Launcher,
};
use anyhow::{bail, ensure, Context, Result};
use futures_util::{FutureExt, SinkExt, StreamExt};
use serde::Deserialize;
use serde_json::{json, Value};
use std::{
    collections::{HashMap, HashSet, VecDeque},
    sync::{Arc, Weak},
    time::Duration,
};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::TcpSocket,
    sync::{mpsc, watch, OwnedSemaphorePermit, Semaphore},
};
use tokio_tungstenite::{
    tungstenite::{protocol::WebSocketConfig, Message},
    WebSocketStream,
};
use zeroize::Zeroizing;

const MAX_MESSAGE: usize = 8 * 1024 * 1024;
const QUEUED_BYTES: usize = 8 * 1024 * 1024;
const MAX_CONNECTIONS: usize = 1024;
const MAX_ID: usize = 256;
fn connection_error(error:tokio_tungstenite::tungstenite::Error)->anyhow::Error {
    if let tokio_tungstenite::tungstenite::Error::Http(response)=&error {
        let status=response.status().as_u16();
        if [401,403,404].contains(&status){return crate::spudzware_account::ServiceError::relay_rejected(status).into();}
    }
    anyhow::anyhow!("Could not establish the authenticated SPUDZWARE tunnel")
}
fn connection_id(id: &str) -> Result<()> {
    ensure!(
        !id.is_empty() && id.len() <= MAX_ID && !id.chars().any(char::is_control),
        "Invalid tunnel connection ID"
    );
    Ok(())
}
pub fn encode_frame(id: &str, payload: &[u8]) -> Result<Vec<u8>> {
    connection_id(id)?;
    ensure!(
        payload.len() + id.len() + 2 <= MAX_MESSAGE,
        "Tunnel data frame exceeds the size limit"
    );
    let mut frame = Vec::with_capacity(2 + id.len() + payload.len());
    frame.extend_from_slice(&(id.len() as u16).to_be_bytes());
    frame.extend_from_slice(id.as_bytes());
    frame.extend_from_slice(payload);
    Ok(frame)
}
pub fn decode_frame(frame: &[u8]) -> Result<(&str, &[u8])> {
    ensure!(
        frame.len() >= 3 && frame.len() <= MAX_MESSAGE,
        "Malformed tunnel binary frame"
    );
    let length = u16::from_be_bytes([frame[0], frame[1]]) as usize;
    ensure!(
        length > 0 && length <= MAX_ID && 2 + length <= frame.len(),
        "Malformed tunnel connection ID length"
    );
    let id =
        std::str::from_utf8(&frame[2..2 + length]).context("Tunnel connection ID is not UTF-8")?;
    connection_id(id)?;
    Ok((id, &frame[2 + length..]))
}
pub fn reconnect_delay(attempt: u32, jitter: u64) -> Duration {
    Duration::from_millis(
        (1000u64.saturating_mul([1u64, 2, 4, 8, 15, 30][attempt.min(5) as usize]) + jitter % 1000)
            .min(30000),
    )
}
struct Payload {
    bytes: Vec<u8>,
    _permit: OwnedSemaphorePermit,
}
struct Outbound {
    message: Message,
    _permit: Option<OwnedSemaphorePermit>,
    close_after: bool,
}
impl Outbound {
    fn control(value: Value) -> Self {
        Self {
            message: Message::Text(value.to_string().into()),
            _permit: None,
            close_after: false,
        }
    }
}
struct SocketHandle {
    generation: uuid::Uuid,
    incoming: mpsc::Sender<Payload>,
    task: tokio::task::JoinHandle<()>,
}
struct SocketEnding {
    id: String,
    generation: uuid::Uuid,
}
impl Drop for SocketHandle {
    fn drop(&mut self) {
        self.task.abort();
    }
}
pub struct Multiplexer {
    sockets: HashMap<String, SocketHandle>,
    budget: Arc<Semaphore>,
    outbound: mpsc::Sender<Outbound>,
    finished: mpsc::Sender<SocketEnding>,
}
impl Drop for Multiplexer {
    fn drop(&mut self) {
        self.sockets.clear();
    }
}
impl Multiplexer {
    fn new(outbound: mpsc::Sender<Outbound>, finished: mpsc::Sender<SocketEnding>) -> Self {
        Self {
            sockets: HashMap::new(),
            budget: Arc::new(Semaphore::new(QUEUED_BYTES)),
            outbound,
            finished,
        }
    }
    async fn open(&mut self, id: &str, port: u16) -> Result<()> {
        connection_id(id)?;
        ensure!(port >= 1024, "Invalid owned server loopback port");
        ensure!(
            !self.sockets.contains_key(id),
            "Duplicate tunnel connection ID"
        );
        ensure!(
            self.sockets.len() < MAX_CONNECTIONS,
            "This PC reached its safe tunnel connection capacity"
        );
        let socket = TcpSocket::new_v4()?;
        socket.set_recv_buffer_size(65536)?;
        socket.set_send_buffer_size(65536)?;
        let socket = tokio::time::timeout(
            Duration::from_secs(3),
            socket.connect(([127, 0, 0, 1], port).into()),
        )
        .await
        .context("The local Minecraft server did not accept the player connection")??;
        socket.set_nodelay(true)?;
        let (mut read, mut write) = socket.into_split();
        let (send, mut receive) = mpsc::channel::<Payload>(8);
        let outbound = self.outbound.clone();
        let budget = self.budget.clone();
        let finished = self.finished.clone();
        let key = id.to_owned();
        let generation = uuid::Uuid::new_v4();
        let task = tokio::spawn(async move {
            let result=async {
                let mut buffer=vec![0u8;16384];
                loop {tokio::select! {
                    count=read.read(&mut buffer)=>{
                        let count=count?;if count==0{break;}
                        let permit=budget.clone().acquire_many_owned(count as u32).await?;
                        let frame=encode_frame(&key,&buffer[..count])?;
                        outbound.send(Outbound{message:Message::Binary(frame.into()),_permit:Some(permit),close_after:false}).await
                            .map_err(|_|anyhow::anyhow!("Tunnel writer stopped"))?;
                    },
                    payload=receive.recv()=>{
                        if let Some(payload)=payload{
                            tokio::time::timeout(Duration::from_secs(10),write.write_all(&payload.bytes)).await
                                .context("Player connection stopped accepting data")??;
                        }else{break;}
                    }
                }}
                Ok::<_,anyhow::Error>(())
            }.await;
            let _ = result; // Per-player failures never terminate the agent or another socket.
            let _ = tokio::time::timeout(
                Duration::from_secs(2),
                outbound.send(Outbound::control(
                    json!({"type":"tcp_close","connectionId":key}),
                )),
            )
            .await;
            let _ = finished
                .send(SocketEnding {
                    id: key,
                    generation,
                })
                .await;
        });
        self.sockets.insert(
            id.into(),
            SocketHandle {
                generation,
                incoming: send,
                task,
            },
        );
        Ok(())
    }
    fn close(&mut self, id: &str) {
        self.sockets.remove(id);
    }
    fn finish(&mut self, ending: &SocketEnding) {
        // A queued completion belongs to the socket that produced it. The
        // remote peer may already have closed and reopened the same wire ID.
        if self
            .sockets
            .get(&ending.id)
            .is_some_and(|socket| socket.generation == ending.generation)
        {
            self.close(&ending.id);
        }
    }
    fn data(&mut self, id: &str, payload: &[u8]) -> Result<()> {
        let socket = self
            .sockets
            .get(id)
            .context("Unknown tunnel connection ID")?;
        if payload.is_empty() {
            return Ok(());
        }
        let permit = self
            .budget
            .clone()
            .try_acquire_many_owned(payload.len() as u32)
            .context("Player traffic exceeded this PC's bounded tunnel buffer")?;
        socket
            .incoming
            .try_send(Payload {
                bytes: payload.to_vec(),
                _permit: permit,
            })
            .map_err(|_| anyhow::anyhow!("Player connection is too slow to accept more data"))?;
        Ok(())
    }
}
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Control {
    #[serde(rename = "type")]
    kind: String,
    #[serde(default)]
    connection_id: Option<String>,
    #[serde(default)]
    server_id: Option<String>,
    #[serde(default)]
    hostname: Option<String>,
    #[serde(default)]
    protocol_version: Option<u32>,
    #[serde(default)]
    command_id: Option<String>,
    #[serde(default)]
    action: Option<String>,
    #[serde(default)]
    settings: Option<Value>,
}
pub fn spawn(
    host: Arc<LocalHost>,
    app: Weak<Launcher>,
    id: String,
    credential: AgentCredential,
    mut cancel: watch::Receiver<bool>,
) {
    tokio::spawn(async move {
        let mut next = Some(credential);
        let mut attempt = 0u32;
        loop {
            if *cancel.borrow() {
                break;
            }
            host.change(&id, |s| {
                s.tunnel_status = if attempt == 0 {
                    "connecting"
                } else {
                    "reconnecting"
                }
                .into()
            });
            let connection_cancel = cancel.clone();
            let connected_at = std::time::Instant::now();
            let connection = async {
                let credential = if let Some(c) = next.take() {
                    c
                } else {
                    host.agent_credential(&id).await?
                };
                let token = Zeroizing::new(credential.token);
                let url = tunnel_url(
                    &credential.websocket_url,
                    &token,
                    credential.protocol_version,
                )?;
                let config = WebSocketConfig::default()
                    .max_message_size(Some(MAX_MESSAGE))
                    .max_frame_size(Some(MAX_MESSAGE))
                    .write_buffer_size(16384)
                    .max_write_buffer_size(512 * 1024);
                let (socket, _) = tokio::time::timeout(
                    Duration::from_secs(20),
                    tokio_tungstenite::connect_async_with_config(url.as_str(), Some(config), false),
                )
                .await
                .map_err(|_| anyhow::anyhow!("SPUDZWARE tunnel connection timed out"))?
                .map_err(connection_error)?;
                session(socket, host.clone(), app.clone(), &id, connection_cancel).await
            };
            let result = tokio::select! {
                result=std::panic::AssertUnwindSafe(connection).catch_unwind()=>result.unwrap_or_else(|_|Err(anyhow::anyhow!("The hosting tunnel recovered from an internal error"))),
                _=cancel.changed()=>break,
            };
            if *cancel.borrow() {
                break;
            }
            let terminal = result
                .as_ref()
                .err()
                .and_then(|e| e.downcast_ref::<crate::spudzware_account::ServiceError>())
                .map(|e| [401, 403, 404].contains(&e.status))
                .unwrap_or(false);
            if terminal {
                host.change(&id,|s|{s.tunnel_status="unauthorized".into();s.message=Some("The hosting account or public route is no longer authorized. Reconnect your SPUDZWARE account or review this server. The local Java process remains under Stop controls.".into());});
                break;
            }
            if connected_at.elapsed() > Duration::from_secs(60) {
                attempt = 0;
            }
            host.change(&id, |s| {
                s.tunnel_status = "reconnecting".into();
                s.message = result.err().map(|e| redact(&e.to_string(), &[]));
            });
            let random = uuid::Uuid::new_v4();
            let jitter = u16::from_be_bytes([random.as_bytes()[0], random.as_bytes()[1]]) as u64;
            let delay = reconnect_delay(attempt, jitter);
            attempt = attempt.saturating_add(1);
            tokio::select! {_=tokio::time::sleep(delay)=>{},_=cancel.changed()=>break}
            // Each reconnect requests a fresh short-lived agent token from ServerPC.
        }
        host.agents.recover().remove(&id);
        host.change(&id, |s| {if s.tunnel_status!="unauthorized"{s.tunnel_status = "disconnected".into();}});
    });
}
async fn session<S>(
    socket: WebSocketStream<S>,
    host: Arc<LocalHost>,
    app: Weak<Launcher>,
    id: &str,
    cancel: watch::Receiver<bool>,
) -> Result<()>
where
    S: tokio::io::AsyncRead + tokio::io::AsyncWrite + Unpin + Send + 'static,
{
    session_with_welcome_deadline(socket, host, app, id, cancel, Duration::from_secs(20)).await
}
async fn session_with_welcome_deadline<S>(
    socket: WebSocketStream<S>,
    host: Arc<LocalHost>,
    app: Weak<Launcher>,
    id: &str,
    mut cancel: watch::Receiver<bool>,
    welcome_timeout: Duration,
) -> Result<()>
where
    S: tokio::io::AsyncRead + tokio::io::AsyncWrite + Unpin + Send + 'static,
{
    let (mut sink, mut stream) = socket.split();
    let (outbound, mut output) = mpsc::channel::<Outbound>(64);
    let (finished, mut endings) = mpsc::channel::<SocketEnding>(MAX_CONNECTIONS);
    let mut sockets = Multiplexer::new(outbound.clone(), finished);
    let (commands, mut command_queue) = mpsc::channel::<Control>(16);
    let writer_host = host.clone();
    let writer_id = id.to_owned();
    let mut events = host.events.subscribe();
    let (writer_done, mut writer_status) = mpsc::channel::<Result<()>>(1);
    let mut writer_cancel = cancel.clone();
    let writer = tokio::spawn(async move {
        let result=async {
            let mut heartbeat=tokio::time::interval(Duration::from_secs(15));
            heartbeat.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);
            loop {
                let message=tokio::select!{
                    item=output.recv()=>match item{Some(item)=>item,None=>break},
                    _=heartbeat.tick()=>Outbound::control(json!({"type":"heartbeat","telemetry":writer_host.state(&writer_id)?.telemetry})),
                    event=events.recv()=>{
                        if let Ok(event)=event {
                            if event.topic=="local-host"&&event.data["server"]["id"].as_str()==Some(&writer_id) {
                                let state=writer_host.state(&writer_id)?;
                                Outbound::control(json!({"type":"server_state","status":state.server_status,"telemetry":state.telemetry}))
                            }else{continue;}
                        }else{continue;}
                    },
                    _=writer_cancel.changed()=>break,
                };
                let send_ping=message.message.is_text();
                tokio::time::timeout(Duration::from_secs(10),sink.send(message.message)).await
                    .context("The tunnel stopped accepting traffic")?
                    .map_err(|_|anyhow::anyhow!("SPUDZWARE tunnel disconnected"))?;
                if send_ping {
                    tokio::time::timeout(Duration::from_secs(10),sink.send(Message::Ping(Vec::new().into()))).await
                        .context("Tunnel keepalive timed out")?.map_err(|_|anyhow::anyhow!("Tunnel keepalive failed"))?;
                }
                if message.close_after{writer_host.disconnect_agent(&writer_id);break;}
            }
            let _=tokio::time::timeout(Duration::from_secs(2),sink.close()).await;Ok::<_,anyhow::Error>(())
        }.await;
        let _ = writer_done.send(result).await;
    });
    let worker_host = host.clone();
    let worker_id = id.to_owned();
    let command_output = outbound.clone();
    let worker = tokio::spawn(async move {
        let mut remembered = HashSet::new();
        let mut history = VecDeque::new();
        while let Some(command) = command_queue.recv().await {
            let command_id = command.command_id.clone().unwrap_or_default();
            let action = command.action.clone().unwrap_or_default();
            // Duplicate command IDs cannot restart/start a server twice.
            if remembered.contains(&command_id) {
                continue;
            }
            remembered.insert(command_id.clone());
            history.push_back(command_id.clone());
            if history.len() > 128 {
                if let Some(old) = history.pop_front() {
                    remembered.remove(&old);
                }
            }
            let result =
                std::panic::AssertUnwindSafe(execute(&worker_host, &app, &worker_id, &command))
                    .catch_unwind()
                    .await
                    .unwrap_or_else(|_| Err(anyhow::anyhow!("The hosting command failed safely")));
            let ok = result.is_ok();
            let message = match result {
                Ok(message) => message,
                Err(e) => redact(&format!("{e:#}"), &[]).chars().take(500).collect(),
            };
            worker_host.change(&worker_id, |s| s.message = Some(message.clone()));
            let mut reply = Outbound::control(
                json!({"type":"command_result","commandId":command_id,"action":action,"ok":ok,"message":message}),
            );
            reply.close_after = ok && action == "stop";
            if command_output.send(reply).await.is_err() {
                break;
            }
            if ok && action == "stop" {
                break;
            }
        }
    });
    // Aborting the session also aborts every writer and command worker.
    struct Abort(tokio::task::JoinHandle<()>);
    impl Drop for Abort {
        fn drop(&mut self) {
            self.0.abort();
        }
    }
    let _writer = Abort(writer);
    let _worker = Abort(worker);
    let mut welcomed = false;
    let welcome_deadline = tokio::time::sleep(welcome_timeout);
    tokio::pin!(welcome_deadline);
    let result=async {
        loop {tokio::select!{
            _=&mut welcome_deadline, if !welcomed=>bail!("SPUDZWARE tunnel authentication timed out before ServerPC welcomed this server"),
            _=cancel.changed()=>break,
            result=writer_status.recv()=>{result.context("Tunnel writer stopped")??;break;},
            ended=endings.recv()=>{if let Some(id)=ended{sockets.finish(&id);}},
            message=tokio::time::timeout(Duration::from_secs(45),stream.next())=>{
                let message=message.context("SPUDZWARE tunnel stopped responding")?.context("SPUDZWARE tunnel disconnected")?
                    .map_err(|_|anyhow::anyhow!("SPUDZWARE tunnel disconnected"))?;
                match message {
                    Message::Binary(frame)=>{
                        ensure!(welcomed,"ServerPC has not authenticated the tunnel server");
                        let (key,payload)=decode_frame(&frame)?;
                        if sockets.data(key,payload).is_err(){
                            sockets.close(key);outbound.send(Outbound::control(json!({"type":"tcp_close","connectionId":key}))).await?;
                        }
                    },
                    Message::Text(text)=>{
                        ensure!(text.len()<=65536,"Tunnel control message is too large");
                        let command:Control=serde_json::from_str(&text).context("Malformed tunnel control message")?;
                        match command.kind.as_str() {
                            "welcome"=>{
                                ensure!(command.protocol_version==Some(PROTOCOL_VERSION),"Unsupported tunnel protocol version");
                                validate_control(&host,id,&command)?;
                                apply_settings(&host,id,&command).await?;welcomed=true;host.change(id,|s|{s.tunnel_status="connected".into();s.message=None;});
                            },
                            "settings_update"=>{ensure!(welcomed,"Tunnel welcome is missing");validate_control(&host,id,&command)?;apply_settings(&host,id,&command).await?;},
                            "command"=>{
                                ensure!(welcomed,"Tunnel welcome is missing");
                                validate_control(&host,id,&command)?;
                                let command_id=command.command_id.as_deref().context("Missing command identity")?;
                                connection_id(command_id)?;
                                if let Err(error)=commands.try_send(command) {
                                    let command=error.into_inner();outbound.send(Outbound::control(json!({"type":"command_result","commandId":command.command_id,"action":command.action,"ok":false,"message":"This PC is busy finishing another hosting command. Try again shortly."}))).await?;
                                }
                            },
                            "tcp_open"=>{
                                ensure!(welcomed,"Tunnel welcome is missing");let key=command.connection_id.as_deref().context("Missing connection ID")?;
                                let state=host.state(id)?;let handle=host.processes.recover().get(id).cloned();
                                let result=if state.server_status=="online" {if let Some(handle)=handle {sockets.open(key,handle.port).await}else{Err(anyhow::anyhow!("Local server is offline"))}}else{Err(anyhow::anyhow!("Local server is not ready"))};
                                if result.is_err(){outbound.send(Outbound::control(json!({"type":"tcp_close","connectionId":key}))).await?;}
                            },
                            "tcp_close"=>{if let Some(key)=command.connection_id{connection_id(&key)?;sockets.close(&key);}},
                            "notice"=>{}, // Never display unvalidated or potentially secret-bearing remote notices.
                            _=>bail!("Unsupported ServerPC tunnel control message"),
                        }
                    },
                    Message::Ping(bytes)=>{outbound.send(Outbound{message:Message::Pong(bytes),_permit:None,close_after:false}).await?;},
                    Message::Pong(_)=>{},
                    Message::Close(frame)=>{
                        if let Some(frame)=frame {
                            let code:u16=frame.code.into();
                            if [4000,4001].contains(&code) {
                                host.change(id,|s|s.message=Some(if code==4000 {"ServerPC replaced this tunnel with a newer launcher connection."}else{"ServerPC removed this public server route."}.into()));
                                host.disconnect_agent(id);
                            }
                        }
                        break;
                    },
                    _=>{},
                }
            }
        }}
        Ok::<_,anyhow::Error>(())
    }.await;
    // Drop aborts all socket workers; their owned TCP halves close on the next runtime poll.
    drop(sockets);
    result
}
fn validate_control(host: &LocalHost, id: &str, command: &Control) -> Result<()> {
    ensure!(
        command.server_id.as_deref() == Some(id),
        "Tunnel control message belongs to a different server"
    );
    let hostname = command
        .hostname
        .as_deref()
        .context("Tunnel control message has no hostname")?;
    crate::local_host::validate_hostname(hostname)?;
    let _ = host.state(id)?;
    Ok(())
}
async fn apply_settings(host: &LocalHost, id: &str, command: &Control) -> Result<()> {
    if let Some(value) = &command.settings {
        if value.as_object().map(|o| o.is_empty()).unwrap_or(false) {
            return Ok(());
        }
        let settings: ServerSettings =
            serde_json::from_value(value.clone()).context("Invalid pushed server settings")?;
        settings.validate()?;
        let mut state = host.state(id)?;
        state.server.settings = settings;
        if let Some(hostname) = &command.hostname {
            state.server.hostname = hostname.clone();
            state.server.subdomain = hostname.trim_end_matches(".spudzware.net").into();
        }
        host.apply_record(state.server, &state.account_id).await?;
    }
    Ok(())
}
async fn execute(
    host: &Arc<LocalHost>,
    app: &Weak<Launcher>,
    id: &str,
    command: &Control,
) -> Result<String> {
    let app = app.upgrade().context("Launcher is shutting down")?;
    let _operation = app.operation_guard().await;
    validate_control(host, id, command)?;
    apply_settings(host, id, command).await?;
    let action = command
        .action
        .as_deref()
        .context("Missing hosting action")?;
    let task = app
        .tasks
        .begin(&format!("remote-host-{action}"), &json!({"id":id}))?;
    let completion = tasks::CompletionGuard::new(task.clone());
    let result = tasks::scope(task.clone(), async {
        match action {
            "start" => {
                crate::local_server::start(app.clone(), id).await?;
                Ok("Paper process started; preparing its world.".into())
            }
            "stop" => {
                crate::local_server::stop(host, id).await?;
                Ok("Paper server stopped after saving its world.".into())
            }
            "restart" => {
                crate::local_server::stop(host, id).await?;
                crate::local_server::start(app.clone(), id).await?;
                Ok("Paper restart started; preparing its world.".into())
            }
            "apply_settings" => {
                let state = host.state(id)?;
                Ok(if state.restart_required {
                    "Restart required to apply these settings."
                } else {
                    "Server settings applied."
                }
                .into())
            }
            "status" => {
                let state = host.state(id)?;
                Ok(format!(
                    "Server: {}; tunnel: {}.",
                    state.server_status, state.tunnel_status
                ))
            }
            _ => bail!("Unsupported hosting command action"),
        }
    })
    .await;
    completion.finish(
        &result
            .as_ref()
            .map(|_| Value::Null)
            .map_err(|e| anyhow::anyhow!("{e:#}")),
    );
    result
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn rejected_relay_handshakes_keep_their_terminal_authentication_status() {
        for status in [401,403,404,503] {
            let response=tokio_tungstenite::tungstenite::http::Response::builder().status(status).body(None).unwrap();
            let error=connection_error(tokio_tungstenite::tungstenite::Error::Http(Box::new(response)));
            let auth=error.downcast_ref::<crate::spudzware_account::ServiceError>();
            if status==503 {assert!(auth.is_none());}else {assert_eq!(auth.unwrap().status,status);}
            assert!(!error.to_string().contains("token="));
        }
    }
    #[test]
    fn wire_frame_preserves_utf8_id_byte_lengths_and_arbitrary_tcp_bytes() {
        let payload = [0, 255, 128, 13, 10, 0, 127];
        for id in ["player-one", "player-two", "雪-🎮"] {
            let frame = encode_frame(id, &payload).unwrap();
            assert_eq!(u16::from_be_bytes([frame[0], frame[1]]) as usize, id.len());
            let (decoded, bytes) = decode_frame(&frame).unwrap();
            assert_eq!(decoded, id);
            assert_eq!(bytes, payload);
        }
    }
    #[test]
    fn malformed_frames_and_excessive_connection_ids_are_rejected() {
        for frame in [
            vec![],
            vec![0],
            vec![0, 0, 1],
            vec![0, 8, 1, 2],
            vec![0, 1, 255],
            vec![0, 1, b'\n'],
        ] {
            assert!(decode_frame(&frame).is_err());
        }
        assert!(encode_frame("", b"x").is_err());
        assert!(encode_frame(&"a".repeat(MAX_ID + 1), b"x").is_err());
        assert!(encode_frame("p", &vec![0; MAX_MESSAGE]).is_err());
    }
    #[test]
    fn reconnect_backoff_has_jitter_and_a_real_upper_bound() {
        assert_eq!(reconnect_delay(0, 0), Duration::from_secs(1));
        assert!(reconnect_delay(1, 500) > reconnect_delay(1, 0));
        assert_eq!(reconnect_delay(100, 999), Duration::from_secs(30));
    }
    #[tokio::test]
    async fn multiple_player_connections_forward_independently_and_disconnect_cleanup_closes_all() {
        let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0))
            .await
            .unwrap();
        let port = listener.local_addr().unwrap().port();
        let (out, mut output) = mpsc::channel(64);
        let (done, _) = mpsc::channel(1024);
        let mut mux = Multiplexer::new(out, done);
        mux.open("alpha", port).await.unwrap();
        let (mut alpha, _) = listener.accept().await.unwrap();
        mux.open("beta", port).await.unwrap();
        let (mut beta, _) = listener.accept().await.unwrap();
        mux.data("alpha", b"raw-alpha").unwrap();
        mux.data("beta", b"raw-beta").unwrap();
        let mut a = [0u8; 9];
        let mut b = [0u8; 8];
        alpha.read_exact(&mut a).await.unwrap();
        beta.read_exact(&mut b).await.unwrap();
        assert_eq!(&a, b"raw-alpha");
        assert_eq!(&b, b"raw-beta");
        alpha.write_all(&[255, 0, 42]).await.unwrap();
        let reply = tokio::time::timeout(Duration::from_secs(2), output.recv())
            .await
            .unwrap()
            .unwrap();
        if let Message::Binary(frame) = reply.message {
            let (id, bytes) = decode_frame(&frame).unwrap();
            assert_eq!(id, "alpha");
            assert_eq!(bytes, [255, 0, 42]);
        } else {
            panic!("expected binary payload");
        }
        mux.close("alpha");
        assert_eq!(
            tokio::time::timeout(Duration::from_secs(2), alpha.read(&mut a))
                .await
                .unwrap()
                .unwrap(),
            0
        );
        mux.data("beta", b"still-ok").unwrap();
        beta.read_exact(&mut b).await.unwrap();
        assert_eq!(&b, b"still-ok");
        drop(mux);
        assert_eq!(
            tokio::time::timeout(Duration::from_secs(2), beta.read(&mut b))
                .await
                .unwrap()
                .unwrap(),
            0
        );
    }
    #[tokio::test]
    async fn a_slow_player_cannot_queue_unbounded_memory() {
        let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0))
            .await
            .unwrap();
        let port = listener.local_addr().unwrap().port();
        let (out, _) = mpsc::channel(64);
        let (done, _) = mpsc::channel(1024);
        let mut mux = Multiplexer::new(out, done);
        mux.open("slow", port).await.unwrap();
        let (_peer, _) = listener.accept().await.unwrap();
        let payload = vec![0; 7 * 1024 * 1024];
        mux.data("slow", &payload).unwrap();
        assert!(mux.data("slow", &payload).is_err());
        assert!(mux.budget.available_permits() <= QUEUED_BYTES);
        drop(mux);
    }
    #[tokio::test]
    async fn regression_late_completion_keeps_the_new_socket_with_the_same_id() {
        let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0))
            .await
            .unwrap();
        let port = listener.local_addr().unwrap().port();
        let (out, _output) = mpsc::channel(64);
        let (done, mut endings) = mpsc::channel(1024);
        let mut mux = Multiplexer::new(out, done);
        mux.open("reused-雪", port).await.unwrap();
        let (old_peer, _) = listener.accept().await.unwrap();
        drop(old_peer);
        let late = tokio::time::timeout(Duration::from_secs(2), endings.recv())
            .await
            .unwrap()
            .unwrap();
        // The remote close/reopen can arrive before the queued old completion.
        mux.close("reused-雪");
        mux.open("reused-雪", port).await.unwrap();
        let (mut new_peer, _) = listener.accept().await.unwrap();
        mux.finish(&late);
        assert!(
            mux.data("reused-雪", b"new-player").is_ok(),
            "A delayed old completion closed the newer socket"
        );
        let mut bytes = [0; 10];
        tokio::time::timeout(Duration::from_secs(2), new_peer.read_exact(&mut bytes))
            .await
            .unwrap()
            .unwrap();
        assert_eq!(&bytes, b"new-player");
        drop(new_peer);
        let current = tokio::time::timeout(Duration::from_secs(2), endings.recv())
            .await
            .unwrap()
            .unwrap();
        mux.finish(&current);
        assert!(
            mux.sockets.is_empty(),
            "The current socket must still clean up"
        );
        assert_eq!(mux.budget.available_permits(), QUEUED_BYTES);
    }
    #[tokio::test]
    async fn serverpc_command_cannot_accept_the_eula_or_control_another_server() {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let id = uuid::Uuid::new_v4().to_string();
        let record = crate::local_host::ServerRecord {
            id: id.clone(),
            name: "Protocol fixture".into(),
            subdomain: "fixture".into(),
            hostname: "fixture.spudzware.net".into(),
            settings: ServerSettings {
                ram_mb: 2048,
                view_distance: 8,
                simulation_distance: 8,
                max_players: 20,
                preferred_local_port: 25565,
                minecraft_version: "1.21.8".into(),
                software: "paper".into(),
                java_args: String::new(),
            },
            status: "offline".into(),
            tunnel_connected: false,
            device_id: None,
        };
        app.local_host
            .apply_record(record, "fixture-account")
            .await
            .unwrap();
        let command:Control=serde_json::from_value(json!({"type":"command","serverId":id,"hostname":"fixture.spudzware.net","commandId":"test-command","action":"start","settings":{}})).unwrap();
        let error = execute(&app.local_host, &Arc::downgrade(&app), &id, &command)
            .await
            .unwrap_err()
            .to_string();
        assert!(error.contains("EULA"));
        assert!(!root
            .path()
            .join("local-servers")
            .join(&id)
            .join("eula.txt")
            .exists());
        assert!(!app.tasks.busy());
        assert_eq!(app.local_host.active(), 0);
        let mut other = command;
        other.server_id = Some(uuid::Uuid::new_v4().to_string());
        assert!(validate_control(&app.local_host, &id, &other).is_err());
    }

    async fn websocket_fixture() -> (tempfile::TempDir, Arc<Launcher>, String) {
        let root = tempfile::tempdir().unwrap();
        let app = Launcher::new(root.path().into()).unwrap();
        let id = uuid::Uuid::new_v4().to_string();
        let record=serde_json::from_value(json!({"id":id,"name":"Socket fixture","subdomain":"socket-fixture","hostname":"socket-fixture.spudzware.net","status":"offline","settings":{"ramMb":2048,"viewDistance":8,"simulationDistance":8,"maxPlayers":20,"preferredLocalPort":25565,"minecraftVersion":"1.21.8","software":"paper","javaArgs":""}})).unwrap();
        app.local_host
            .apply_record(record, "fixture-account")
            .await
            .unwrap();
        (root, app, id)
    }
    #[tokio::test]
    async fn tunnel_welcome_has_an_absolute_deadline_even_with_keepalive_traffic() {
        let (_root, app, id) = websocket_fixture().await;
        let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0))
            .await
            .unwrap();
        let address = listener.local_addr().unwrap();
        let accepted = tokio::spawn(async move {
            let (tcp, _) = listener.accept().await.unwrap();
            tokio_tungstenite::accept_async(tcp).await.unwrap()
        });
        let (client, _) = tokio_tungstenite::connect_async(format!("ws://{address}"))
            .await
            .unwrap();
        let mut server = accepted.await.unwrap();
        let keepalive = tokio::spawn(async move {
            loop {
                if server.send(Message::Ping(Vec::new().into())).await.is_err() {
                    break;
                }
                tokio::time::sleep(Duration::from_millis(5)).await;
            }
        });
        let (_send, receive) = watch::channel(false);
        let result = tokio::time::timeout(
            Duration::from_secs(2),
            session_with_welcome_deadline(
                client,
                app.local_host.clone(),
                Arc::downgrade(&app),
                &id,
                receive,
                Duration::from_millis(50),
            ),
        )
        .await
        .unwrap()
        .unwrap_err();
        keepalive.abort();
        assert!(result.to_string().contains("authentication timed out"));
    }
    #[tokio::test]
    async fn websocket_commands_execute_and_pushed_settings_persist_without_accepting_eula() {
        let (root, app, id) = websocket_fixture().await;
        let listener = tokio::net::TcpListener::bind(("127.0.0.1", 0))
            .await
            .unwrap();
        let port = listener.local_addr().unwrap().port();
        let connecting = tokio::spawn(async move {
            tokio_tungstenite::connect_async(format!("ws://127.0.0.1:{port}/fixture"))
                .await
                .unwrap()
                .0
        });
        let (peer, _) = listener.accept().await.unwrap();
        let mut backend = tokio_tungstenite::accept_async(peer).await.unwrap();
        let client = connecting.await.unwrap();
        let (cancel, receiver) = watch::channel(false);
        app.local_host
            .agents
            .recover()
            .insert(id.clone(), cancel.clone());
        let host = app.local_host.clone();
        let weak = Arc::downgrade(&app);
        let session_id = id.clone();
        let running =
            tokio::spawn(async move { session(client, host, weak, &session_id, receiver).await });
        let settings = app.local_host.state(&id).unwrap().server.settings;
        backend.send(Message::Text(json!({"type":"welcome","protocolVersion":1,"serverId":id,"hostname":"socket-fixture.spudzware.net","settings":settings}).to_string().into())).await.unwrap();
        let changed = ServerSettings {
            ram_mb: 3072,
            view_distance: 12,
            ..settings
        };
        backend.send(Message::Text(json!({"type":"settings_update","serverId":id,"hostname":"socket-fixture.spudzware.net","settings":changed}).to_string().into())).await.unwrap();
        for action in ["status", "start", "unsupported"] {
            let command_id = uuid::Uuid::new_v4().to_string();
            backend.send(Message::Text(json!({"type":"command","serverId":id,"hostname":"socket-fixture.spudzware.net","commandId":command_id,"action":action,"settings":{}}).to_string().into())).await.unwrap();
            let reply = tokio::time::timeout(Duration::from_secs(5), async {
                loop {
                    match backend.next().await.unwrap().unwrap() {
                        Message::Text(text) => {
                            let value: Value = serde_json::from_str(&text).unwrap();
                            if value["type"] == "command_result" && value["commandId"] == command_id
                            {
                                break value;
                            }
                        }
                        Message::Ping(payload) => {
                            backend.send(Message::Pong(payload)).await.unwrap();
                        }
                        _ => {}
                    }
                }
            })
            .await
            .unwrap();
            assert_eq!(reply["ok"], action == "status");
            if action == "start" {
                assert!(reply["message"].as_str().unwrap().contains("EULA"));
            }
        }
        assert_eq!(app.local_host.state(&id).unwrap().server.settings, changed);
        assert!(app.local_host.installed(&id).unwrap().is_none());
        assert!(!root
            .path()
            .join("local-servers")
            .join(&id)
            .join("eula.txt")
            .exists());
        assert!(!app.tasks.busy());
        backend
            .send(Message::Close(Some(
                tokio_tungstenite::tungstenite::protocol::CloseFrame {
                    code: tokio_tungstenite::tungstenite::protocol::frame::coding::CloseCode::from(
                        4000,
                    ),
                    reason: "Replaced".into(),
                },
            )))
            .await
            .unwrap();
        assert!(tokio::time::timeout(Duration::from_secs(3), running)
            .await
            .unwrap()
            .unwrap()
            .is_ok());
        assert!(*cancel.borrow());
        app.local_host.agents.recover().remove(&id);
        assert!(app.can_close());
    }
    #[tokio::test]
    async fn websocket_rejects_unexpected_welcome_protocol() {
        let (_root, app, id) = websocket_fixture().await;
        let (left, right) = tokio::io::duplex(65536);
        let client = WebSocketStream::from_raw_socket(
            left,
            tokio_tungstenite::tungstenite::protocol::Role::Client,
            None,
        )
        .await;
        let mut backend = WebSocketStream::from_raw_socket(
            right,
            tokio_tungstenite::tungstenite::protocol::Role::Server,
            None,
        )
        .await;
        let (_cancel, receiver) = watch::channel(false);
        let host = app.local_host.clone();
        let weak = Arc::downgrade(&app);
        let running = tokio::spawn(async move { session(client, host, weak, &id, receiver).await });
        backend.send(Message::Text(json!({"type":"welcome","protocolVersion":99,"serverId":"invalid","hostname":"untrusted.example","settings":{}}).to_string().into())).await.unwrap();
        let error = tokio::time::timeout(Duration::from_secs(3), running)
            .await
            .unwrap()
            .unwrap()
            .unwrap_err();
        assert!(error.to_string().contains("protocol version"));
        assert!(!app.tasks.busy());
    }
}
