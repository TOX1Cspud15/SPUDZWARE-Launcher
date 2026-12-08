//! Optional local Discord Rich Presence. No bot credentials or user tokens are used.
use serde_json::{json, Value};
use std::sync::Arc;
use std::time::{Duration, SystemTime, UNIX_EPOCH};
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt};
use tokio::sync::watch;

const APPLICATION_ID: &str = "1372412142082457712";
const MAX_FRAME: usize = 64 * 1024;
const PC_NAME: &str = "SPUDZWARE PC";

pub struct Presence { stop: watch::Sender<bool> }
impl Presence {
    pub fn start(startup: Arc<super::Startup>) -> Self {
        let (stop, receiver) = watch::channel(false);
        #[cfg(windows)]
        tauri::async_runtime::spawn(run(startup, receiver));
        #[cfg(not(windows))]
        let _ = (startup, receiver);
        Self { stop }
    }
    pub fn stop(&self) { let _ = self.stop.send(true); }
}
impl Drop for Presence { fn drop(&mut self) { self.stop(); } }

fn handshake() -> Value { json!({"v":1,"client_id":APPLICATION_ID}) }
fn activity(pid: u32, playing: bool, start: u64, nonce: u64) -> Value {
    json!({"cmd":"SET_ACTIVITY","args":{"pid":pid,"activity":{
        "type":0,"name":PC_NAME,"details":"Minecraft launcher",
        "state":if playing {"Playing Minecraft"} else {"Using the launcher"},
        "timestamps":{"start":start},"instance":false
    }},"nonce":format!("spudzware-{nonce}")})
}
fn clear(pid: u32, nonce: u64) -> Value {
    json!({"cmd":"SET_ACTIVITY","args":{"pid":pid,"activity":null},"nonce":format!("spudzware-{nonce}")})
}
async fn write_frame<W: AsyncWrite + Unpin>(out: &mut W, opcode:u32, body:&[u8]) -> std::io::Result<()> {
    if body.len()>MAX_FRAME {return Err(std::io::Error::new(std::io::ErrorKind::InvalidData,"Discord frame budget exceeded"));}
    out.write_all(&opcode.to_le_bytes()).await?;out.write_all(&(body.len() as u32).to_le_bytes()).await?;out.write_all(body).await?;out.flush().await
}
async fn write_json<W: AsyncWrite + Unpin>(out:&mut W, opcode:u32, body:&Value) -> std::io::Result<()> {
    write_frame(out,opcode,&serde_json::to_vec(body)?).await
}
async fn read_frame<R: AsyncRead + Unpin>(input:&mut R) -> std::io::Result<(u32,Vec<u8>)> {
    let mut header=[0;8];input.read_exact(&mut header).await?;
    let opcode=u32::from_le_bytes(header[..4].try_into().unwrap());let count=u32::from_le_bytes(header[4..].try_into().unwrap()) as usize;
    if count>MAX_FRAME {return Err(std::io::Error::new(std::io::ErrorKind::InvalidData,"Discord frame budget exceeded"));}
    let mut body=vec![0;count];input.read_exact(&mut body).await?;Ok((opcode,body))
}

#[cfg(windows)]
async fn connect() -> std::io::Result<tokio::net::windows::named_pipe::NamedPipeClient> {
    use tokio::net::windows::named_pipe::ClientOptions;
    for index in 0..10 {
        let Ok(mut pipe)=ClientOptions::new().open(format!(r"\\?\pipe\discord-ipc-{index}")) else {continue};
        let ready=tokio::time::timeout(Duration::from_secs(2),async {
            write_json(&mut pipe,0,&handshake()).await?;
            let (opcode,body)=read_frame(&mut pipe).await?;
            let response:Value=serde_json::from_slice(&body)?;
            if opcode!=1 || response["evt"]!="READY" {return Err(std::io::Error::new(std::io::ErrorKind::InvalidData,"Discord RPC not ready"));}
            Ok::<_,std::io::Error>(())
        }).await;
        if matches!(ready,Ok(Ok(()))) {return Ok(pipe);}
    }
    Err(std::io::Error::new(std::io::ErrorKind::NotConnected,"Discord desktop is not running"))
}

#[cfg(windows)]
async fn run(startup:Arc<super::Startup>,mut stop:watch::Receiver<bool>) {
    let pid=std::process::id();let start=SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_secs();let mut nonce=0;
    loop {
        if *stop.borrow() {return;}
        // This task is independent of startup and never blocks Minecraft preparation or the UI.
        let enabled=startup.core().and_then(|core|core.store.settings().ok()).map(|s|s.discord_presence).unwrap_or(false);
        if !enabled {tokio::select!{_=tokio::time::sleep(Duration::from_secs(3))=>{},_=stop.changed()=>{}};continue;}
        let connected=tokio::select!{p=connect()=>p,_=stop.changed()=>{continue}};
        if let Ok(pipe)=connected {
            let (mut reader,mut writer)=tokio::io::split(pipe);let mut tick=tokio::time::interval(Duration::from_secs(3));
            // A separate bounded reader prevents a timer tick from cancelling read_exact
            // halfway through an IPC header and corrupting the next frame boundary.
            let (frames,mut incoming)=tokio::sync::mpsc::channel(4);
            let reading=tokio::spawn(async move {loop{let frame=read_frame(&mut reader).await;let ended=frame.is_err();if frames.send(frame).await.is_err()||ended{break;}}});
            tick.set_missed_tick_behavior(tokio::time::MissedTickBehavior::Skip);
            let mut last=None;let mut sent_at=tokio::time::Instant::now()-Duration::from_secs(20);
            loop {
                tokio::select! {
                    _=stop.changed()=>{
                        nonce+=1;let _=tokio::time::timeout(Duration::from_millis(250),write_json(&mut writer,1,&clear(pid,nonce))).await;reading.abort();return;
                    },
                    _=tick.tick()=>{
                        let Some(core)=startup.core() else {break};
                        let enabled=core.store.settings().map(|s|s.discord_presence).unwrap_or(false);
                        if !enabled {nonce+=1;let _=tokio::time::timeout(Duration::from_millis(250),write_json(&mut writer,1,&clear(pid,nonce))).await;break;}
                        let playing=!core.running_ids().is_empty();
                        if last!=Some(playing)||sent_at.elapsed()>=Duration::from_secs(15) {
                            nonce+=1;
                            if !matches!(tokio::time::timeout(Duration::from_secs(1),write_json(&mut writer,1,&activity(pid,playing,start,nonce))).await,Ok(Ok(()))) {break;}
                            last=Some(playing);sent_at=tokio::time::Instant::now();
                        }
                    },
                    frame=incoming.recv()=>{
                        let Some(Ok((opcode,body)))=frame else {break};
                        match opcode {
                            2=>break,
                            3=>{if !matches!(tokio::time::timeout(Duration::from_secs(1),write_frame(&mut writer,4,&body)).await,Ok(Ok(()))) {break;}},
                            1=>{if serde_json::from_slice::<Value>(&body).map(|v|v["evt"]=="ERROR").unwrap_or(true) {break;}},
                            _=>{}
                        }
                    }
                }
            }
            reading.abort();
        }
        tokio::select!{_=tokio::time::sleep(Duration::from_secs(15))=>{},_=stop.changed()=>{}}
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn old_preferences_gain_presence_without_losing_other_choices() {
        let old=json!({"notifications":false,"ram_mb":1536,"microsoft_client_id":"public-client","microsoft_authority":"consumers"});
        let settings:launcher_core::model::Settings=serde_json::from_value(old).unwrap();
        assert!(settings.discord_presence);assert!(!settings.notifications);assert_eq!(settings.microsoft_client_id,"public-client");
    }
    #[test] fn saved_opt_out_survives_a_settings_round_trip() {
        let mut settings=launcher_core::model::Settings::default();settings.discord_presence=false;
        let saved=serde_json::to_vec(&settings).unwrap();let restored:launcher_core::model::Settings=serde_json::from_slice(&saved).unwrap();assert!(!restored.discord_presence);
    }
    #[test] fn bot_application_id_is_public_and_not_a_bot_login() {
        assert_eq!(handshake(),json!({"v":1,"client_id":"1372412142082457712"}));
        assert!(!handshake().to_string().contains("token"));
    }
    #[test] fn activity_is_exact_pc_name_and_contains_no_instance_or_account_data() {
        let a=activity(42,false,10,1);assert_eq!(a["args"]["activity"]["name"],"SPUDZWARE PC");assert_eq!(a["args"]["activity"]["type"],0);
        assert_eq!(a["args"]["activity"]["state"],"Using the launcher");assert_eq!(activity(42,true,10,2)["args"]["activity"]["state"],"Playing Minecraft");
        assert_eq!(a["args"]["activity"].as_object().unwrap().len(),6);
    }
    #[test] fn opt_out_clears_only_the_launchers_activity() {
        let c=clear(42,3);assert!(c["args"]["activity"].is_null());assert_eq!(c["args"]["pid"],42);assert_eq!(c["cmd"],"SET_ACTIVITY");
    }
    #[tokio::test] async fn split_headers_and_payloads_are_read_as_one_frame() {
        let (mut peer,mut app)=tokio::io::duplex(16);
        let t=tokio::spawn(async move {write_json(&mut peer,1,&json!({"evt":"READY"})).await.unwrap();});
        let (op,data)=read_frame(&mut app).await.unwrap();assert_eq!(op,1);assert_eq!(serde_json::from_slice::<Value>(&data).unwrap()["evt"],"READY");t.await.unwrap();
    }
    #[tokio::test] async fn oversized_peer_frame_is_rejected_before_allocation() {
        let (mut peer,mut app)=tokio::io::duplex(16);peer.write_all(&1u32.to_le_bytes()).await.unwrap();peer.write_all(&((MAX_FRAME+1)as u32).to_le_bytes()).await.unwrap();assert_eq!(read_frame(&mut app).await.unwrap_err().kind(),std::io::ErrorKind::InvalidData);
    }
    #[tokio::test] async fn truncated_peer_payload_does_not_stall_forever() {
        let (mut peer,mut app)=tokio::io::duplex(16);peer.write_all(&1u32.to_le_bytes()).await.unwrap();peer.write_all(&10u32.to_le_bytes()).await.unwrap();peer.write_all(b"short").await.unwrap();drop(peer);assert_eq!(read_frame(&mut app).await.unwrap_err().kind(),std::io::ErrorKind::UnexpectedEof);
    }
}
