//! Disposable Windows process tree, never a real browser or game.
use std::{process::{Command, Stdio}, time::Duration};
#[cfg(windows)] use std::os::windows::process::CommandExt;
fn spawn(mode: &str, host: &str, profile: &str) -> u32 {
    let exe=std::env::current_exe().unwrap().parent().unwrap().join("msedgewebview2.exe");
    let mut command=Command::new(exe);
    command.args([mode,&format!("--webview-exe-name={host}"),&format!("--user-data-dir={profile}")]).stdin(Stdio::null()).stdout(Stdio::null()).stderr(Stdio::null());
    #[cfg(windows)] command.creation_flags(0x08000000);
    command.spawn().unwrap().id()
}
fn main(){
    let args:Vec<_>=std::env::args().collect();
    if args.get(1).is_some_and(|s|s=="--parent") {
        let pid=spawn("--root",&args[2],&args[3]);
        std::fs::write(&args[4],pid.to_string()).unwrap();return;
    }
    if args.get(1).is_some_and(|s|s=="--root") {
        let host=args.iter().find_map(|v|v.strip_prefix("--webview-exe-name=")).unwrap();
        let profile=args.iter().find_map(|v|v.strip_prefix("--user-data-dir=")).unwrap();
        let _=spawn("--type=renderer",host,profile);
    }
    let millis=args.iter().find_map(|v|v.strip_prefix("--lifetime-ms=")).and_then(|v|v.parse().ok()).unwrap_or(120000);
    std::thread::sleep(Duration::from_millis(millis));
}
