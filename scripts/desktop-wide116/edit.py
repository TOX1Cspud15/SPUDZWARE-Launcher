from pathlib import Path
r=Path(__file__).resolve().parents[2]
p=r/'src-tauri/src/main.rs';s=p.read_text(encoding='utf-8')
s=s.replace('mod startup_profile;','mod startup_profile;\nmod window_geometry;',1)
s=s.replace('    lifecycle: Mutex<Option<Lifecycle>>,','    lifecycle: Mutex<Option<Lifecycle>>,\n    normal_window: Mutex<Option<Value>>,',1)
needle='            lifecycle: Mutex::new('
at=s.index(needle);s=s[:at]+'            normal_window: Mutex::new(None),\n'+s[at:]
a=s.index('fn restore_geometry(');b=s.index('#[tauri::command]',a)
s=s[:a]+'''fn normal_geometry(window:&tauri::Window)->Option<Value> {
    if window.is_maximized().ok()? || window.is_minimized().ok()? {return None;}
    let size=window.inner_size().ok()?;let pos=window.outer_position().ok()?;
    if size.width==0||size.height==0{return None;}
    Some(json!({"width":size.width,"height":size.height,"x":pos.x,"y":pos.y,"sizeKind":"inner"}))
}
fn restore_geometry(app: &tauri::AppHandle, core: &Launcher) {
    use window_geometry::{Frame,Rect,Saved,Screen};
    let Some(window)=app.get_webview_window("main") else{return;};
    let Ok(settings)=core.store.settings() else{return;};
    let Some(saved)=settings.window else{return;};
    let (Some(width),Some(height))=(saved["width"].as_u64(),saved["height"].as_u64()) else{return;};
    if width==0||height==0||width>8192||height>8192{return;}
    let Ok(monitors)=window.available_monitors() else{return;};
    let screens:Vec<_>=monitors.iter().map(|m|{let area=m.work_area();Screen{work:Rect{x:area.position.x,y:area.position.y,width:area.size.width,height:area.size.height},scale:m.scale_factor()}}).collect();
    let (Ok(inner),Ok(outer))=(window.inner_size(),window.outer_size()) else{return;};
    let frame=Frame{width:outer.width.saturating_sub(inner.width),height:outer.height.saturating_sub(inner.height)};
    let saved=Saved{rect:Rect{x:saved["x"].as_i64().and_then(|x|i32::try_from(x).ok()).unwrap_or(0),y:saved["y"].as_i64().and_then(|y|i32::try_from(y).ok()).unwrap_or(0),width:width as u32,height:height as u32},inner:saved["sizeKind"]=="inner",maximized:saved["maximized"].as_bool().unwrap_or(false)};
    let Some(plan)=window_geometry::fit(saved,&screens,frame) else{return;};
    let _=window.set_min_size(Some(tauri::PhysicalSize::new(plan.minimum.0,plan.minimum.1)));
    let _=window.set_size(tauri::PhysicalSize::new(plan.inner.width,plan.inner.height));
    let _=window.set_position(tauri::PhysicalPosition::new(plan.inner.x,plan.inner.y));
    *app.state::<Arc<Startup>>().normal_window.recover()=Some(json!({"width":plan.inner.width,"height":plan.inner.height,"x":plan.inner.x,"y":plan.inner.y,"sizeKind":"inner"}));
    if plan.maximized {let _=window.maximize();}
}
''' +s[b:]
old='.on_window_event(|window,event|{if let tauri::WindowEvent::CloseRequested{api,..}=event{'
new='''.on_window_event(|window,event|{
            if matches!(event,tauri::WindowEvent::Moved(_)|tauri::WindowEvent::Resized(_)|tauri::WindowEvent::ScaleFactorChanged{..}) {
                if let Some(state)=window.try_state::<Arc<Startup>>() {if let Some(value)=normal_geometry(window){*state.normal_window.recover()=Some(value);}}
            }
            if let tauri::WindowEvent::CloseRequested{api,..}=event{'''
assert old in s;s=s.replace(old,new,1)
old='''if !core.store.settings_damaged(){if let (Ok(size),Ok(pos),Ok(mut s))=(window.outer_size(),window.outer_position(),core.store.settings()){s.window=Some(json!({"width":size.width,"height":size.height,"x":pos.x,"y":pos.y}));if let Err(e)=core.store.put_settings(&s){state.diagnostics.error("window-settings",&e.to_string());}}}'''
new='''if !core.store.settings_damaged(){if let Ok(mut settings)=core.store.settings(){
                    let normal=normal_geometry(window).or_else(||state.normal_window.recover().clone());
                    if let Some(mut value)=normal {value["maximized"]=json!(window.is_maximized().unwrap_or(false));settings.window=Some(value);if let Err(e)=core.store.put_settings(&settings){state.diagnostics.error("window-settings",&e.to_string());}}
                }}'''
assert old in s;s=s.replace(old,new,1);p.write_text(s,encoding='utf-8')
p=r/'src/App.tsx';s=p.read_text(encoding='utf-8');old='<div className="page-content">';assert old in s;s=s.replace(old,'<div className={`page-content ${page==="home"?"home-page":""}`}>',1);p.write_text(s,encoding='utf-8')
p=r/'src/quality.css';s=p.read_text(encoding='utf-8');s+='''
/* One Home width constraint, sized within the workspace beside the sidebar. */
.page-content.home-page{width:100%;max-width:2000px;padding-inline:clamp(24px,3vw,64px)}
.home-page .launcher-home{max-width:none;width:100%;margin:0}
.home-page .runtime-home-grid{grid-template-columns:minmax(0,1.25fr) minmax(320px,1fr)}
@media(max-width:1120px){.home-page .runtime-home-grid{grid-template-columns:1fr}}
''';p.write_text(s,encoding='utf-8')
