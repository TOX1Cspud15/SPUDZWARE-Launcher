//! Explicit read-only Minecraft status checks. No server commands or login packets.
use anyhow::{ensure, Context, Result};
use serde_json::{json, Value};
use std::time::Duration;
use tokio::{io::{AsyncReadExt, AsyncWriteExt}, net::TcpStream, time::timeout};

fn varint(mut n: u32, out: &mut Vec<u8>) { loop { let mut byte = (n & 127) as u8; n >>= 7; if n != 0 { byte |= 128; } out.push(byte); if n == 0 { break; } } }
async fn read_varint(stream: &mut TcpStream) -> Result<u32> {
    let mut result = 0;
    for shift in (0..35).step_by(7) { let byte = stream.read_u8().await?; ensure!(shift != 28 || byte & 0xf0 == 0, "Invalid Minecraft status length"); result |= u32::from(byte & 127) << shift; if byte & 128 == 0 { return Ok(result); } }
    anyhow::bail!("Invalid Minecraft status length")
}
async fn packet(stream: &mut TcpStream, data: &[u8]) -> Result<()> {
    let mut bytes = Vec::with_capacity(data.len() + 5); varint(data.len() as u32, &mut bytes); bytes.extend_from_slice(data); stream.write_all(&bytes).await?; Ok(())
}
async fn status(connect: &str, port: u16, hostname: &str) -> Result<Value> {
    timeout(Duration::from_secs(6), async {
        let mut stream = TcpStream::connect((connect, port)).await.context("The Minecraft port did not respond")?;
        let mut handshake = vec![0]; varint(u32::MAX, &mut handshake);
        varint(hostname.len() as u32, &mut handshake); handshake.extend_from_slice(hostname.as_bytes()); handshake.extend_from_slice(&port.to_be_bytes()); varint(1, &mut handshake);
        packet(&mut stream, &handshake).await?; packet(&mut stream, &[0]).await?;
        let length = read_varint(&mut stream).await?; ensure!(length > 2 && length <= 1024 * 1024, "Minecraft status response is too large or empty");
        let mut body = vec![0; length as usize]; stream.read_exact(&mut body).await?;
        let mut cursor = 0;
        fn integer(bytes: &[u8], cursor: &mut usize) -> Result<usize> {
            let mut result = 0u32;
            for shift in (0..35).step_by(7) { let byte = *bytes.get(*cursor).context("Truncated Minecraft status")?; *cursor += 1; ensure!(shift != 28 || byte & 0xf0 == 0, "Invalid Minecraft status length"); result |= u32::from(byte & 127) << shift; if byte & 128 == 0 { return Ok(result as usize); } }
            anyhow::bail!("Invalid Minecraft status")
        }
        ensure!(integer(&body, &mut cursor)? == 0, "Unexpected Minecraft status packet");
        let json_size = integer(&body, &mut cursor)?; ensure!(cursor.checked_add(json_size) == Some(body.len()), "Truncated Minecraft status JSON");
        let value: Value = serde_json::from_slice(&body[cursor..])?;
        ensure!(value["version"]["name"].is_string() && value["players"]["max"].is_number() && !value["description"].is_null(), "The endpoint did not return a Minecraft server status");
        Ok(value)
    }).await.context("Minecraft connection check timed out after 6 seconds")?
}
fn row(result: &Result<Value>) -> Value {
    match result { Ok(value) => json!({"ok":true,"version":value["version"]["name"],"players":value["players"]["online"],"max_players":value["players"]["max"],"error":null}), Err(error) => json!({"ok":false,"error":error.to_string()}) }
}
pub async fn check(app: &crate::Launcher, id: &str) -> Result<Value> {
    let before = app.local_host.state(id)?; before.server.validate()?;
    ensure!(before.server_status == "online" && before.telemetry.server_running, "Start the server and wait until Minecraft is ready before checking its address");
    let port = before.telemetry.local_port.context("Minecraft has not assigned its local port")?;
    // The hostname comes only from the validated server record, never a UI URL.
    let (local, public) = tokio::join!(status("127.0.0.1", port, "localhost"), status(&before.server.hostname, 25565, &before.server.hostname));
    let after = app.local_host.state(id)?;
    let current = after.server_status == "online" && after.telemetry.server_running && after.telemetry.local_port == Some(port) && after.server.hostname == before.server.hostname && after.tunnel_status == before.tunnel_status;
    let matches = match (&local, &public) { (Ok(local), Ok(public)) if current => Some(local["description"] == public["description"] && local["version"] == public["version"] && local["players"]["max"] == public["players"]["max"]), _ => None };
    Ok(json!({"checked_at":crate::model::now(),"hostname":before.server.hostname,"local_port":port,"local":row(&local),"public":row(&public),"matches_local":matches,"current":current}))
}

#[cfg(test)]
mod tests {
    use super::*;
    #[tokio::test] async fn status_uses_only_handshake_and_status_request() {
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap(); let port = listener.local_addr().unwrap().port();
        let fixture = tokio::spawn(async move { let (mut stream, _) = listener.accept().await.unwrap(); let count = read_varint(&mut stream).await.unwrap(); let mut handshake = vec![0; count as usize]; stream.read_exact(&mut handshake).await.unwrap(); assert_eq!(handshake[0], 0); assert!(handshake.windows(10).any(|s| s == b"owned.test")); assert_eq!(handshake.last(), Some(&1)); assert_eq!(read_varint(&mut stream).await.unwrap(), 1); assert_eq!(stream.read_u8().await.unwrap(), 0); let value = br#"{"version":{"name":"26.3","protocol":999},"description":{"text":"My world"},"players":{"max":20,"online":2}}"#; let mut body = vec![0]; varint(value.len() as u32, &mut body); body.extend_from_slice(value); packet(&mut stream, &body).await.unwrap(); });
        let result = status("127.0.0.1", port, "owned.test").await.unwrap(); assert_eq!(result["players"]["online"], 2); fixture.await.unwrap();
    }
    #[tokio::test] async fn oversized_response_is_rejected_before_allocation() {
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap(); let port = listener.local_addr().unwrap().port();
        let fixture = tokio::spawn(async move { let (mut stream, _) = listener.accept().await.unwrap(); let mut request = [0; 100]; let _ = stream.read(&mut request).await; let mut bytes = vec![]; varint(2*1024*1024, &mut bytes); stream.write_all(&bytes).await.unwrap(); });
        assert!(status("127.0.0.1", port, "owned.test").await.is_err()); fixture.await.unwrap();
    }
}
