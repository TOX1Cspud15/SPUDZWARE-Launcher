use launcher_core::{Launcher, Request};
use std::{future::Future, sync::Arc};

fn future_size<A, B, F: Future>(_: impl FnOnce(A, B) -> F) -> usize {
    std::mem::size_of::<F>()
}

#[test]
fn command_future_does_not_embed_the_entire_operation_tree() {
    // Merely constructing a command future happens on Tauri's Windows UI thread,
    // before Tokio can schedule it. Measure the actual type without opening a
    // database, touching accounts or starting any operation.
    let bytes = future_size(|core: Arc<Launcher>, request: Request| core.dispatch(request));
    println!("launcher_core_dispatch_future_bytes={bytes}");
    assert!(bytes <= 16 * 1024, "Command future grew to {bytes} bytes; keep operation state behind a heap boundary");
}

#[test]
fn startup_and_read_only_navigation_fit_a_windows_sized_stack() {
    std::thread::Builder::new()
        .name("windows-sized-startup".into())
        .stack_size(1024 * 1024)
        .spawn(|| {
            let temp = tempfile::tempdir().unwrap();
            let runtime = tokio::runtime::Builder::new_current_thread().enable_all().build().unwrap();
            runtime.block_on(async {
                let core = Launcher::new(temp.path().to_path_buf()).unwrap();
                for action in ["bootstrap", "operation_tasks", "downloads"] {
                    let result = core.clone().dispatch(Request {action:action.into(), payload:serde_json::json!({})}).await;
                    assert!(result.is_ok(), "{action}: {result:?}");
                }
                assert!(core.can_close());
            });
        })
        .unwrap()
        .join()
        .unwrap();
}
