//! Physical window placement. Saved inner sizes must never be restored as outer
//! frame sizes; that makes a resizable Windows window grow on every reopen.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Rect { pub x:i32, pub y:i32, pub width:u32, pub height:u32 }
#[derive(Clone, Copy, Debug)]
pub struct Screen { pub work:Rect, pub scale:f64 }
#[derive(Clone, Copy, Debug, Default)]
pub struct Frame { pub width:u32, pub height:u32 }
#[derive(Clone, Copy, Debug)]
pub struct Saved { pub rect:Rect, pub inner:bool, pub maximized:bool }
#[derive(Clone, Copy, Debug)]
pub struct Placement { pub inner:Rect, pub minimum:(u32,u32), pub maximized:bool }

fn overlap(a:Rect,b:Rect)->i64 {
    let width=(i64::from(a.x)+i64::from(a.width)).min(i64::from(b.x)+i64::from(b.width))-i64::from(a.x).max(i64::from(b.x));
    let height=(i64::from(a.y)+i64::from(a.height)).min(i64::from(b.y)+i64::from(b.height))-i64::from(a.y).max(i64::from(b.y));
    width.max(0)*height.max(0)
}
pub fn fit(saved:Saved,screens:&[Screen],frame:Frame)->Option<Placement> {
    let screen=screens.iter().filter(|s|s.work.width>frame.width&&s.work.height>frame.height)
        .reduce(|best,next|if overlap(saved.rect,next.work)>overlap(saved.rect,best.work){next}else{best})?;
    let work=screen.work;
    let scale=if screen.scale.is_finite(){screen.scale.clamp(0.5,4.)}else{1.};
    let max_width=work.width-frame.width;let max_height=work.height-frame.height;
    let minimum=((960.*scale).round() as u32,(640.*scale).round() as u32);
    let minimum=(minimum.0.min(max_width),minimum.1.min(max_height));
    // Old releases saved the maximized outer frame including Windows' invisible
    // resize border. Recognize that exact legacy shape without growing it.
    let legacy_max=!saved.inner
        && (i64::from(saved.rect.width)-i64::from(work.width)-i64::from(frame.width)).abs()<=2
        // Maximized borders are symmetric. The normal custom-titlebar frame
        // can be 16x9 even when the old maximized frame was 16x16.
        && (i64::from(saved.rect.height)-i64::from(work.height)-i64::from(frame.width)).abs()<=2
        && (i64::from(saved.rect.x)+i64::from(frame.width/2)-i64::from(work.x)).abs()<=2
        && (i64::from(saved.rect.y)+i64::from(frame.width/2)-i64::from(work.y)).abs()<=2;
    let default=(1280.*scale,820.*scale);
    let width=if legacy_max {default.0 as u32} else if saved.inner {saved.rect.width} else {saved.rect.width.saturating_sub(frame.width)};
    let height=if legacy_max {default.1 as u32} else if saved.inner {saved.rect.height} else {saved.rect.height.saturating_sub(frame.height)};
    let width=width.clamp(minimum.0,max_width);let height=height.clamp(minimum.1,max_height);
    let intersects=screens.iter().any(|s|overlap(saved.rect,s.work)>0);
    let x=if legacy_max||!intersects {i64::from(work.x)+(i64::from(max_width)-i64::from(width))/2}else{i64::from(saved.rect.x)};
    let y=if legacy_max||!intersects {i64::from(work.y)+(i64::from(max_height)-i64::from(height))/2}else{i64::from(saved.rect.y)};
    Some(Placement { inner:Rect {
        x:x.clamp(i64::from(work.x),i64::from(work.x)+i64::from(max_width-width)) as i32,
        y:y.clamp(i64::from(work.y),i64::from(work.y)+i64::from(max_height-height)) as i32,width,height},minimum,maximized:saved.maximized||legacy_max })
}

#[cfg(test)] mod tests {
    use super::*;
    const FRAME:Frame=Frame{width:16,height:16};
    fn screen(x:i32,y:i32,w:u32,h:u32,scale:f64)->Screen{Screen{work:Rect{x,y,width:w,height:h},scale}}
    #[test] fn legacy_outer_frame_is_converted_once_and_never_grows_on_reopen(){
        let screens=[screen(0,0,1920,1032,1.)];let mut saved=Saved{rect:Rect{x:100,y:100,width:1296,height:836},inner:false,maximized:false};
        for _ in 0..10 {let p=fit(saved,&screens,FRAME).unwrap();assert_eq!((p.inner.width,p.inner.height),(1280,820));saved=Saved{rect:p.inner,inner:true,maximized:false};}
    }
    #[test] fn observed_1936_by_1048_legacy_maximized_record_is_recovered(){
        let p=fit(Saved{rect:Rect{x:-8,y:-8,width:1936,height:1048},inner:false,maximized:false},&[screen(0,0,1920,1032,1.)],FRAME).unwrap();
        assert!(p.maximized);assert_eq!((p.inner.width,p.inner.height),(1280,820));assert!(p.inner.x>=0&&p.inner.y>=0);
    }
    #[test] fn moved_or_smaller_display_keeps_the_whole_frame_in_work_area(){
        let p=fit(Saved{rect:Rect{x:2400,y:600,width:3440,height:1440},inner:true,maximized:false},&[screen(0,0,1920,1032,1.25)],FRAME).unwrap();
        assert!(p.inner.x>=0&&p.inner.y>=0);assert!(p.inner.x as u32+p.inner.width+16<=1920);assert!(p.inner.y as u32+p.inner.height+16<=1032);
    }
    #[test] fn legacy_maximized_bounds_use_maximized_borders_not_the_normal_titlebar_frame(){
        let p=fit(Saved{rect:Rect{x:-8,y:-8,width:1936,height:1048},inner:false,maximized:false},&[screen(0,0,1920,1032,1.)],Frame{width:16,height:9}).unwrap();
        assert!(p.maximized);assert_eq!((p.inner.width,p.inner.height),(1280,820));
    }
    #[test] fn negative_monitor_coordinates_and_taskbar_offsets_are_valid(){
        let work=screen(-2560,40,2560,1400,1.);let p=fit(Saved{rect:Rect{x:-2300,y:120,width:1280,height:820},inner:true,maximized:false},&[work,screen(0,0,1920,1032,1.)],FRAME).unwrap();
        assert_eq!((p.inner.x,p.inner.y),(-2300,120));
    }
    #[test] fn tiny_high_dpi_work_area_bounds_the_minimum_too(){
        let p=fit(Saved{rect:Rect{x:0,y:0,width:4000,height:3000},inner:true,maximized:true},&[screen(0,0,1024,720,2.)],FRAME).unwrap();
        assert_eq!(p.minimum,(1008,704));assert_eq!((p.inner.width,p.inner.height),(1008,704));assert!(p.maximized);
    }
    #[test] fn empty_and_invalid_monitors_do_not_attempt_a_placement(){
        let s=Saved{rect:Rect{x:0,y:0,width:1280,height:820},inner:true,maximized:false};assert!(fit(s,&[],FRAME).is_none());assert!(fit(s,&[screen(0,0,0,0,1.)],FRAME).is_none());
    }
}
