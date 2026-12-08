//! A tiny Java entry point receives the game token over a private stdin pipe.
use crate::security::{atomic_write, safe_join};
use anyhow::{ensure, Context, Result};
use std::path::Path;
use tokio::io::{AsyncWrite, AsyncWriteExt};

pub const TOKEN_MARKER: &str = "__SPUDZWARE_PRIVATE_STDIN_TOKEN_V1__";
const MAIN: &str = "net.spudzware.bootstrap.TokenBootstrap";
const JAR: &[u8] = include_bytes!("../resources/minecraft-token-bootstrap.jar");
pub fn wrap_launch(
    root: &Path,
    mut jvm: Vec<String>,
    args: Vec<String>,
) -> Result<(Vec<String>, Vec<String>)> {
    ensure!(
        args.iter().any(|arg| arg.contains(TOKEN_MARKER)),
        "Minecraft metadata is missing its authenticated token argument"
    );
    ensure!(
        !jvm.iter().any(|arg| arg.contains(TOKEN_MARKER)),
        "Minecraft authentication cannot be put in JVM arguments"
    );
    let original_main = jvm
        .last()
        .context("Minecraft entry point is missing")?
        .clone();
    let classpath = jvm
        .iter()
        .rposition(|arg| ["-cp", "-classpath", "--class-path"].contains(&arg.as_str()))
        .context("Minecraft classpath is missing")?
        + 1;
    ensure!(classpath < jvm.len() - 1, "Minecraft classpath is invalid");
    let jar = safe_join(
        root,
        "shared/libraries/spudzware/minecraft-token-bootstrap-1.jar",
    )?;
    if std::fs::read(&jar).ok().as_deref() != Some(JAR) {
        atomic_write(&jar, JAR)?;
    }
    let separator = if cfg!(windows) { ';' } else { ':' };
    jvm[classpath].push(separator);
    jvm[classpath].push_str(&jar.to_string_lossy());
    *jvm.last_mut().unwrap() = MAIN.into();
    let mut wrapped = Vec::with_capacity(args.len() + 1);
    wrapped.push(original_main);
    wrapped.extend(args);
    Ok((jvm, wrapped))
}
pub async fn send_token<W: AsyncWrite + Unpin>(pipe: &mut W, token: &str) -> Result<()> {
    ensure!(
        !token.is_empty() && token.len() <= 65536,
        "Minecraft credential handoff has an invalid length"
    );
    pipe.write_all(&(token.len() as u32).to_be_bytes()).await?;
    pipe.write_all(token.as_bytes()).await?;
    pipe.shutdown().await?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Read;
    use tokio::io::AsyncReadExt;
    #[test]
    fn wraps_the_original_entry_point_without_a_token_in_os_arguments() {
        let root = tempfile::tempdir().unwrap();
        let jvm = vec![
            "-Xmx2048M".into(),
            "-cp".into(),
            "client.jar".into(),
            "net.fabricmc.loader.impl.launch.knot.KnotClient".into(),
        ];
        let args = vec![
            "--accessToken".into(),
            TOKEN_MARKER.into(),
            "--username".into(),
            "Player".into(),
        ];
        let (jvm, args) = wrap_launch(root.path(), jvm, args).unwrap();
        assert_eq!(jvm.last().unwrap(), MAIN);
        assert_eq!(args[0], "net.fabricmc.loader.impl.launch.knot.KnotClient");
        assert_eq!(args[2], TOKEN_MARKER);
        let jar = safe_join(
            root.path(),
            "shared/libraries/spudzware/minecraft-token-bootstrap-1.jar",
        )
        .unwrap();
        let mut archive = zip::ZipArchive::new(std::fs::File::open(jar).unwrap()).unwrap();
        let mut class = Vec::new();
        archive
            .by_name("net/spudzware/bootstrap/TokenBootstrap.class")
            .unwrap()
            .read_to_end(&mut class)
            .unwrap();
        assert_eq!(&class[..4], &[0xca, 0xfe, 0xba, 0xbe]);
        assert_eq!(
            u16::from_be_bytes([class[6], class[7]]),
            52,
            "Bootstrap must support Java 8 and newer"
        );
    }
    #[tokio::test]
    async fn pipe_framing_delivers_the_exact_token_without_a_file() {
        let (mut input, mut output) = tokio::io::duplex(128);
        send_token(&mut input, "fixture-credential").await.unwrap();
        let mut length = [0; 4];
        output.read_exact(&mut length).await.unwrap();
        let mut bytes = vec![0; u32::from_be_bytes(length) as usize];
        output.read_exact(&mut bytes).await.unwrap();
        assert_eq!(bytes, b"fixture-credential");
        assert!(send_token(&mut input, "").await.is_err());
    }
}
