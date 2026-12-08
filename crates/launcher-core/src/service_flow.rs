//! Memory-only, single-use service attempts. UUID tombstones cover cancel-before-start races.
use crate::{diagnostics::MutexExt, tasks};
use anyhow::{ensure, Result};
use std::{
    collections::VecDeque,
    sync::{
        atomic::{AtomicBool, Ordering},
        Arc, Mutex,
    },
    time::Duration,
};
use tokio::{sync::Notify, time::Instant};
pub struct Attempt<T: Send + 'static> {
    pub id: String,
    pub data: Mutex<Option<T>>,
    pub gate: tokio::sync::Mutex<()>,
    deadline: Mutex<Instant>,
    cancelled: AtomicBool,
    notify: Notify,
}
impl<T: Send + 'static> Attempt<T> {
    pub fn cancel(&self) {
        self.cancelled.store(true, Ordering::SeqCst);
        self.data.recover().take();
        self.notify.notify_waiters();
    }
    pub fn check(&self) -> Result<()> {
        if Instant::now() >= *self.deadline.recover() {
            self.cancel();
        }
        ensure!(
            !self.cancelled.load(Ordering::SeqCst),
            "This account attempt was cancelled, completed, or expired. Start again."
        );
        Ok(())
    }
    pub fn expiry(self: &Arc<Self>, seconds: u64) {
        let deadline = Instant::now() + Duration::from_secs(seconds.min(600));
        let mut old = self.deadline.recover();
        if deadline < *old {
            *old = deadline;
        }
        drop(old);
        let weak = Arc::downgrade(self);
        tokio::spawn(async move {
            tokio::time::sleep_until(deadline).await;
            if let Some(a) = weak.upgrade() {
                if Instant::now() >= *a.deadline.recover() {
                    a.cancel();
                }
            }
        });
    }
    pub fn set(&self, value: T) -> Result<()> {
        let mut data = self.data.recover();
        ensure!(
            !self.cancelled.load(Ordering::SeqCst) && Instant::now() < *self.deadline.recover(),
            "Account attempt stopped"
        );
        *data = Some(value);
        Ok(())
    }
    pub async fn run<U>(&self, work: impl std::future::Future<Output = Result<U>>) -> Result<U> {
        let signal = self.notify.notified();
        tokio::pin!(signal);
        signal.as_mut().enable();
        self.check()?;
        tasks::check()?;
        let parent = tasks::current();
        let result = if let Some(parent) = parent {
            let stopped = parent.notify.notified();
            tokio::pin!(stopped);
            stopped.as_mut().enable();
            parent.check()?;
            tokio::select! {r=work=>r,_=&mut signal=>{self.check()?;anyhow::bail!("Account attempt stopped")},_=&mut stopped=>{self.cancel();anyhow::bail!("Account task cancelled")}}
        } else {
            tokio::select! {r=work=>r,_=&mut signal=>{self.check()?;anyhow::bail!("Account attempt stopped")}}
        };
        self.check()?;
        tasks::check()?;
        result
    }
}
struct State<T: Send + 'static> {
    active: Option<Arc<Attempt<T>>>,
    used: VecDeque<String>,
    last: Option<Instant>,
}
pub struct Flow<T: Send + 'static> {
    state: Mutex<State<T>>,
}
impl<T: Send + 'static> Default for Flow<T> {
    fn default() -> Self {
        Self {
            state: Mutex::new(State {
                active: None,
                used: VecDeque::new(),
                last: None,
            }),
        }
    }
}
fn remember<T: Send + 'static>(state: &mut State<T>, id: &str) {
    if !state.used.iter().any(|s| s == id) {
        state.used.push_back(id.into());
    }
    while state.used.len() > 32 {
        state.used.pop_front();
    }
}
pub fn valid_attempt(id: &str) -> Result<()> {
    ensure!(
        uuid::Uuid::parse_str(id)?.to_string() == id,
        "Use a canonical account-attempt UUID"
    );
    Ok(())
}
impl<T: Send + 'static> Flow<T> {
    pub fn begin(&self, id: &str) -> Result<Arc<Attempt<T>>> {
        valid_attempt(id)?;
        let mut s = self.state.recover();
        ensure!(
            !s.used.iter().any(|u| u == id),
            "This account attempt was already used or cancelled"
        );
        ensure!(
            s.last
                .map(|t| t.elapsed() >= Duration::from_secs(3))
                .unwrap_or(true),
            "Wait a few seconds before starting another account attempt"
        );
        if let Some(old) = s.active.take() {
            old.cancel();
            remember(&mut s, &old.id);
        }
        let a = Arc::new(Attempt {
            id: id.into(),
            data: Mutex::new(None),
            gate: tokio::sync::Mutex::new(()),
            deadline: Mutex::new(Instant::now() + Duration::from_secs(600)),
            cancelled: AtomicBool::new(false),
            notify: Notify::new(),
        });
        a.expiry(600);
        s.last = Some(Instant::now());
        s.active = Some(a.clone());
        Ok(a)
    }
    pub fn get(&self, id: &str) -> Result<Arc<Attempt<T>>> {
        valid_attempt(id)?;
        let s = self.state.recover();
        let a = s
            .active
            .as_ref()
            .filter(|a| a.id == id)
            .cloned()
            .ok_or_else(|| anyhow::anyhow!("Account attempt is no longer active"))?;
        a.check()?;
        Ok(a)
    }
    pub fn cancel(&self, id: &str) -> Result<()> {
        valid_attempt(id)?;
        let mut s = self.state.recover();
        if s.active.as_ref().map(|a| a.id == id).unwrap_or(false) {
            if let Some(a) = s.active.take() {
                a.cancel();
            }
        }
        remember(&mut s, id);
        Ok(())
    }
    pub fn finish(&self, id: &str) {
        let _ = self.cancel(id);
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[tokio::test]
    async fn cancelled_attempt_cannot_start_or_store_late_data() {
        let f = Flow::<String>::default();
        let id = uuid::Uuid::new_v4().to_string();
        f.cancel(&id).unwrap();
        assert!(f.begin(&id).is_err());
        let active = uuid::Uuid::new_v4().to_string();
        let a = f.begin(&active).unwrap();
        f.cancel(&id).unwrap();
        assert!(a.check().is_ok());
        f.cancel(&active).unwrap();
        assert!(a.check().is_err());
        assert!(a.data.recover().is_none());
    }
}
