use std::{collections::VecDeque, ffi::OsString, path::PathBuf, sync::Mutex};

#[derive(Default)]
pub struct PendingPacks(Mutex<VecDeque<String>>);
impl PendingPacks {
    pub fn from_args(args: impl IntoIterator<Item = OsString>) -> Self {
        let pending=Self::default();pending.enqueue(args);pending
    }
    pub fn enqueue(&self,args:impl IntoIterator<Item=OsString>) {
        let mut queue=self.0.lock().unwrap_or_else(|p|p.into_inner());
        for arg in args.into_iter().skip(1) {
            let path=PathBuf::from(arg);
            let extension=path.extension().and_then(|s|s.to_str()).unwrap_or("").to_ascii_lowercase();
            if !["spw","mrpack","zip"].contains(&extension.as_str())||!path.is_file(){continue;}
            if let Ok(path)=path.canonicalize(){let value=path.to_string_lossy().into_owned();if queue.len()<8&&!queue.contains(&value){queue.push_back(value);}}
        }
    }
    pub fn take(&self)->Option<String>{self.0.lock().unwrap_or_else(|p|p.into_inner()).pop_front()}
}

#[cfg(test)] mod tests {
 use super::*;
 #[test] fn accepts_a_real_pack_with_spaces_but_rejects_other_files_and_urls(){
  let root=std::env::temp_dir().join(format!("spudzware-open-{}",std::process::id()));std::fs::create_dir_all(&root).unwrap();
  let pack=root.join("Friends setup.spw");let executable=root.join("other.exe");std::fs::write(&pack,b"fixture").unwrap();std::fs::write(&executable,b"fixture").unwrap();
  let pending=PendingPacks::from_args([OsString::from("launcher"),pack.clone().into_os_string(),executable.into_os_string(),OsString::from("https://example.invalid/file.spw")]);
  assert_eq!(pending.take(),Some(pack.canonicalize().unwrap().to_string_lossy().into_owned()));assert!(pending.take().is_none());std::fs::remove_dir_all(root).unwrap();
 }
}
