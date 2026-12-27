//! Video inside the main window on macOS: libmpv runs in the app process and draws via OpenGL into a
//! layer under the transparent WebView, so the UI controls sit directly on the video (like `embed.rs` on
//! Windows, where mpv draws into the window via `--wid`; on macOS a foreign process must not draw into the window).
//!
//! Control stays the same as with a standalone mpv: the `input-ipc-server` option starts the same
//! JSON IPC server inside libmpv, so `mpv.rs` talks to the player the same way.
//!
//! Threads: the event thread (waits for `MPV_EVENT_SHUTDOWN`, collects error messages) and the render thread
//! (OpenGL context, `mpv_render_context_render`). The view and context are created and destroyed by the main thread.

use std::{
    collections::VecDeque,
    ffi::{CStr, CString, c_char, c_int, c_void},
    path::PathBuf,
    sync::{Arc, Condvar, Mutex, OnceLock, PoisonError},
    thread,
};

use objc2::{class, msg_send, runtime::AnyObject};
use objc2_foundation::{NSRect, NSString};
use tauri::{AppHandle, Manager};
use tokio::sync::{oneshot, watch};

use crate::server::MAIN;

/// Where to look for libmpv: bundled in the app (`fetch-mpv` → `mpv/`), otherwise a system installation.
const SYSTEM_LIBMPV: &[&str] = &[
    "/opt/homebrew/lib/libmpv.2.dylib",
    "/usr/local/lib/libmpv.2.dylib",
    "/opt/local/lib/libmpv.2.dylib",
];

const EVENT_SHUTDOWN: c_int = 1;
const EVENT_LOG_MESSAGE: c_int = 2;
const RENDER_PARAM_INVALID: c_int = 0;
const RENDER_PARAM_API_TYPE: c_int = 1;
const RENDER_PARAM_OPENGL_INIT_PARAMS: c_int = 2;
const RENDER_PARAM_OPENGL_FBO: c_int = 3;
const RENDER_PARAM_FLIP_Y: c_int = 4;
const RENDER_UPDATE_FRAME: u64 = 1;

type Handle = *mut c_void;
type RenderContext = *mut c_void;
type GetProcAddress = unsafe extern "C" fn(*mut c_void, *const c_char) -> *mut c_void;

#[repr(C)]
struct Event {
    event_id: c_int,
    error: c_int,
    reply_userdata: u64,
    data: *mut c_void,
}

#[repr(C)]
struct LogMessage {
    prefix: *const c_char,
    level: *const c_char,
    text: *const c_char,
    log_level: c_int,
}

#[repr(C)]
struct RenderParam {
    kind: c_int,
    data: *mut c_void,
}

#[repr(C)]
struct OpenGlInitParams {
    get_proc_address: GetProcAddress,
    get_proc_address_ctx: *mut c_void,
}

#[repr(C)]
struct OpenGlFbo {
    fbo: c_int,
    w: c_int,
    h: c_int,
    internal_format: c_int,
}

unsafe extern "C" {
    fn dlsym(handle: *mut c_void, symbol: *const c_char) -> *mut c_void;
}

#[link(name = "OpenGL", kind = "framework")]
unsafe extern "C" {
    fn CGLLockContext(ctx: *mut c_void) -> c_int;
    fn CGLUnlockContext(ctx: *mut c_void) -> c_int;
}

/// `RTLD_DEFAULT` on macOS: search all loaded libraries (OpenGL loads libmpv).
const RTLD_DEFAULT: *mut c_void = -2isize as *mut c_void;

unsafe extern "C" fn get_proc_address(_ctx: *mut c_void, name: *const c_char) -> *mut c_void {
    // SAFETY: `name` is a NUL-terminated string from libmpv.
    unsafe { dlsym(RTLD_DEFAULT, name) }
}

/// libmpv functions (loaded at runtime so the app can run even without the library).
struct Api {
    _lib: libloading::Library,
    create: unsafe extern "C" fn() -> Handle,
    set_option_string: unsafe extern "C" fn(Handle, *const c_char, *const c_char) -> c_int,
    initialize: unsafe extern "C" fn(Handle) -> c_int,
    command: unsafe extern "C" fn(Handle, *mut *const c_char) -> c_int,
    wait_event: unsafe extern "C" fn(Handle, f64) -> *mut Event,
    request_log_messages: unsafe extern "C" fn(Handle, *const c_char) -> c_int,
    terminate_destroy: unsafe extern "C" fn(Handle),
    error_string: unsafe extern "C" fn(c_int) -> *const c_char,
    render_create: unsafe extern "C" fn(*mut RenderContext, Handle, *mut RenderParam) -> c_int,
    render_set_update_callback: unsafe extern "C" fn(RenderContext, Option<unsafe extern "C" fn(*mut c_void)>, *mut c_void),
    render_update: unsafe extern "C" fn(RenderContext) -> u64,
    render_render: unsafe extern "C" fn(RenderContext, *mut RenderParam) -> c_int,
    render_report_swap: unsafe extern "C" fn(RenderContext),
    render_free: unsafe extern "C" fn(RenderContext),
}

impl Api {
    fn load(path: &std::path::Path) -> Result<Self, String> {
        // SAFETY: libmpv is an ordinary library without initialization side effects; the functions are
        // taken from the client.h / render.h header (API 2.x) and the library lives with `Api` forever.
        unsafe {
            let lib = libloading::Library::new(path).map_err(|e| format!("{}: {e}", path.display()))?;
            macro_rules! sym {
                ($name:literal) => {
                    *lib.get(concat!($name, "\0").as_bytes()).map_err(|e| format!("{}: {e}", $name))?
                };
            }
            Ok(Self {
                create: sym!("mpv_create"),
                set_option_string: sym!("mpv_set_option_string"),
                initialize: sym!("mpv_initialize"),
                command: sym!("mpv_command"),
                wait_event: sym!("mpv_wait_event"),
                request_log_messages: sym!("mpv_request_log_messages"),
                terminate_destroy: sym!("mpv_terminate_destroy"),
                error_string: sym!("mpv_error_string"),
                render_create: sym!("mpv_render_context_create"),
                render_set_update_callback: sym!("mpv_render_context_set_update_callback"),
                render_update: sym!("mpv_render_context_update"),
                render_render: sym!("mpv_render_context_render"),
                render_report_swap: sym!("mpv_render_context_report_swap"),
                render_free: sym!("mpv_render_context_free"),
                _lib: lib,
            })
        }
    }

    fn error(&self, code: c_int) -> String {
        // SAFETY: mpv_error_string returns a static string for any code.
        unsafe { CStr::from_ptr((self.error_string)(code)) }.to_string_lossy().into_owned()
    }

    /// `mpv_command` with text arguments.
    fn command(&self, handle: Handle, args: &[&str]) -> Result<(), String> {
        let owned: Vec<CString> = args.iter().map(|a| CString::new(*a).map_err(|e| e.to_string())).collect::<Result<_, _>>()?;
        let mut ptrs: Vec<*const c_char> = owned.iter().map(|a| a.as_ptr()).collect();
        ptrs.push(std::ptr::null());
        // SAFETY: NULL-terminated array of pointers, the strings live until the end of the call.
        let code = unsafe { (self.command)(handle, ptrs.as_mut_ptr()) };
        if code < 0 { Err(self.error(code)) } else { Ok(()) }
    }
}

static API: OnceLock<Result<Api, String>> = OnceLock::new();

fn candidates(app: &AppHandle) -> Vec<PathBuf> {
    let mut paths = Vec::new();
    if let Some(path) = std::env::var_os("KINOVNA_LIBMPV") {
        paths.push(PathBuf::from(path));
    }
    if let Ok(dir) = app.path().resource_dir() {
        paths.push(dir.join("mpv").join("libmpv.2.dylib"));
    }
    paths.extend(SYSTEM_LIBMPV.iter().map(PathBuf::from));
    paths
}

fn api(app: &AppHandle) -> Result<&'static Api, String> {
    API.get_or_init(|| {
        let mut errors = Vec::new();
        for path in candidates(app).into_iter().filter(|p| p.is_file()) {
            match Api::load(&path) {
                Ok(api) => return Ok(api),
                Err(e) => errors.push(e),
            }
        }
        Err(if errors.is_empty() { "libmpv not found".into() } else { errors.join("; ") })
    })
    .as_ref()
    .map_err(Clone::clone)
}

/// `Kinovna --check-libmpv`: loads the libmpv bundled in the .app and starts a player without output.
/// The release build runs it on the signed bundle: whether macOS accepts the library depends on how
/// both the app and the library are signed, which only shows up in the real process.
pub fn check_bundled() -> Result<(), String> {
    let exe = std::env::current_exe().map_err(|e| e.to_string())?;
    let contents = exe.parent().and_then(|dir| dir.parent()).ok_or("not running from an .app bundle")?;
    let api = Api::load(&contents.join("Resources/mpv/libmpv.2.dylib"))?;
    // SAFETY: the handle comes from mpv_create, is used only here and is destroyed exactly once.
    unsafe {
        let handle = (api.create)();
        if handle.is_null() {
            return Err("mpv_create failed".into());
        }
        for (name, value) in [(c"vo", c"null"), (c"ao", c"null"), (c"config", c"no")] {
            (api.set_option_string)(handle, name.as_ptr(), value.as_ptr());
        }
        let code = (api.initialize)(handle);
        (api.terminate_destroy)(handle);
        if code < 0 { Err(api.error(code)) } else { Ok(()) }
    }
}

/// Pointer that may cross threads (AppKit and libmpv objects; who works with them and when is guarded by
/// the comments at the usage sites).
#[derive(Clone, Copy)]
struct Ptr(*mut c_void);
// SAFETY: see above – the pointer is only passed along, access is controlled by the owner.
unsafe impl Send for Ptr {}
// SAFETY: see above.
unsafe impl Sync for Ptr {}

impl Ptr {
    /// Pointer via a method: the closure then captures the whole `Ptr`, not just the bare (non-`Send`) field.
    fn get(self) -> *mut c_void {
        self.0
    }
}

/// View under the WebView with an OpenGL context. Created and destroyed by the main thread.
#[derive(Clone, Copy)]
struct VideoView {
    view: Ptr,
    context: Ptr,
    cgl: Ptr,
}

impl VideoView {
    /// Inserts the view under the WebView and makes the WebView transparent. Main thread only.
    unsafe fn attach(webview: *mut c_void) -> Result<Self, String> {
        let webview = webview.cast::<AnyObject>();
        // SAFETY (whole block): called on the main thread with a valid WKWebView from `with_webview`;
        // the messages correspond to the AppKit API (NSView, NSOpenGLPixelFormat, NSOpenGLContext).
        unsafe {
            let superview: *mut AnyObject = msg_send![webview, superview];
            if superview.is_null() {
                return Err("webview has no superview".into());
            }
            let frame: NSRect = msg_send![webview, frame];
            let view: *mut AnyObject = msg_send![class!(NSView), alloc];
            let view: *mut AnyObject = msg_send![view, initWithFrame: frame];
            // NSViewWidthSizable | NSViewHeightSizable: grows with the window
            let _: () = msg_send![view, setAutoresizingMask: 18usize];
            let _: () = msg_send![view, setWantsBestResolutionOpenGLSurface: true];
            // NSWindowBelow: below the WebView
            let _: () = msg_send![superview, addSubview: view, positioned: -1isize, relativeTo: webview];

            // OpenGL 3.2 core, double buffer, hardware, also with the secondary (low-power) GPU
            let attributes: [u32; 6] = [99, 0x3200, 5, 73, 96, 0];
            let format: *mut AnyObject = msg_send![class!(NSOpenGLPixelFormat), alloc];
            let format: *mut AnyObject = msg_send![format, initWithAttributes: attributes.as_ptr()];
            if format.is_null() {
                let _: () = msg_send![view, removeFromSuperview];
                let _: () = msg_send![view, release];
                return Err("no OpenGL pixel format".into());
            }
            let context: *mut AnyObject = msg_send![class!(NSOpenGLContext), alloc];
            let context: *mut AnyObject =
                msg_send![context, initWithFormat: format, shareContext: std::ptr::null_mut::<AnyObject>()];
            let _: () = msg_send![format, release];
            if context.is_null() {
                let _: () = msg_send![view, removeFromSuperview];
                let _: () = msg_send![view, release];
                return Err("no OpenGL context".into());
            }
            let _: () = msg_send![context, setView: view];
            // render at the display refresh rate (NSOpenGLContextParameterSwapInterval)
            let swap: i32 = 1;
            let _: () = msg_send![context, setValues: &swap as *const i32, forParameter: 222isize];
            let cgl: *mut c_void = msg_send![context, CGLContextObj];
            // the WebView stays transparent permanently: outside playback the page itself draws an opaque
            // background (and under it is a window of the same color); restoring `drawsBackground` of WKWebView
            // on macOS 12 did not take effect on the next disable and the next video stayed covered
            set_transparent(webview);
            Ok(Self { view: Ptr(view.cast()), context: Ptr(context.cast()), cgl: Ptr(cgl) })
        }
    }

    /// View size in pixels (Retina = twice the points). Main thread only.
    unsafe fn backing_size(self) -> (c_int, c_int) {
        // SAFETY: the view lives until `detach` destroys it (also on the main thread).
        unsafe {
            let view = self.view.0.cast::<AnyObject>();
            let bounds: NSRect = msg_send![view, bounds];
            let backing: NSRect = msg_send![view, convertRectToBacking: bounds];
            (backing.size.width.round() as c_int, backing.size.height.round() as c_int)
        }
    }

    /// After a window resize: the context takes over the new view size. Main thread only.
    unsafe fn update(self) {
        // SAFETY: the CGL lock prevents racing with the render thread.
        unsafe {
            CGLLockContext(self.cgl.0);
            let _: () = msg_send![self.context.0.cast::<AnyObject>(), update];
            CGLUnlockContext(self.cgl.0);
        }
    }

    /// Removes the view. Main thread only, after the render thread has finished.
    unsafe fn detach(self) {
        // SAFETY: the render thread is no longer running, we own the objects (alloc/init above).
        unsafe {
            let context = self.context.0.cast::<AnyObject>();
            let view = self.view.0.cast::<AnyObject>();
            let _: () = msg_send![context, clearDrawable];
            let _: () = msg_send![context, release];
            let _: () = msg_send![view, removeFromSuperview];
            let _: () = msg_send![view, release];
        }
    }
}

/// Turns off the WebView background: the view with the video shows under the transparent page.
unsafe fn set_transparent(webview: *mut AnyObject) {
    // SAFETY: KVC `drawsBackground` is supported by WKWebView since macOS 10.12.
    unsafe {
        let value: *mut AnyObject = msg_send![class!(NSNumber), numberWithBool: false];
        let key = NSString::from_str("drawsBackground");
        let _: () = msg_send![webview, setValue: value, forKey: &*key];
    }
}

/// State shared with the render thread.
#[derive(Default)]
struct RenderState {
    /// libmpv has a new frame, or a redraw is needed (resize).
    wake: bool,
    force: bool,
    quit: bool,
    size: (c_int, c_int),
}

#[derive(Default)]
struct Render {
    state: Mutex<RenderState>,
    signal: Condvar,
}

impl Render {
    fn notify(&self, change: impl FnOnce(&mut RenderState)) {
        let mut state = self.state.lock().unwrap_or_else(PoisonError::into_inner);
        change(&mut state);
        self.signal.notify_one();
    }
}

unsafe extern "C" fn on_update(ctx: *mut c_void) {
    // SAFETY: `ctx` is the render thread's `Arc<Render>`, valid until `render_free`.
    let render = unsafe { &*ctx.cast::<Render>() };
    render.notify(|s| s.wake = true);
}

/// The currently playing video (at most one): a window resize redraws it.
static CURRENT: Mutex<Option<(VideoView, Arc<Render>)>> = Mutex::new(None);

/// End of the player: forgets it only if it is still the current one (a new one may have replaced it).
fn forget_current(render: &Arc<Render>) {
    let mut current = CURRENT.lock().unwrap_or_else(PoisonError::into_inner);
    if current.as_ref().is_some_and(|(_, r)| Arc::ptr_eq(r, render)) {
        *current = None;
    }
}

/// The window changed size (or scale): from the main thread (`on_window_event`).
pub fn resized() {
    let current = CURRENT.lock().unwrap_or_else(PoisonError::into_inner).clone();
    if let Some((view, render)) = current {
        // SAFETY: window events arrive on the main thread, the view lives while it is in `CURRENT`.
        let size = unsafe {
            view.update();
            view.backing_size()
        };
        render.notify(|s| {
            s.size = size;
            s.force = true;
        });
    }
}

/// Render thread: creates the libmpv render context and draws frames into the view.
fn render_loop(api: &'static Api, handle: Ptr, view: VideoView, render: Arc<Render>, ready: std::sync::mpsc::Sender<Result<(), String>>) {
    let cgl = view.cgl.0;
    let context = view.context.0.cast::<AnyObject>();
    // SAFETY (whole thread): the OpenGL context is used only by this thread (under the CGL lock, against
    // `update` from the main thread); the libmpv render context is created and destroyed here.
    let rc = unsafe {
        CGLLockContext(cgl);
        let _: () = msg_send![context, makeCurrentContext];
        let mut init = OpenGlInitParams { get_proc_address, get_proc_address_ctx: std::ptr::null_mut() };
        let api_type = c"opengl";
        let mut params = [
            RenderParam { kind: RENDER_PARAM_API_TYPE, data: api_type.as_ptr() as *mut c_void },
            RenderParam { kind: RENDER_PARAM_OPENGL_INIT_PARAMS, data: (&raw mut init).cast() },
            RenderParam { kind: RENDER_PARAM_INVALID, data: std::ptr::null_mut() },
        ];
        let mut rc: RenderContext = std::ptr::null_mut();
        let code = (api.render_create)(&mut rc, handle.get(), params.as_mut_ptr());
        CGLUnlockContext(cgl);
        if code < 0 {
            let _ = ready.send(Err(format!("mpv render context: {}", api.error(code))));
            return;
        }
        (api.render_set_update_callback)(rc, Some(on_update), Arc::as_ptr(&render) as *mut c_void);
        rc
    };
    let _ = ready.send(Ok(()));

    loop {
        let (size, force) = {
            let mut state = render.state.lock().unwrap_or_else(PoisonError::into_inner);
            while !state.wake && !state.force && !state.quit {
                state = render.signal.wait(state).unwrap_or_else(PoisonError::into_inner);
            }
            if state.quit {
                break;
            }
            let force = state.force;
            state.wake = false;
            state.force = false;
            (state.size, force)
        };
        // SAFETY: see the beginning of the thread.
        unsafe {
            let flags = (api.render_update)(rc);
            if flags & RENDER_UPDATE_FRAME == 0 && !force {
                continue;
            }
            CGLLockContext(cgl);
            let _: () = msg_send![context, makeCurrentContext];
            let mut fbo = OpenGlFbo { fbo: 0, w: size.0, h: size.1, internal_format: 0 };
            let mut flip: c_int = 1;
            let mut params = [
                RenderParam { kind: RENDER_PARAM_OPENGL_FBO, data: (&raw mut fbo).cast() },
                RenderParam { kind: RENDER_PARAM_FLIP_Y, data: (&raw mut flip).cast() },
                RenderParam { kind: RENDER_PARAM_INVALID, data: std::ptr::null_mut() },
            ];
            (api.render_render)(rc, params.as_mut_ptr());
            let _: () = msg_send![context, flushBuffer];
            CGLUnlockContext(cgl);
            (api.render_report_swap)(rc);
        }
    }

    // SAFETY: the render context must be destroyed before `mpv_terminate_destroy` and with the same GL context.
    unsafe {
        CGLLockContext(cgl);
        let _: () = msg_send![context, makeCurrentContext];
        (api.render_free)(rc);
        let _: () = msg_send![class!(NSOpenGLContext), clearCurrentContext];
        CGLUnlockContext(cgl);
    }
}

/// libmpv player in the app process.
pub struct Instance {
    api: &'static Api,
    handle: Ptr,
    /// `false` after `mpv_terminate_destroy` (the handle must not be used afterwards).
    live: Arc<Mutex<bool>>,
    done: watch::Receiver<bool>,
}

impl Instance {
    /// Asks the player to quit (like `quit` in mpv).
    pub fn quit(&self) {
        let live = self.live.lock().unwrap_or_else(PoisonError::into_inner);
        if *live {
            let _ = self.api.command(self.handle.get(), &["quit"]);
        }
    }

    pub fn exited(&self) -> bool {
        *self.done.borrow()
    }

    /// Waits until the player ends and the window is cleaned up.
    pub async fn wait(&mut self) {
        let _ = self.done.wait_for(|done| *done).await;
    }
}

/// Starts libmpv with the `options` (same as `--name=value` for a standalone mpv), puts the video
/// into the main window and loads `url`. Error messages are appended to `tail`.
pub async fn start(app: &AppHandle, options: &[(String, String)], url: &str, tail: Arc<Mutex<VecDeque<String>>>) -> Result<Instance, String> {
    // no fallback to a separate mpv window: the UI shows why the bundled library does not load
    let api = api(app).map_err(|e| format!("libmpv: {e}"))?;
    // SAFETY: mpv_create without arguments; NULL = out of memory.
    // straight into `Ptr`: a bare pointer would make the future non-`Send` across an `await`
    let handle = Ptr(unsafe { (api.create)() });
    if handle.get().is_null() {
        return Err("mpv_create failed".into());
    }
    let destroy = |error: String| {
    // SAFETY: the handle is not used by anyone else yet.
        unsafe { (api.terminate_destroy)(handle.get()) };
        error
    };

    let set = |name: &str, value: &str| -> Result<(), String> {
        let (n, v) = (CString::new(name).map_err(|e| e.to_string())?, CString::new(value).map_err(|e| e.to_string())?);
    // SAFETY: valid handle before mpv_initialize, NUL-terminated strings.
        let code = unsafe { (api.set_option_string)(handle.get(), n.as_ptr(), v.as_ptr()) };
        if code < 0 { Err(format!("mpv option {name}={value}: {}", api.error(code))) } else { Ok(()) }
    };
    for (name, value) in options {
        set(name, value).map_err(destroy)?;
    }
    // SAFETY: valid handle; the log level is a NUL-terminated string.
    unsafe {
        (api.request_log_messages)(handle.get(), c"error".as_ptr());
        let code = (api.initialize)(handle.get());
        if code < 0 {
            return Err(destroy(format!("mpv_initialize: {}", api.error(code))));
        }
    }

    // view under the WebView (main thread)
    let window = app.get_webview_window(MAIN).ok_or_else(|| destroy("main window is missing".into()))?;
    let (view_tx, view_rx) = oneshot::channel();
    window
        .with_webview(move |webview| {
            // SAFETY: `with_webview` runs on the main thread with a valid WKWebView.
            let _ = view_tx.send(unsafe { VideoView::attach(webview.inner()) });
        })
        .map_err(|e| destroy(e.to_string()))?;
    let view = view_rx.await.map_err(|e| destroy(e.to_string()))?.map_err(destroy)?;

    let render = Arc::new(Render::default());
    let (size_tx, size_rx) = oneshot::channel();
    let size_app = app.clone();
    let _ = size_app.run_on_main_thread(move || {
        // SAFETY: main thread, the view has just been created.
        let _ = size_tx.send(unsafe { view.backing_size() });
    });
    render.notify(|s| s.size = (1, 1));
    if let Ok(size) = size_rx.await {
        render.notify(|s| s.size = size);
    }

    let (ready_tx, ready_rx) = std::sync::mpsc::channel();
    let render_thread = {
        let render = render.clone();
        thread::Builder::new()
            .name("libmpv-render".into())
            .spawn(move || render_loop(api, handle, view, render, ready_tx))
            .map_err(|e| e.to_string())?
    };
    let detach_app = app.clone();
    let detach = move || {
        let _ = detach_app.run_on_main_thread(move || {
            // SAFETY: main thread, the render thread has finished.
            unsafe { view.detach() };
        });
    };
    if let Ok(Err(e)) | Err(e) = ready_rx.recv().map_err(|e| e.to_string()) {
        let _ = render_thread.join();
        detach();
        return Err(destroy(e));
    }
    *CURRENT.lock().unwrap_or_else(PoisonError::into_inner) = Some((view, render.clone()));

    if let Err(e) = api.command(handle.get(), &["loadfile", url]) {
        render.notify(|s| s.quit = true);
        let _ = render_thread.join();
        forget_current(&render);
        detach();
        return Err(destroy(format!("loadfile: {e}")));
    }

    let live = Arc::new(Mutex::new(true));
    let (done_tx, done_rx) = watch::channel(false);
    let events_live = live.clone();
    thread::Builder::new()
        .name("libmpv-events".into())
        .spawn(move || {
            loop {
                // SAFETY: events are read only by this thread; the handle lives until terminate_destroy below.
                let event = unsafe { &*(api.wait_event)(handle.get(), -1.0) };
                match event.event_id {
                    EVENT_SHUTDOWN => break,
                    EVENT_LOG_MESSAGE if !event.data.is_null() => {
                        // SAFETY: LOG_MESSAGE event data is mpv_event_log_message.
                        let message = unsafe { &*event.data.cast::<LogMessage>() };
                        let text = |p: *const c_char| {
                            if p.is_null() { String::new() } else { unsafe { CStr::from_ptr(p) }.to_string_lossy().trim_end().to_owned() }
                        };
                        let line = format!("[{}] {}", text(message.prefix), text(message.text));
                        let mut tail = tail.lock().unwrap_or_else(PoisonError::into_inner);
                        if tail.len() == 20 {
                            tail.pop_front();
                        }
                        tail.push_back(line);
                    }
                    _ => {}
                }
            }
            render.notify(|s| s.quit = true);
            let _ = render_thread.join();
            forget_current(&render);
            {
                let mut live = events_live.lock().unwrap_or_else(PoisonError::into_inner);
                *live = false;
                // SAFETY: the render context is released, further calls are prevented by `live`.
                unsafe { (api.terminate_destroy)(handle.get()) };
            }
            detach();
            let _ = done_tx.send(true);
        })
        .map_err(|e| e.to_string())?;

    Ok(Instance { api, handle, live, done: done_rx })
}
