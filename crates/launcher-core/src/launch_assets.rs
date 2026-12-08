//! Reuse successful hashes only for unchanged, content-addressed NTFS game assets.
//! This never caches Java/mod/account checks or permission to launch a game.
use crate::{diagnostics::MutexExt, security, tasks};
use anyhow::{ensure, Result};
use serde::{Deserialize,Serialize};
use sha2::{Digest,Sha256};
use std::{collections::BTreeMap,fs::{File,OpenOptions},io::Read,path::{Path,PathBuf},sync::{Mutex,atomic::{AtomicU32,AtomicUsize,Ordering}}};

#[derive(Clone,Debug,PartialEq,Eq,Serialize,Deserialize)]
struct Stamp {volume:u32,id:u64,size:u64,created:i64,written:i64,changed:i64}
#[derive(Clone,Serialize,Deserialize)]
struct Entry {sha256:String,stamp:Stamp}
#[derive(Default,Serialize,Deserialize)]
struct Saved {version:u32,files:BTreeMap<String,Entry>}
pub(crate) struct Assets {path:Option<PathBuf>,saved:Mutex<Saved>,hits:AtomicUsize,hashed:AtomicUsize,volume:AtomicU32,parents:Parents}

// Keep each checked ancestor open without write/delete sharing. Once held, it
// cannot be replaced, renamed or converted into a reparse point during this run.
// Child file creation still works, including downloads for other instances.
// Merely opening FILE_READ_ATTRIBUTES does NOT enforce these sharing exclusions;
// the handle must request data/list access (GENERIC_READ).
#[cfg(windows)]
struct Parents {root:PathBuf,held:Mutex<BTreeMap<String,File>>}
#[cfg(windows)]
impl Parents {
    fn new(root:&Path)->Self {Self{root:root.into(),held:Mutex::new(BTreeMap::new())}}
    fn checked(&self,relative:&str,volume:&AtomicU32)->Option<PathBuf>{
        use std::os::windows::fs::{MetadataExt,OpenOptionsExt};
        if !eligible(relative){return None;}
        let mut held=self.held.recover();
        let mut path=self.root.clone();
        let mut key=String::new();
        for part in std::iter::once("").chain(relative.split('/').take(4)) {
            if !part.is_empty(){if !key.is_empty(){key.push('/');}key.push_str(part);path.push(part);}
            if !held.contains_key(&key){
                let file=OpenOptions::new().read(true).share_mode(1)
                    .custom_flags(0x02200000).open(&path).ok()?; // BACKUP_SEMANTICS | OPEN_REPARSE_POINT
                let attributes=file.metadata().ok()?.file_attributes();
                if attributes&0x410!=0x10{return None;}
                if key.is_empty(){volume.store(ntfs_volume(&file)?,Ordering::Relaxed);}
                held.insert(key.clone(),file);
            }
        }
        Some(self.root.join(relative))
    }
}
#[cfg(not(windows))] struct Parents;
#[cfg(not(windows))] impl Parents {
    fn new(_: &Path)->Self{Self}
    fn checked(&self,_:&str,_:&AtomicU32)->Option<PathBuf>{None}
}
fn eligible(relative:&str)->bool {
    let parts:Vec<_>=relative.split('/').collect();
    parts.len()==5&&parts[0]=="downloads"&&parts[1]=="assets"&&parts[2]=="objects"
        &&parts[3].len()==2&&parts[4].len()==40&&parts[4].starts_with(parts[3])
        &&parts[3].bytes().chain(parts[4].bytes()).all(|c|c.is_ascii_hexdigit())
}
impl Assets {
    pub(crate) fn load(root:&Path)->Self {
        let path=security::safe_join(root,"settings/verified-assets-v1.json").ok();
        let saved=path.as_ref().and_then(|p|security::read_metadata(p).ok())
            .and_then(|b|serde_json::from_slice::<Saved>(&b).ok())
            .filter(|s|s.version==1&&s.files.len()<=20000).unwrap_or_default();
        Self{path,saved:Mutex::new(saved),hits:AtomicUsize::new(0),hashed:AtomicUsize::new(0),volume:AtomicU32::new(0),parents:Parents::new(root)}
    }
    pub(crate) fn checked_path(&self,relative:&str)->Option<PathBuf>{self.parents.checked(relative,&self.volume)}
    /// Returns false for unsupported files/filesystems so the caller fully hashes them.
    pub(crate) fn verify(&self,path:&Path,relative:&str,expected:&str)->Result<bool>{
        if !cfg!(windows)||!eligible(relative){return Ok(false);}
        // DELETE access participates in Windows sharing checks without requesting
        // file data. No delete operation or DELETE_ON_CLOSE flag is used. Merely
        // requesting attributes would NOT exclude a concurrent writer/rename.
        let Ok(lease)=metadata_lease(path) else{return Ok(false)};
        let Some(before)=stamp(&lease,&self.volume) else{return Ok(false)};
        let known=self.saved.recover().files.get(relative).cloned();
        if known.is_some_and(|e|e.sha256.eq_ignore_ascii_case(expected)&&e.stamp==before){
            self.hits.fetch_add(1,Ordering::Relaxed);return Ok(true);
        }
        // The reader shares DELETE so it can coexist with our metadata lease.
        // That lease itself denies delete/write sharing until hashing finishes.
        let mut file=asset_reader(path)?;
        ensure!(stamp(&file,&self.volume).as_ref()==Some(&before),"Game asset changed before it was checked; retry Play");
        let mut hash=Sha256::new();let mut buffer=[0u8;65536];
        loop{tasks::check()?;let n=file.read(&mut buffer)?;if n==0{break;}hash.update(&buffer[..n]);}
        ensure!(hex::encode(hash.finalize()).eq_ignore_ascii_case(expected),"Asset checksum verification failed");
        let after=stamp(&file,&self.volume);
        ensure!(after.as_ref()==Some(&before),"Game asset changed while it was checked; retry Play");
        self.hashed.fetch_add(1,Ordering::Relaxed);
        let mut saved=self.saved.recover();
        if saved.files.len()<20000||saved.files.contains_key(relative){saved.files.insert(relative.into(),Entry{sha256:expected.to_ascii_lowercase(),stamp:before});}
        Ok(true)
    }
    pub(crate) fn finish(&self){
        // An unavailable/damaged optional cache costs speed, never disables validation.
        if self.hashed.load(Ordering::Relaxed)==0{return;}
        if let Some(path)=&self.path {
            let mut saved=self.saved.recover();saved.version=1;
            if let Ok(bytes)=serde_json::to_vec(&*saved){if bytes.len()<=8*1024*1024{let _=security::atomic_write(path,&bytes);}}
        }
    }
    pub(crate) fn counts(&self)->(usize,usize){(self.hits.load(Ordering::Relaxed),self.hashed.load(Ordering::Relaxed))}
    pub(crate) fn known_count(&self)->usize{self.saved.recover().files.len()}
    #[cfg(test)] pub(crate) fn memory(root:&Path)->Self{Self{path:None,saved:Mutex::new(Saved::default()),hits:AtomicUsize::new(0),hashed:AtomicUsize::new(0),volume:AtomicU32::new(0),parents:Parents::new(root)}}
}
fn metadata_lease(path:&Path)->std::io::Result<File>{
    let mut options=OpenOptions::new();
    #[cfg(windows)] {use std::os::windows::fs::OpenOptionsExt;options.access_mode(0x10080).share_mode(1).custom_flags(0x00200000);}
    #[cfg(not(windows))] options.read(true);
    options.open(path)
}
fn asset_reader(path:&Path)->std::io::Result<File>{
    let mut options=OpenOptions::new();options.read(true);
    #[cfg(windows)] {use std::os::windows::fs::OpenOptionsExt;options.share_mode(5).custom_flags(0x00200000);}
    options.open(path)
}
#[cfg(not(windows))] fn stamp(_: &File,_:&AtomicU32)->Option<Stamp>{None}
#[cfg(windows)] fn ntfs_volume(file:&File)->Option<u32>{
    use std::{ffi::c_void,os::windows::io::AsRawHandle};
    #[link(name="kernel32")] unsafe extern "system"{
        fn GetVolumeInformationByHandleW(h:*mut c_void,name:*mut u16,n:u32,serial:*mut u32,max:*mut u32,flags:*mut u32,fs:*mut u16,fs_n:u32)->i32;
    }
    let mut fs=[0u16;16];let mut serial=0;
    if unsafe{GetVolumeInformationByHandleW(file.as_raw_handle(),std::ptr::null_mut(),0,&mut serial,std::ptr::null_mut(),std::ptr::null_mut(),fs.as_mut_ptr(),fs.len() as u32)}==0{return None;}
    (String::from_utf16_lossy(&fs[..fs.iter().position(|v|*v==0).unwrap_or(fs.len())])=="NTFS"&&serial!=0).then_some(serial)
}
#[cfg(windows)] fn stamp(file:&File,volume:&AtomicU32)->Option<Stamp>{
    use std::{ffi::c_void,os::windows::io::AsRawHandle};
    #[repr(C)] #[derive(Default)] struct FileTime{low:u32,high:u32}
    #[repr(C)] #[derive(Default)] struct Info{attributes:u32,created:FileTime,accessed:FileTime,written:FileTime,volume:u32,size_high:u32,size_low:u32,links:u32,id_high:u32,id_low:u32}
    #[repr(C)] #[derive(Default)] struct Basic{created:i64,accessed:i64,written:i64,changed:i64,attributes:u32}
    #[link(name="kernel32")] unsafe extern "system" {
        fn GetFileInformationByHandle(h:*mut c_void,info:*mut Info)->i32;
        fn GetFileInformationByHandleEx(h:*mut c_void,class:u32,info:*mut c_void,size:u32)->i32;
    }
    let h=file.as_raw_handle();let mut info=Info::default();let mut basic=Basic::default();
    unsafe {
        if GetFileInformationByHandle(h,&mut info)==0||GetFileInformationByHandleEx(h,0,(&mut basic as *mut Basic).cast(),std::mem::size_of::<Basic>() as u32)==0{return None;}
    }
    if basic.attributes&0x410!=0||info.volume==0||basic.changed<=0{return None;}
    if volume.load(Ordering::Relaxed)!=info.volume {
        if ntfs_volume(file)!=Some(info.volume){return None;}
        volume.store(info.volume,Ordering::Relaxed);
    }
    Some(Stamp{volume:info.volume,id:((info.id_high as u64)<<32)|info.id_low as u64,size:((info.size_high as u64)<<32)|info.size_low as u64,created:basic.created,written:basic.written,changed:basic.changed})
}

#[cfg(test)] mod tests {
    use super::*;
    const REL:&str="downloads/assets/objects/ab/abcdef0123456789012345678901234567890123";
    #[test] fn only_content_addressed_assets_are_eligible(){
        assert!(eligible(REL));
        for path in ["downloads/assets/indexes/26.json","downloads/libraries/test.jar","instances/x/mods/test.jar","downloads/assets/objects/aa/abcdef0123456789012345678901234567890123","../downloads/assets/objects/ab/abcdef0123456789012345678901234567890123"]{assert!(!eligible(path),"{path}");}
    }
    #[cfg(windows)] #[test] fn ntfs_cache_checks_change_time_even_if_length_and_write_time_are_restored(){
        let dir=tempfile::tempdir().unwrap();let path=dir.path().join(REL);std::fs::create_dir_all(path.parent().unwrap()).unwrap();std::fs::write(&path,b"verified asset").unwrap();
        let file=File::open(&path).unwrap();let original=file.metadata().unwrap().modified().unwrap();assert!(stamp(&file,&AtomicU32::new(0)).is_some(),"Windows fixture must use local NTFS");drop(file);
        let expected=hex::encode(Sha256::digest(b"verified asset"));let cache=Assets::load(dir.path());
        assert!(cache.verify(&path,REL,&expected).unwrap());assert_eq!(cache.counts(),(0,1));cache.finish();
        let loaded=Assets::load(dir.path());assert!(loaded.verify(&path,REL,&expected).unwrap());assert_eq!(loaded.counts(),(1,0));
        std::thread::sleep(std::time::Duration::from_millis(2));std::fs::write(&path,b"corrupt! asset").unwrap();
        File::options().write(true).open(&path).unwrap().set_times(std::fs::FileTimes::new().set_modified(original)).unwrap();
        assert!(loaded.verify(&path,REL,&expected).is_err());
        std::fs::write(&path,b"verified asset").unwrap();assert!(loaded.verify(&path,REL,&expected).unwrap());
        std::fs::remove_file(&path).unwrap();assert!(!loaded.verify(&path,REL,&expected).unwrap());
    }
    #[cfg(windows)] #[test] fn new_receipt_bad_cache_and_replacement_cannot_reuse_an_old_hash(){
        let dir=tempfile::tempdir().unwrap();let path=dir.path().join(REL);std::fs::create_dir_all(path.parent().unwrap()).unwrap();std::fs::write(&path,b"first").unwrap();
        let expected=hex::encode(Sha256::digest(b"first"));let cache=Assets::load(dir.path());cache.verify(&path,REL,&expected).unwrap();cache.finish();
        assert!(cache.verify(&path,REL,&hex::encode(Sha256::digest(b"other"))).is_err());
        std::fs::rename(&path,path.with_extension("old")).unwrap();std::fs::write(&path,b"other").unwrap();assert!(cache.verify(&path,REL,&expected).is_err());
        std::fs::write(dir.path().join("settings/verified-assets-v1.json"),b"not json").unwrap();assert!(Assets::load(dir.path()).verify(&path,REL,&expected).is_err());
    }
    #[cfg(windows)] #[test] fn parent_guards_block_path_replacement_but_allow_other_downloads(){
        use std::os::windows::fs::OpenOptionsExt;
        let dir=tempfile::tempdir().unwrap();let path=dir.path().join(REL);
        std::fs::create_dir_all(path.parent().unwrap()).unwrap();std::fs::write(&path,b"asset").unwrap();
        let cache=Assets::load(dir.path());assert_eq!(cache.checked_path(REL),Some(path.clone()));
        assert!(std::fs::rename(path.parent().unwrap(),path.parent().unwrap().with_extension("moved")).is_err());
        assert!(OpenOptions::new().write(true).share_mode(7).custom_flags(0x02200000).open(path.parent().unwrap()).is_err());
        std::fs::write(path.parent().unwrap().join("another-download"),b"other instance").unwrap();
        std::fs::create_dir(path.parent().unwrap().join("another-directory")).unwrap();
        // An existing writer means the fast ancestor lock is unavailable: use the
        // original per-file path checks instead, never trust an unlocked path.
        drop(cache);
        let writer=OpenOptions::new().write(true).share_mode(7).custom_flags(0x02200000).open(path.parent().unwrap()).unwrap();
        let fallback=Assets::load(dir.path());assert_eq!(fallback.checked_path(REL),None);drop(writer);
        assert_eq!(fallback.checked_path(REL),Some(path));
    }
    #[cfg(windows)] #[test] fn metadata_lease_excludes_writers_and_replacement_without_reading_data(){
        let dir=tempfile::tempdir().unwrap();let path=dir.path().join("asset");std::fs::write(&path,b"asset").unwrap();
        let guard=metadata_lease(&path).unwrap();
        let mut reader=asset_reader(&path).unwrap();let mut bytes=Vec::new();reader.read_to_end(&mut bytes).unwrap();assert_eq!(bytes,b"asset");
        assert!(std::fs::write(&path,b"changed").is_err());assert!(std::fs::rename(&path,dir.path().join("replaced")).is_err());drop(reader);drop(guard);
        assert_eq!(std::fs::read(&path).unwrap(),b"asset");
        std::fs::write(&path,b"changed").unwrap();
    }
    #[cfg(windows)] #[test] fn existing_reader_without_delete_sharing_uses_full_hash_fallback(){
        use std::os::windows::fs::OpenOptionsExt;
        let dir=tempfile::tempdir().unwrap();let path=dir.path().join(REL);std::fs::create_dir_all(path.parent().unwrap()).unwrap();std::fs::write(&path,b"asset").unwrap();
        let expected=hex::encode(Sha256::digest(b"asset"));let cache=Assets::load(dir.path());
        let reader=OpenOptions::new().read(true).share_mode(1).open(&path).unwrap();
        assert!(!cache.verify(&path,REL,&expected).unwrap());assert_eq!(cache.counts(),(0,0));
        security::verify(&path,&BTreeMap::from([("sha256".into(),expected.clone())])).unwrap();drop(reader);
        assert!(cache.verify(&path,REL,&expected).unwrap());assert_eq!(cache.counts(),(0,1));
    }
}
