//! Minecraft stays a normal GUI application; its console is captured by the launcher.
use std::{path::Path, process::Stdio};

pub(crate) fn command(java: &str, game: &Path, jvm: &[String], args: &[String]) -> tokio::process::Command {
    let mut command = tokio::process::Command::new(java);
    command.args(jvm).args(args).current_dir(game)
        .stdin(Stdio::piped()).stdout(Stdio::piped()).stderr(Stdio::piped());
    #[cfg(windows)]
    command.creation_flags(0x08000000); // CREATE_NO_WINDOW; leave Minecraft's own window alone.
    command
}

/// A real render window belonging to the tracked JVM, not a log line or process spawn.
/// None means this platform cannot provide Windows window observations.
pub(crate) fn visible_window(pid:u32)->Option<bool>{
    #[cfg(windows)] {Some(windows_window::visible(pid))}
    #[cfg(not(windows))] {let _=pid;None}
}
#[cfg(windows)] mod windows_window {
    use std::ffi::c_void;
    type Hwnd=*mut c_void;
    #[repr(C)] #[derive(Default)] struct Rect{left:i32,top:i32,right:i32,bottom:i32}
    #[link(name="user32")] unsafe extern "system" {
        fn EnumWindows(callback:unsafe extern "system" fn(Hwnd,isize)->i32,data:isize)->i32;
        fn IsWindowVisible(window:Hwnd)->i32;
        fn GetWindowThreadProcessId(window:Hwnd,pid:*mut u32)->u32;
        fn GetClassNameW(window:Hwnd,text:*mut u16,max:i32)->i32;
        fn GetClientRect(window:Hwnd,rect:*mut Rect)->i32;
    }
    #[link(name="dwmapi")] unsafe extern "system" {fn DwmGetWindowAttribute(window:Hwnd,attribute:u32,value:*mut c_void,size:u32)->i32;}
    struct Search{pid:u32,found:bool}
    fn render_class(name:&str)->bool{matches!(name,"GLFW30"|"SDL_app"|"LWJGL")}
    unsafe extern "system" fn visit(window:Hwnd,data:isize)->i32{
        let search=unsafe{&mut*(data as *mut Search)};let mut pid=0;
        if unsafe{GetWindowThreadProcessId(window,&mut pid)}==0||pid!=search.pid||unsafe{IsWindowVisible(window)}==0{return 1;}
        let mut name=[0u16;96];let n=unsafe{GetClassNameW(window,name.as_mut_ptr(),name.len() as i32)};
        if n<=0||!render_class(&String::from_utf16_lossy(&name[..n as usize])){return 1;}
        let mut rect=Rect::default();if unsafe{GetClientRect(window,&mut rect)}==0||rect.right-rect.left<160||rect.bottom-rect.top<90{return 1;}
        let mut cloaked=0u32;
        if unsafe{DwmGetWindowAttribute(window,14,(&mut cloaked as *mut u32).cast(),4)}<0||cloaked!=0{return 1;}
        search.found=true;0
    }
    pub(super) fn visible(pid:u32)->bool{
        if pid==0{return false;}
        let mut search=Search{pid,found:false};unsafe{EnumWindows(visit,(&mut search as *mut Search) as isize);}
        search.found
    }
    #[cfg(test)] mod tests{
        use super::*;
        #[link(name="user32")] unsafe extern "system"{
            fn CreateWindowExW(ex:u32,class:*const u16,name:*const u16,style:u32,x:i32,y:i32,w:i32,h:i32,parent:Hwnd,menu:Hwnd,instance:Hwnd,param:Hwnd)->Hwnd;
            fn DestroyWindow(window:Hwnd)->i32;
            fn ShowWindow(window:Hwnd,command:i32)->i32;
            fn RegisterClassW(class:*const Class)->u16;
            fn DefWindowProcW(window:Hwnd,message:u32,w:usize,l:isize)->isize;
        }
        #[repr(C)]struct Class{style:u32,proc:Option<unsafe extern "system" fn(Hwnd,u32,usize,isize)->isize>,extra:i32,window_extra:i32,instance:Hwnd,icon:Hwnd,cursor:Hwnd,background:Hwnd,menu:*const u16,name:*const u16}
        #[test]fn observes_only_a_visible_render_window_of_the_requested_process(){
            let null=std::ptr::null_mut();let class:Vec<u16>="GLFW30\0".encode_utf16().collect();let title:Vec<u16>="SPUDZWARE window observer fixture\0".encode_utf16().collect();
            let registration=Class{style:0,proc:Some(DefWindowProcW),extra:0,window_extra:0,instance:null,icon:null,cursor:null,background:null,menu:std::ptr::null(),name:class.as_ptr()};
            unsafe{RegisterClassW(&registration);}
            let window=unsafe{CreateWindowExW(0,class.as_ptr(),title.as_ptr(),0x00CF0000,0,0,640,480,null,null,null,null)};
            assert!(!window.is_null());
            struct Owned(Hwnd);impl Drop for Owned{fn drop(&mut self){unsafe{DestroyWindow(self.0);}}}let _owned=Owned(window);
            assert!(!visible(std::process::id()));
            unsafe{ShowWindow(window,4);}
            assert!(visible(std::process::id()));assert!(!visible(u32::MAX));
            unsafe{ShowWindow(window,0);}assert!(!visible(std::process::id()));
            assert!(!render_class("ConsoleWindowClass"));assert!(!render_class("SunAwtDialog"));assert!(render_class("SDL_app"));
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn preserves_selected_java_arguments_and_game_directory() {
        let jvm=vec!["-Xmx2048M".into(),"-cp".into(),"a path with spaces".into()];
        let args=vec!["example.Main".into(),"--fixture".into()];
        let command=command("selected-java",Path::new("game with spaces"),&jvm,&args);
        assert_eq!(command.as_std().get_program(),"selected-java");
        assert_eq!(command.as_std().get_current_dir(),Some(Path::new("game with spaces")));
        assert_eq!(command.as_std().get_args().collect::<Vec<_>>(),jvm.iter().chain(&args).map(std::ffi::OsStr::new).collect::<Vec<_>>());
    }
    #[cfg(windows)]
    #[test]
    fn child_without_console() {
        if std::env::var_os("SPUDZWARE_CONSOLE_TEST").is_none(){return;}
        #[link(name="kernel32")] unsafe extern "system" {fn GetConsoleWindow()->*mut std::ffi::c_void;}
        assert!(unsafe{GetConsoleWindow()}.is_null(),"Minecraft child unexpectedly acquired a console");
        let mut text=String::new();std::io::Read::read_to_string(&mut std::io::stdin(),&mut text).unwrap();
        assert_eq!(text,"private-pipe-fixture");println!("stdout-fixture");eprintln!("stderr-fixture");
    }
    #[cfg(windows)]
    #[tokio::test]
    async fn hidden_process_keeps_private_stdin_and_both_log_streams() {
        use tokio::io::AsyncWriteExt;
        let exe=std::env::current_exe().unwrap();let game=tempfile::tempdir().unwrap();
        let args=vec!["--exact".into(),"game_process::tests::child_without_console".into(),"--nocapture".into()];
        let mut process=command(exe.to_str().unwrap(),game.path(),&[],&args);
        process.env("SPUDZWARE_CONSOLE_TEST","1");
        let mut child=process.spawn().unwrap();
        child.stdin.take().unwrap().write_all(b"private-pipe-fixture").await.unwrap();
        let output=tokio::time::timeout(std::time::Duration::from_secs(15),child.wait_with_output()).await.unwrap().unwrap();
        assert!(output.status.success(),"{}",String::from_utf8_lossy(&output.stderr));
        assert!(String::from_utf8_lossy(&output.stdout).contains("stdout-fixture"));
        assert!(String::from_utf8_lossy(&output.stderr).contains("stderr-fixture"));
    }
}
