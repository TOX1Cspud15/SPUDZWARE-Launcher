use crate::{
    diagnostics::{Diagnostics, MutexExt},
    model::*,
    security::*,
    tasks,
};
use anyhow::{ensure, Context, Result};
use futures_util::StreamExt;
use serde::de::DeserializeOwned;
use serde_json::json;
use sha2::{Digest, Sha256};
use std::{
    collections::{BTreeMap, HashMap, HashSet},
    fs,
    path::{Path, PathBuf},
    sync::{Arc, Mutex},
    time::{Duration, Instant},
};
use tokio::{
    io::AsyncWriteExt,
    sync::{broadcast, watch, Semaphore},
};

pub(crate) fn transient_network_error(error: &anyhow::Error) -> bool {
    error.downcast_ref::<reqwest::Error>().is_some_and(|error| {
        error.is_timeout()
            || error.is_connect()
            || error.is_body()
            || error.status().is_some_and(|status| status.is_server_error() || status.as_u16() == 429)
    })
}

pub struct Downloads {
    pub client: reqwest::Client,
    cache: PathBuf,
    tasks: Mutex<HashMap<String, DownloadTask>>,
    cancelled: Mutex<HashSet<String>>,
    signal: watch::Sender<u64>,
    locks: Mutex<HashMap<String, Arc<tokio::sync::Mutex<()>>>>,
    semaphore: Semaphore,
    events: broadcast::Sender<Event>,
    diagnostics: Arc<Diagnostics>,
}
struct Transfer<'a> {
    downloads: &'a Downloads,
    id: String,
    part: PathBuf,
    finished: bool,
}
impl Drop for Transfer<'_> {
    fn drop(&mut self) {
        if !self.finished {
            let _ = fs::remove_file(&self.part);
            let mut task = self.downloads.tasks.recover().get(&self.id).cloned();
            if let Some(t) = task.as_mut() {
                t.status = "cancelled".into();
                t.speed = 0;
                t.error=Some("The parent operation stopped. Retry from its original page; verified files are reused.".into());
                self.downloads.update(t.clone());
            }
        }
        self.downloads.cancelled.recover().remove(&self.id);
    }
}
impl Downloads {
    pub fn new(
        cache: PathBuf,
        concurrent: usize,
        events: broadcast::Sender<Event>,
    ) -> Result<Self> {
        let client = reqwest::Client::builder()
            .user_agent(concat!(
                "SPUDZWARE-Launcher/",
                env!("CARGO_PKG_VERSION"),
                " (https://spudzware.net)"
            ))
            .connect_timeout(Duration::from_secs(20))
            .read_timeout(Duration::from_secs(30))
            .timeout(Duration::from_secs(900))
            .redirect(reqwest::redirect::Policy::custom(|a| {
                if a.previous().first().is_some_and(|url| url.host_str() == Some("api.spudzware.net"))
                    || a.url().host_str() == Some("api.spudzware.net")
                    || a.previous().len() > 8 || allowed_url(a.url().as_str()).is_err()
                {
                    a.stop()
                } else {
                    a.follow()
                }
            }))
            .build()?;
        let root = cache.parent().context("Cache root missing")?.to_path_buf();
        let (signal, _) = watch::channel(0);
        Ok(Self {
            client,
            cache,
            tasks: Mutex::new(HashMap::new()),
            cancelled: Mutex::new(HashSet::new()),
            signal,
            locks: Mutex::new(HashMap::new()),
            semaphore: Semaphore::new(concurrent.clamp(1, 12)),
            events,
            diagnostics: Diagnostics::new(root),
        })
    }
    pub async fn text(&self, url: &str) -> Result<String> {
        allowed_url(url)?;
        crate::tasks::check()?;
        let response = self
            .client
            .get(url)
            .timeout(Duration::from_secs(20))
            .send()
            .await?
            .error_for_status()?;
        ensure!(
            response.content_length().unwrap_or(0) <= 4 * 1024 * 1024,
            "Loader metadata is too large"
        );
        let mut stream = response.bytes_stream();
        let mut bytes = Vec::new();
        while let Some(chunk) = stream.next().await {
            crate::tasks::check()?;
            let chunk = chunk?;
            ensure!(
                bytes.len() + chunk.len() <= 4 * 1024 * 1024,
                "Loader metadata is too large"
            );
            bytes.extend_from_slice(&chunk);
        }
        Ok(String::from_utf8(bytes)?)
    }
    pub async fn json<T: DeserializeOwned>(&self, url: &str) -> Result<T> {
        allowed_url(url)?;
        tasks::check()?;
        let result = self
            .client
            .get(url)
            .timeout(Duration::from_secs(20))
            .send()
            .await
            .and_then(|r| r.error_for_status());
        match result {
            Ok(response) => {
                const MAX_JSON: usize = 8 * 1024 * 1024;
                ensure!(
                    response.content_length().unwrap_or(0) <= MAX_JSON as u64,
                    "Remote metadata exceeds the size limit"
                );
                let mut bytes = Vec::new();
                let mut stream = response.bytes_stream();
                while let Some(chunk) = stream.next().await {
                    tasks::check()?;
                    let chunk = chunk?;
                    ensure!(
                        bytes.len() + chunk.len() <= MAX_JSON,
                        "Remote metadata exceeds the size limit"
                    );
                    bytes.extend_from_slice(&chunk);
                }
                Ok(serde_json::from_slice(&bytes)?)
            }
            Err(e) => {
                self.diagnostics.error("remote-service", &e.to_string());
                let _=self.events.send(Event{topic:"service-warning".into(),data:json!({"message":"A remote service could not be reached. Your local library is still available.","host":allowed_url(url)?.host_str()})});
                Err(e.into())
            }
        }
    }
    pub fn tasks(&self) -> Vec<DownloadTask> {
        let mut list: Vec<_> = self.tasks.recover().values().cloned().collect();
        list.sort_by(|a, b| a.status.cmp(&b.status).then(a.label.cmp(&b.label)));
        list
    }
    pub fn active(status: &str) -> bool {
        matches!(
            status,
            "queued" | "connecting" | "active" | "retrying" | "verifying" | "installing"
        )
    }
    pub fn cancel(&self, id: &str) {
        if self
            .tasks
            .recover()
            .get(id)
            .map(|t| Self::active(&t.status) && t.status != "installing")
            .unwrap_or(false)
        {
            self.cancelled.recover().insert(id.into());
            self.signal.send_modify(|n| *n = n.wrapping_add(1));
        }
    }
    pub fn cancel_all(&self) {
        for t in self.tasks() {
            self.cancel(&t.id);
        }
    }
    pub fn clear(&self) {
        self.tasks.recover().retain(|_, t| Self::active(&t.status));
    }
    fn update(&self, t: DownloadTask) {
        if let Some(parent)=tasks::current(){parent.transfer(t.clone());}
        let terminal = !Self::active(&t.status);
        let message = format!(
            "{} {}: {}",
            t.status,
            t.label,
            t.error.as_deref().unwrap_or("")
        );
        let mut entries = self.tasks.recover();
        entries.insert(t.id.clone(), t.clone());
        if entries.len() > 700 {
            let remove: Vec<_> = entries
                .values()
                .filter(|v| !Self::active(&v.status) && v.id != t.id)
                .take(entries.len() - 600)
                .map(|v| v.id.clone())
                .collect();
            for id in remove {
                entries.remove(&id);
            }
        }
        drop(entries);
        let _ = self.events.send(Event {
            topic: "download".into(),
            data: json!(t),
        });
        if terminal {
            self.diagnostics.log(
                "downloads.log",
                if t.status == "failed" {
                    "ERROR"
                } else {
                    "INFO"
                },
                t.operation_id.as_deref().unwrap_or("download"),
                &message,
            );
        }
    }
    async fn cancelled(&self, id: &str, parent: Option<Arc<tasks::TaskHandle>>) {
        let mut signal = self.signal.subscribe();
        loop {
            if self.cancelled.recover().contains(id)
                || parent.as_ref().map(|t| t.is_cancelled()).unwrap_or(false)
            {
                return;
            }
            tokio::select! {_=signal.changed()=>{},_=tokio::time::sleep(Duration::from_millis(100))=>{}}
        }
    }
    pub async fn fetch(
        &self,
        url: &str,
        hashes: &BTreeMap<String, String>,
        label: &str,
    ) -> Result<PathBuf> {
        self.fetch_limited(url, hashes, label, 4 * 1024 * 1024 * 1024).await
    }
    pub async fn fetch_limited(
        &self,
        url: &str,
        hashes: &BTreeMap<String, String>,
        label: &str,
        limit: u64,
    ) -> Result<PathBuf> {
        #[cfg(not(test))]
        let parsed = allowed_url(url)?;
        #[cfg(test)]
        let parsed = if url.starts_with("http://127.0.0.1:") {
            reqwest::Url::parse(url)?
        } else {
            allowed_url(url)?
        };
        tasks::check()?;
        let key = hex::encode(Sha256::digest(url.as_bytes()));
        let lock = {
            let mut locks = self.locks.recover();
            locks
                .entry(key.clone())
                .or_insert_with(|| Arc::new(tokio::sync::Mutex::new(())))
                .clone()
        };
        let _lock = tokio::select! {guard=lock.lock()=>guard,_=self.cancelled("",tasks::current())=>anyhow::bail!("Download cancelled while waiting for a shared cached file")};
        tasks::check()?;
        let output = self.cache.join(&key);
        if output.is_file() {
            ensure!(fs::metadata(&output)?.len() <= limit, "Cached file exceeds the download size limit");
            let path = output.clone();
            let h = hashes.clone();
            if tasks::blocking(move || verify(&path, &h)).await?.is_ok() {
                if let Some(t)=tasks::current(){t.reused(fs::metadata(&output)?.len());}
                return Ok(output);
            }
            fs::remove_file(&output).context("Cannot remove an invalid cached download")?;
        }
        let id = uuid::Uuid::new_v4().to_string();
        let parent = tasks::current();
        let mut task = DownloadTask {
            id: id.clone(),
            label: label.into(),
            status: "queued".into(),
            received: 0,
            total: None,
            speed: 0,
            error: None,
            source: parsed.host_str().unwrap_or("unknown").into(),
            attempt: 0,
            operation_id: parent.as_ref().map(|t| t.id.clone()),
        };
        self.update(task.clone());
        let part = self.cache.join(format!("{key}.{id}.part"));
        let mut transfer = Transfer {
            downloads: self,
            id: id.clone(),
            part: part.clone(),
            finished: false,
        };
        let result=async {
            let _permit=tokio::select!{permit=self.semaphore.acquire()=>permit?,_=self.cancelled(&id,parent.clone())=>anyhow::bail!("Download cancelled")};
            for attempt in 1..=3 {
                task.attempt=attempt;task.received=0;task.total=None;task.speed=0;task.error=None;task.status="connecting".into();self.update(task.clone());
                let result=async {
                    let response=tokio::select!{response=self.client.get(url).send()=>response?.error_for_status()?,_=self.cancelled(&id,parent.clone())=>anyhow::bail!("Download cancelled")};
                    ensure!(response.status().is_success(),"Download server returned an unsupported redirect");task.total=response.content_length();ensure!(task.total.unwrap_or(0)<=limit,"File exceeds the download size limit");
                    task.status="active".into();self.update(task.clone());let mut file=tokio::fs::File::create(&part).await?;let mut stream=response.bytes_stream();let start=Instant::now();let mut last=Instant::now();
                    loop {
                        let next=tokio::select!{bytes=stream.next()=>bytes,_=self.cancelled(&id,parent.clone())=>anyhow::bail!("Download cancelled")};
                        let Some(bytes)=next else{break;};let bytes=bytes?;task.received+=bytes.len() as u64;ensure!(task.received<=limit,"File exceeds the download size limit");file.write_all(&bytes).await?;
                        if task.received==bytes.len() as u64||last.elapsed()>Duration::from_millis(200){task.speed=(task.received as f64/start.elapsed().as_secs_f64().max(0.001)) as u64;self.update(task.clone());last=Instant::now();}
                    }
                    file.flush().await?;file.sync_all().await?;drop(file);if let Some(n)=task.total{ensure!(task.received==n,"The download is incomplete");}
                    task.status="verifying".into();task.speed=0;self.update(task.clone());let path=part.clone();let h=hashes.clone();tasks::blocking(move||verify(&path,&h)).await??;
                    tasks::check()?;ensure!(!self.cancelled.recover().contains(&id),"Download cancelled");task.status="installing".into();self.update(task.clone());replace_file(&part,&output)?;Ok::<_,anyhow::Error>(output.clone())
                }.await;
                match result {Ok(path)=>return Ok(path),Err(error)=>{
                    let _=tokio::fs::remove_file(&part).await;
                    if parent.as_ref().is_some_and(|task|task.is_cancelled())||self.cancelled.recover().contains(&id){anyhow::bail!("Download cancelled");}
                    if !transient_network_error(&error)||attempt==3{return Err(error);}
                    task.status="retrying".into();task.error=Some(redact(&format!("{error:#}"),&[]));self.update(task.clone());
                    tokio::select!{_=tokio::time::sleep(Duration::from_secs(attempt as u64))=>{},_=self.cancelled(&id,parent.clone())=>anyhow::bail!("Download cancelled")}
                }}
            }
            anyhow::bail!("Download retry limit reached")
        }.await;
        match &result {
            Ok(_) => {
                task.status = "complete".into();
                task.speed = 0;
            }
            Err(e) => {
                task.status = if self.cancelled.recover().contains(&id)
                    || parent.as_ref().map(|t| t.is_cancelled()).unwrap_or(false)
                    || e.to_string().contains("cancelled")
                {
                    "cancelled"
                } else {
                    "failed"
                }
                .into();
                task.error = Some(redact(&format!("{e:#}"), &[]));
                task.speed = 0;
                let _ = tokio::fs::remove_file(&part).await;
            }
        }
        transfer.finished = true;
        self.update(task);
        result.with_context(|| format!("Could not download {label}"))
    }
    pub async fn to(
        &self,
        url: &str,
        hashes: &BTreeMap<String, String>,
        destination: &Path,
        label: &str,
    ) -> Result<()> {
        tasks::check()?;
        if destination.is_file() && !hashes.is_empty() {
            let path = destination.to_path_buf();
            let h = hashes.clone();
            if tasks::blocking(move || verify(&path, &h)).await?.is_ok() {
                if let Some(t)=tasks::current(){t.reused(fs::metadata(destination)?.len());}
                return Ok(());
            }
        }
        let source = self.fetch(url, hashes, label).await?;
        tasks::check()?;
        tokio::fs::create_dir_all(
            destination
                .parent()
                .context("Missing destination directory")?,
        )
        .await?;
        let temp = destination.with_extension(format!("{}.tmp", uuid::Uuid::new_v4()));
        let result = async {
            tokio::fs::copy(source, &temp).await?;
            let file = tokio::fs::OpenOptions::new()
                .write(true)
                .open(&temp)
                .await?;
            file.sync_all().await?;
            drop(file);
            tasks::check()?;
            replace_file(&temp, destination)?;
            Ok::<_, anyhow::Error>(())
        }
        .await;
        if result.is_err() {
            let _ = tokio::fs::remove_file(temp).await;
        }
        result
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    use tokio::{io::AsyncReadExt, net::TcpListener};
    async fn downloader(concurrent: usize) -> (tempfile::TempDir, Arc<Downloads>) {
        let dir = tempfile::tempdir().unwrap();
        let cache = dir.path().join("cache");
        fs::create_dir(&cache).unwrap();
        let (events, _) = broadcast::channel(100);
        let mut downloads = Downloads::new(cache, concurrent, events).unwrap();
        downloads.client = reqwest::Client::builder()
            .no_proxy()
            .read_timeout(Duration::from_secs(2))
            .build()
            .unwrap();
        (dir, Arc::new(downloads))
    }
    async fn wait_task(downloads: &Downloads, status: &str) -> String {
        tokio::time::timeout(Duration::from_secs(3), async {
            loop {
                if let Some(task) = downloads.tasks().iter().find(|t| t.status == status) {
                    return task.id.clone();
                }
                tokio::task::yield_now().await;
            }
        })
        .await
        .unwrap()
    }
    #[tokio::test]
    async fn cancellation_while_connecting_finishes_without_a_partial_file() {
        let (dir, downloads) = downloader(1).await;
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}/connecting", listener.local_addr().unwrap());
        let server = tokio::spawn(async move {
            let (_stream, _) = listener.accept().await.unwrap();
            std::future::pending::<()>().await;
        });
        let copy = downloads.clone();
        let transfer = tokio::spawn(async move {
            copy.fetch(&url, &BTreeMap::new(), "Connecting fixture")
                .await
        });
        let id = wait_task(&downloads, "connecting").await;
        downloads.cancel(&id);
        assert!(tokio::time::timeout(Duration::from_secs(1), transfer)
            .await
            .unwrap()
            .unwrap()
            .is_err());
        assert_eq!(downloads.tasks()[0].status, "cancelled");
        assert_eq!(fs::read_dir(dir.path().join("cache")).unwrap().count(), 0);
        server.abort();
    }
    #[tokio::test]
    async fn cancellation_of_a_queued_transfer_does_not_cancel_another_download() {
        let (dir, downloads) = downloader(1).await;
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        let server = tokio::spawn(async move {
            let (_stream, _) = listener.accept().await.unwrap();
            std::future::pending::<()>().await;
        });
        let copy = downloads.clone();
        let first_url = format!("{url}/first");
        let first =
            tokio::spawn(async move { copy.fetch(&first_url, &BTreeMap::new(), "First").await });
        let first_id = wait_task(&downloads, "connecting").await;
        let copy = downloads.clone();
        let second = tokio::spawn(async move {
            copy.fetch(&format!("{url}/second"), &BTreeMap::new(), "Second")
                .await
        });
        let second_id = wait_task(&downloads, "queued").await;
        downloads.cancel(&second_id);
        assert!(tokio::time::timeout(Duration::from_secs(1), second)
            .await
            .unwrap()
            .unwrap()
            .is_err());
        assert!(downloads
            .tasks()
            .iter()
            .any(|t| t.id == first_id && t.status == "connecting"));
        downloads.cancel(&first_id);
        let _ = first.await;
        assert_eq!(fs::read_dir(dir.path().join("cache")).unwrap().count(), 0);
        server.abort();
    }
    #[tokio::test]
    async fn transient_server_errors_retry_exactly_three_times() {
        let (_dir, downloads) = downloader(1).await;
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}/retry", listener.local_addr().unwrap());
        let server = tokio::spawn(async move {
            for _ in 0..3 {
                let (mut stream, _) = listener.accept().await.unwrap();
                let mut request = [0; 2048];
                let _ = stream.read(&mut request).await;
                stream.write_all(b"HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n").await.unwrap();
            }
        });
        assert!(downloads
            .fetch(&url, &BTreeMap::new(), "Retry fixture")
            .await
            .is_err());
        assert_eq!(downloads.tasks()[0].attempt, 3);
        assert_eq!(downloads.tasks()[0].status, "failed");
        server.await.unwrap();
    }
    #[tokio::test]
    async fn checksum_failure_does_not_retry_or_replace_a_valid_destination() {
        let (dir, downloads) = downloader(1).await;
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let url = format!("http://{}/hash", listener.local_addr().unwrap());
        let server = tokio::spawn(async move {
            let (mut stream, _) = listener.accept().await.unwrap();
            let mut request = [0; 2048];
            let _ = stream.read(&mut request).await;
            stream
                .write_all(b"HTTP/1.1 200 OK\r\nContent-Length: 3\r\nConnection: close\r\n\r\nbad")
                .await
                .unwrap();
        });
        let destination = dir.path().join("valid.jar");
        fs::write(&destination, b"original").unwrap();
        let hash = BTreeMap::from([("sha256".into(), hex::encode(Sha256::digest(b"expected")))]);
        assert!(downloads
            .to(&url, &hash, &destination, "Checksum fixture")
            .await
            .is_err());
        assert_eq!(fs::read(destination).unwrap(), b"original");
        assert_eq!(downloads.tasks()[0].attempt, 1);
        assert_eq!(fs::read_dir(dir.path().join("cache")).unwrap().count(), 0);
        server.await.unwrap();
    }
}
