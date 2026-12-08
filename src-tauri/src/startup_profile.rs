//! Release abandoned SPUDZWARE WebView2 processes before creating a controller.
//! The browser profile, accounts, worlds and other applications are never reset.
use std::path::Path;

#[derive(Clone, Debug)]
struct ProcessRow { pid: u32, parent: u32, name: String }

fn host_name(name: &str, current: &str) -> bool {
    name.eq_ignore_ascii_case(current)
        || name.eq_ignore_ascii_case("spudzware-launcher.exe")
        || name.eq_ignore_ascii_case("SPUDZWARE launcher.exe")
}
fn other_host(rows: &[ProcessRow], me: u32, current: &str) -> bool {
    rows.iter().any(|p| p.pid != me && host_name(&p.name, current))
}
fn abandoned_root(row: &ProcessRow, rows: &[ProcessRow]) -> bool {
    row.name.eq_ignore_ascii_case("msedgewebview2.exe") && row.parent != 0
        && !rows.iter().any(|p| p.pid == row.parent)
}
fn option<'a>(args: &'a [String], key: &str) -> Option<&'a str> {
    args.iter().enumerate().find_map(|(index, arg)| {
        if arg == key { args.get(index + 1).map(String::as_str) }
        else { arg.strip_prefix(key).and_then(|v| v.strip_prefix('=')) }
    })
}
fn owned_args(args: &[String], profile: &Path, current: &str) -> bool {
    let Some(name) = option(args, "--webview-exe-name") else { return false; };
    let Some(folder) = option(args, "--user-data-dir") else { return false; };
    if !host_name(name, current) { return false; }
    match (std::fs::canonicalize(folder), std::fs::canonicalize(profile)) {
        (Ok(a), Ok(b)) => a.to_string_lossy().eq_ignore_ascii_case(&b.to_string_lossy()),
        _ => false,
    }
}
fn descendants(rows: &[ProcessRow], root: u32) -> Vec<u32> {
    let mut ids = vec![root];
    loop {
        let next: Vec<_> = rows.iter().filter(|p| !ids.contains(&p.pid) && ids.contains(&p.parent))
            .map(|p| p.pid).collect();
        if next.is_empty() { break; }
        ids.extend(next);
    }
    ids.reverse(); ids
}

#[derive(Debug, Default)]
pub struct Recovery { pub stopped: Vec<u32>, pub active_owner: bool }

#[cfg(windows)]
mod windows {
    use super::*;
    use std::{ffi::c_void, io, mem, ptr, time::{Duration, Instant}};
    type Handle = *mut c_void;
    #[repr(C)]
    struct ProcessEntry {
        size: u32, usage: u32, pid: u32, heap: usize, module: u32,
        threads: u32, parent: u32, priority: i32, flags: u32, name: [u16; 260],
    }
    #[repr(C)]
    struct UnicodeString { length: u16, maximum: u16, buffer: *const u16 }
    #[link(name = "kernel32")]
    extern "system" {
        fn CreateToolhelp32Snapshot(flags: u32, pid: u32) -> Handle;
        fn Process32FirstW(snapshot: Handle, entry: *mut ProcessEntry) -> i32;
        fn Process32NextW(snapshot: Handle, entry: *mut ProcessEntry) -> i32;
        fn CloseHandle(handle: Handle) -> i32;
        fn OpenProcess(access: u32, inherit: i32, pid: u32) -> Handle;
        fn QueryFullProcessImageNameW(handle: Handle, flags: u32, value: *mut u16, count: *mut u32) -> i32;
        fn TerminateProcess(handle: Handle, code: u32) -> i32;
        fn WaitForSingleObject(handle: Handle, millis: u32) -> u32;
        fn LocalFree(pointer: Handle) -> Handle;
        fn GetLastError() -> u32;
    }
    #[link(name = "ntdll")]
    extern "system" {
        fn NtQueryInformationProcess(handle: Handle, class: u32, buffer: *mut c_void, size: u32, needed: *mut u32) -> i32;
    }
    #[link(name = "shell32")]
    extern "system" { fn CommandLineToArgvW(command: *const u16, count: *mut i32) -> *mut *mut u16; }
    struct OwnedHandle(Handle);
    // Kernel process handles can be waited/signalled from another thread. Each
    // handle remains uniquely owned; it never refers to a subsequently reused PID.
    unsafe impl Send for OwnedHandle {}
    impl Drop for OwnedHandle { fn drop(&mut self) { unsafe { CloseHandle(self.0); } } }
    fn snapshot() -> io::Result<Vec<ProcessRow>> {
        let handle = unsafe { CreateToolhelp32Snapshot(2, 0) };
        if handle == -1isize as Handle { return Err(io::Error::last_os_error()); }
        let handle = OwnedHandle(handle);
        let mut entry: ProcessEntry = unsafe { mem::zeroed() };
        entry.size = mem::size_of::<ProcessEntry>() as u32;
        if unsafe { Process32FirstW(handle.0, &mut entry) } == 0 { return Err(io::Error::last_os_error()); }
        let mut result = vec![];
        loop {
            let length = entry.name.iter().position(|v| *v == 0).unwrap_or(260);
            result.push(ProcessRow { pid: entry.pid, parent: entry.parent, name: String::from_utf16_lossy(&entry.name[..length]) });
            if result.len() > 100000 { return Err(io::Error::other("Process snapshot exceeded its safe bound")); }
            if unsafe { Process32NextW(handle.0, &mut entry) } == 0 {
                if unsafe { GetLastError() } != 18 { return Err(io::Error::last_os_error()); }
                break;
            }
        }
        Ok(result)
    }
    fn command(handle: Handle) -> Option<Vec<String>> {
        let mut needed = 0;
        unsafe { NtQueryInformationProcess(handle, 60, ptr::null_mut(), 0, &mut needed); }
        if needed < mem::size_of::<UnicodeString>() as u32 || needed > 128 * 1024 { return None; }
        // usize storage gives the returned UNICODE_STRING its required alignment.
        let mut bytes = vec![0usize; (needed as usize).div_ceil(mem::size_of::<usize>())];
        let allocated = bytes.len() * mem::size_of::<usize>();
        if unsafe { NtQueryInformationProcess(handle, 60, bytes.as_mut_ptr().cast(), needed, &mut needed) } < 0 { return None; }
        let value = unsafe { &*(bytes.as_ptr().cast::<UnicodeString>()) };
        let base = bytes.as_ptr() as usize; let start = value.buffer as usize;
        if value.length % 2 != 0 || start < base || start.checked_add(value.length as usize)? > base.checked_add(allocated)? { return None; }
        let text = String::from_utf16(unsafe { std::slice::from_raw_parts(value.buffer, value.length as usize / 2) }).ok()?;
        let text: Vec<_> = text.encode_utf16().chain(Some(0)).collect();
        let mut count = 0;
        let argv = unsafe { CommandLineToArgvW(text.as_ptr(), &mut count) };
        if argv.is_null() { return None; }
        let parsed = (|| {
            if !(1..=1024).contains(&count) { return None; }
            let mut result = vec![];
            for index in 0..count as usize {
                let pointer = unsafe { *argv.add(index) };
                let mut length = 0;
                while length < 65536 && unsafe { *pointer.add(length) } != 0 { length += 1; }
                if length == 65536 { return None; }
                result.push(String::from_utf16(unsafe { std::slice::from_raw_parts(pointer, length) }).ok()?);
            }
            Some(result)
        })();
        unsafe { LocalFree(argv.cast()); }
        parsed
    }
    fn owned_process(pid: u32, profile: &Path, current: &str) -> Option<(OwnedHandle, Vec<String>)> {
        // Retain this exact kernel object through verification and termination;
        // never signal a PID that might have been reused after inspection.
        let handle = unsafe { OpenProcess(0x1000 | 0x100000 | 1, 0, pid) };
        if handle.is_null() { return None; }
        let handle = OwnedHandle(handle);
        let mut image = vec![0u16; 32768]; let mut length = image.len() as u32;
        if unsafe { QueryFullProcessImageNameW(handle.0, 0, image.as_mut_ptr(), &mut length) } == 0 { return None; }
        let path = String::from_utf16(&image[..length as usize]).ok()?;
        if !Path::new(&path).file_name()?.to_string_lossy().eq_ignore_ascii_case("msedgewebview2.exe") { return None; }
        let args = command(handle.0)?;
        if !owned_args(&args, profile, current) { return None; }
        Some((handle, args))
    }
    #[derive(Default)]
    pub struct ClosingBrowsers { handles: Vec<(u32, OwnedHandle)> }
    impl ClosingBrowsers {
        pub fn capture(profile: &Path) -> io::Result<Self> {
            let me = std::process::id();
            let current = std::env::current_exe()?.file_name().map(|s|s.to_string_lossy().into_owned()).unwrap_or_default();
            let rows = snapshot()?;
            let mut handles = vec![];
            for row in rows.iter().filter(|row| row.parent == me && row.name.eq_ignore_ascii_case("msedgewebview2.exe")) {
                let Some((root, args)) = owned_process(row.pid, profile, &current) else { continue; };
                if option(&args, "--type").is_some() { continue; }
                for pid in descendants(&rows, row.pid).into_iter().filter(|pid| *pid != row.pid) {
                    if let Some((handle, _)) = owned_process(pid, profile, &current) { handles.push((pid,handle)); }
                }
                handles.push((row.pid, root));
            }
            Ok(Self { handles })
        }
        /// Run on a worker while the UI event loop is still pumping. Controllers
        /// have already been closed. Graceful exit normally needs no signalling.
        pub fn finish(self) -> io::Result<Recovery> {
            self.finish_with_grace(Duration::from_secs(3))
        }
        fn finish_with_grace(self, grace: Duration) -> io::Result<Recovery> {
            let deadline = Instant::now() + grace;
            for (_, handle) in &self.handles {
                let millis = deadline.saturating_duration_since(Instant::now()).as_millis().min(u32::MAX as u128) as u32;
                match unsafe { WaitForSingleObject(handle.0,millis) } {
                    0 | 258 => {}, _ => return Err(io::Error::last_os_error()),
                }
            }
            let mut result = Recovery::default();
            for (pid, handle) in self.handles {
                if unsafe { WaitForSingleObject(handle.0,0) } == 0 { continue; }
                // Only exact profile/host verified browser handles captured as
                // children of THIS launcher, never global WebView or Java PIDs.
                if unsafe { TerminateProcess(handle.0,0) } == 0 { return Err(io::Error::last_os_error()); }
                if unsafe { WaitForSingleObject(handle.0,1000) } != 0 { return Err(io::Error::other("The owned interface process did not finish closing")); }
                result.stopped.push(pid);
            }
            Ok(result)
        }
    }
    #[cfg(test)]
    mod close_tests {
        use super::*;
        use std::{os::windows::process::CommandExt, process::{Command,Stdio}};
        #[test]
        fn normal_close_waits_for_own_profile_only_and_preserves_other_apps() {
            let fixture = std::env::var_os("SPUDZWARE_PROCESS_FIXTURE").expect("owned fixture path");
            let dir = std::env::temp_dir().join(format!("spudzware-close-test-{}",std::process::id()));
            std::fs::create_dir_all(dir.join("profile")).unwrap();
            std::fs::create_dir_all(dir.join("other")).unwrap();
            let browser = dir.join("msedgewebview2.exe");
            let java = dir.join("java.exe");
            std::fs::copy(&fixture,&browser).unwrap(); std::fs::copy(&fixture,&java).unwrap();
            let profile=dir.join("profile");let other=dir.join("other");
            let sentinel=profile.join("keep-account-data");std::fs::write(&sentinel,b"preserve").unwrap();
            let host=std::env::current_exe().unwrap().file_name().unwrap().to_string_lossy().into_owned();
            let spawn=|exe:&Path,path:&Path,name:&str,mode:&str|Command::new(exe)
                .args([mode,&format!("--webview-exe-name={name}"),&format!("--user-data-dir={}",path.display())])
                .stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null()).creation_flags(0x08000000).spawn().unwrap();
            let mut foreign=spawn(&browser,&profile,"OtherApp.exe","--sleep");
            let mut other_profile=spawn(&browser,&other,&host,"--sleep");
            let mut game=spawn(&java,&profile,&host,"--sleep");
            let mut own=spawn(&browser,&profile,&host,"--root");
            std::thread::sleep(Duration::from_millis(150));
            let captured=ClosingBrowsers::capture(&profile).unwrap();
            assert_eq!(captured.handles.len(),2,"own browser + verified renderer only");
            let start=Instant::now();let result=captured.finish_with_grace(Duration::from_millis(50)).unwrap();
            assert_eq!(result.stopped.len(),2);assert!(start.elapsed()<Duration::from_secs(3));
            assert!(own.try_wait().unwrap().is_some());
            assert!(foreign.try_wait().unwrap().is_none());assert!(other_profile.try_wait().unwrap().is_none());assert!(game.try_wait().unwrap().is_none());
            assert_eq!(std::fs::read(&sentinel).unwrap(),b"preserve");
            let mut graceful=spawn(&browser,&profile,&host,"--lifetime-ms=200");
            let captured=ClosingBrowsers::capture(&profile).unwrap();
            assert_eq!(captured.handles.len(),1);
            assert!(captured.finish_with_grace(Duration::from_secs(2)).unwrap().stopped.is_empty());
            graceful.wait().unwrap();
            assert!(ClosingBrowsers::capture(&profile).unwrap().handles.is_empty());
            for child in [&mut foreign,&mut other_profile,&mut game] {child.kill().unwrap();child.wait().unwrap();}
            // Only this fixture directory, after each created process is closed.
            std::fs::remove_dir_all(&dir).unwrap();
        }
    }
    pub(super) fn recover(profile: &Path) -> io::Result<Recovery> {
        if !profile.is_dir() { return Ok(Recovery::default()); }
        let me = std::process::id();
        let current = std::env::current_exe()?.file_name().map(|s| s.to_string_lossy().into_owned()).unwrap_or_default();
        let rows = snapshot()?;
        if other_host(&rows, me, &current) { return Ok(Recovery { active_owner: true, ..Recovery::default() }); }
        let mut result = Recovery::default();
        for row in rows.iter().filter(|row| abandoned_root(row, &rows)) {
            let Some((root_handle, args)) = owned_process(row.pid, profile, &current) else { continue; };
            if option(&args, "--type").is_some() { continue; }
            let fresh = snapshot()?;
            if other_host(&fresh, me, &current) { result.active_owner = true; break; }
            if !fresh.iter().any(|p| p.pid == row.pid && abandoned_root(p, &fresh)) { continue; }
            let mut handles = vec![];
            for pid in descendants(&fresh, row.pid).into_iter().filter(|pid| *pid != row.pid) {
                if let Some((handle, _)) = owned_process(pid, profile, &current) { handles.push((pid, handle)); }
            }
            handles.push((row.pid, root_handle));
            let last = snapshot()?;
            if other_host(&last, me, &current) { result.active_owner = true; break; }
            if !last.iter().any(|p| p.pid == row.pid && abandoned_root(p, &last)) { continue; }
            let deadline = Instant::now() + Duration::from_secs(3);
            for (pid, handle) in handles {
                if unsafe { WaitForSingleObject(handle.0, 0) } == 0 { continue; }
                if unsafe { TerminateProcess(handle.0, 0) } == 0 { continue; }
                let millis = deadline.saturating_duration_since(Instant::now()).as_millis().min(1000) as u32;
                unsafe { WaitForSingleObject(handle.0, millis); }
                result.stopped.push(pid);
            }
        }
        Ok(result)
    }
}

#[cfg(windows)]
pub use windows::ClosingBrowsers;

pub fn recover(profile: &Path) -> std::io::Result<Recovery> {
    #[cfg(windows)] { windows::recover(profile) }
    #[cfg(not(windows))] { let _ = profile; Ok(Recovery::default()) }
}
pub fn default_profile(identifier: &str) -> Option<std::path::PathBuf> {
    if let Some(path) = std::env::var_os("WEBVIEW2_USER_DATA_FOLDER").filter(|s| !s.is_empty()) { return Some(path.into()); }
    std::env::var_os("LOCALAPPDATA").map(|root| std::path::PathBuf::from(root).join(identifier).join("EBWebView"))
}

#[cfg(test)]
mod tests {
    use super::*;
    fn row(pid: u32, parent: u32, name: &str) -> ProcessRow { ProcessRow { pid, parent, name: name.into() } }
    #[test] fn absent_parent_only_matches_browser_roots() {
        let rows = vec![row(10, 9, "msedgewebview2.exe"), row(11,10,"msedgewebview2.exe"),row(12,9,"java.exe")];
        assert!(abandoned_root(&rows[0], &rows)); assert!(!abandoned_root(&rows[1], &rows)); assert!(!abandoned_root(&rows[2], &rows));
    }
    #[test] fn existing_parent_is_never_abandoned() {
        let rows = vec![row(9,1,"anything.exe"),row(10,9,"msedgewebview2.exe")]; assert!(!abandoned_root(&rows[1], &rows));
        assert!(!abandoned_root(&row(10,0,"msedgewebview2.exe"), &[]));
    }
    #[test] fn any_other_launcher_prevents_recovery() {
        let rows = vec![row(1,9,"spudzware-launcher.exe"),row(2,9,"SPUDZWARE launcher.exe")];
        assert!(other_host(&rows, 1, "spudzware-launcher.exe")); assert!(!other_host(&rows[..1], 1, "spudzware-launcher.exe"));
        assert!(!other_host(&[row(2,9,"SearchHost.exe")], 1, "spudzware-launcher.exe"));
    }
    #[test] fn tree_never_includes_siblings_or_other_apps() {
        let rows=vec![row(10,9,"msedgewebview2.exe"),row(11,10,"msedgewebview2.exe"),row(12,11,"msedgewebview2.exe"),row(13,9,"java.exe")];
        assert_eq!(descendants(&rows,10),vec![12,11,10]);
    }
    #[test] fn flags_require_exact_names_and_support_both_windows_forms() {
        assert_eq!(option(&["--user-data-dir=C:/app".into()],"--user-data-dir"),Some("C:/app"));
        assert_eq!(option(&["--user-data-dir".into(),"C:/app".into()],"--user-data-dir"),Some("C:/app"));
        assert!(option(&["--other-user-data-dir=C:/app".into()],"--user-data-dir").is_none());
    }
    #[test] fn profile_and_host_must_both_match() {
        let root=std::env::temp_dir().join(format!("spudzware-profile-check-{}-{}",std::process::id(),std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap().as_nanos()));
        std::fs::create_dir_all(root.join("one")).unwrap();std::fs::create_dir_all(root.join("two")).unwrap();
        let args=vec!["--webview-exe-name=spudzware-launcher.exe".into(),format!("--user-data-dir={}",root.join("one").display())];
        assert!(owned_args(&args,&root.join("one"),"spudzware-launcher.exe")); assert!(!owned_args(&args,&root.join("two"),"spudzware-launcher.exe"));
        let mut wrong=args.clone();wrong[0]="--webview-exe-name=SearchHost.exe".into();assert!(!owned_args(&wrong,&root.join("one"),"spudzware-launcher.exe"));
        std::fs::remove_dir(root.join("one")).unwrap();std::fs::remove_dir(root.join("two")).unwrap();std::fs::remove_dir(root).unwrap();
    }
}
