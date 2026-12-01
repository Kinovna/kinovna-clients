//! Playback through mpv controlled over JSON IPC (specification ch. 8): a separate process, on macOS with the video
//! inside the window by libmpv in the app process (`libmpv.rs`) – the IPC is the same in both cases.
//!
//! mpv runs with `--input-ipc-server` (a named pipe on Windows, a unix socket elsewhere), observes
//! the properties from `OBSERVED` and sends everything to the UI as the Tauri event `mpv`. The player
//! logic (track selection, watch reporting) is in the UI (`MpvAdapter` in `@kinovna/player`), Rust is only a
//! thin layer over the process.
//!
//! The process is not shut down between episodes: `--idle=yes` keeps it running after the end of a file and the next
//! `player_load` only loads a new file (`loadfile replace`). The end is handled by the OSD script
//! `kinovna.lua` (quits mpv, or asks for the next episode).

use std::{
    collections::{HashMap, VecDeque},
    path::PathBuf,
    process::Stdio,
    sync::{
        Arc, Mutex as StdMutex, PoisonError,
        atomic::{AtomicBool, AtomicU64, Ordering},
    },
    time::Duration,
};

use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use tauri::{AppHandle, Emitter, Manager, State};
use tokio::{
    io::{AsyncBufReadExt, AsyncRead, AsyncWrite, AsyncWriteExt, BufReader},
    process::{Child, Command},
    sync::{Mutex, mpsc, oneshot, watch},
    time::{Instant, sleep, sleep_until, timeout},
};

/// Name of the Tauri event carrying everything mpv reports.
const EVENT: &str = "mpv";
/// Properties mpv reports via `observe_property`.
const OBSERVED: &[&str] = &[
    "time-pos",
    "pause",
    "duration",
    "track-list",
    "eof-reached",
    "paused-for-cache",
    "chapter-list",
    "volume",
    "mute",
    "speed",
];
/// `time-pos` changes with every frame, 4 times per second is enough for the UI (the last value always arrives).
const TIME_THROTTLE: Duration = Duration::from_millis(250);
const COMMAND_TIMEOUT: Duration = Duration::from_secs(5);
const CONNECT_TIMEOUT: Duration = Duration::from_secs(15);
/// How long to wait for exit after `quit` before the process is killed.
const QUIT_GRACE: Duration = Duration::from_secs(2);
/// Number of last lines of mpv's error output kept for crash reports.
const STDERR_TAIL: usize = 20;

/// Commands the UI may send. The pages come from the server, so no `run`,
/// `loadfile` of local files or option changes outside playback.
const ALLOWED_COMMANDS: &[&str] = &["set_property", "get_property", "seek", "sub-add", "script-message-to"];
const ALLOWED_PROPERTIES: &[&str] = &[
    "pause",
    "aid",
    "sid",
    "volume",
    "mute",
    "fullscreen",
    "speed",
    "sub-delay",
    // subtitle appearance
    "sub-scale",
    "sub-color",
    "sub-bold",
    "sub-pos",
    "sub-border-style",
    "sub-border-size",
    "sub-shadow-offset",
    "sub-back-color",
];

#[cfg(windows)]
type IpcStream = tokio::net::windows::named_pipe::NamedPipeClient;
#[cfg(unix)]
type IpcStream = tokio::net::UnixStream;

/// Part of the playback plan (the server's `PlanDto`) that mpv needs. URLs are absolute.
#[derive(Debug, Deserialize)]
pub struct LoadPlan {
    url: String,
    #[serde(default)]
    subtitles: Vec<PlanSubtitle>,
}

#[derive(Debug, Deserialize)]
struct PlanSubtitle {
    url: Option<String>,
    available: bool,
}

#[derive(Debug, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LoadOptions {
    /// Title for the window title and the OSD.
    title: Option<String>,
    /// Load ID from the UI; every event carries it so the UI knows which file it belongs to.
    load_id: u64,
    /// Video inside the main window (`embed_supported`), otherwise a separate full-screen mpv window.
    #[serde(default)]
    embed: bool,
}

#[derive(Debug, Clone, Serialize)]
#[serde(tag = "type", rename_all = "snake_case")]
enum PlayerEvent {
    Property { load: u64, name: String, value: Value },
    Event { load: u64, name: String, data: Value },
    Exit { load: u64, code: Option<i32>, expected: bool, message: Option<String> },
}

type Pending = StdMutex<HashMap<u64, oneshot::Sender<Result<Value, String>>>>;

struct Session {
    load: AtomicU64,
    writer: mpsc::UnboundedSender<String>,
    pending: Pending,
    next_request: AtomicU64,
    /// The exit was requested by the UI (`player_stop`), not a crash.
    expected: AtomicBool,
    alive: AtomicBool,
    kill: watch::Sender<bool>,
}

impl Session {
    async fn command(&self, args: Value) -> Result<Value, String> {
        let id = self.next_request.fetch_add(1, Ordering::Relaxed);
        let (tx, rx) = oneshot::channel();
        self.pending.lock().unwrap_or_else(PoisonError::into_inner).insert(id, tx);
        let line = json!({ "command": args, "request_id": id }).to_string();
        if self.writer.send(line).is_err() {
            self.pending.lock().unwrap_or_else(PoisonError::into_inner).remove(&id);
            return Err("mpv is not running".into());
        }
        match timeout(COMMAND_TIMEOUT, rx).await {
            Ok(Ok(result)) => result,
            Ok(Err(_)) => Err("mpv is not running".into()),
            Err(_) => {
                self.pending.lock().unwrap_or_else(PoisonError::into_inner).remove(&id);
                Err("mpv did not respond".into())
            }
        }
    }

    fn fail_pending(&self) {
        for (_, tx) in self.pending.lock().unwrap_or_else(PoisonError::into_inner).drain() {
            let _ = tx.send(Err("mpv is not running".into()));
        }
    }
}

/// Can the app show video inside the main window? Windows: mpv.exe draws into the window (`--wid`), macOS:
/// in-process libmpv (bundled or installed), Linux not yet.
pub fn embed_supported(#[allow(unused_variables)] app: &AppHandle) -> bool {
    #[cfg(windows)]
    return true;
    #[cfg(target_os = "macos")]
    return crate::libmpv::available(app);
    #[cfg(not(any(windows, target_os = "macos")))]
    return false;
}

/// Running player: a separate mpv process, or in-process libmpv in the app (macOS).
enum Process {
    Child(Child),
    #[cfg(target_os = "macos")]
    Library(crate::libmpv::Instance),
}

impl Process {
    /// Has it already exited (and how)? `None` = running.
    fn exited(&mut self) -> Option<String> {
        match self {
            Process::Child(child) => child.try_wait().ok().flatten().map(|status| status.to_string()),
            #[cfg(target_os = "macos")]
            Process::Library(instance) => instance.exited().then(|| "libmpv stopped".to_owned()),
        }
    }

    /// Waits for the end (`kill` = terminate immediately); returns the process exit code.
    async fn wait(self, kill: &mut watch::Receiver<bool>) -> Option<i32> {
        match self {
            Process::Child(mut child) => {
                let status = tokio::select! {
                    status = child.wait() => status,
                    _ = kill.changed() => {
                        let _ = child.start_kill();
                        child.wait().await
                    }
                };
                status.ok().and_then(|s| s.code())
            }
            #[cfg(target_os = "macos")]
            Process::Library(mut instance) => {
                tokio::select! {
                    () = instance.wait() => {}
                    _ = kill.changed() => {
                        instance.quit();
                        instance.wait().await;
                    }
                }
                Some(0)
            }
        }
    }
}

/// Player state (at most one mpv process).
#[derive(Default)]
pub struct Player {
    session: Mutex<Option<Arc<Session>>>,
    counter: AtomicU64,
}

impl Player {
    async fn current(&self) -> Option<Arc<Session>> {
        self.session.lock().await.clone().filter(|s| s.alive.load(Ordering::SeqCst))
    }

    /// Terminates mpv and waits for the process to end (when the app closes).
    pub async fn shutdown(&self) {
        let Some(session) = self.current().await else { return };
        session.expected.store(true, Ordering::SeqCst);
        let _ = session.kill.send(true);
        let deadline = Instant::now() + QUIT_GRACE;
        while session.alive.load(Ordering::SeqCst) && Instant::now() < deadline {
            sleep(Duration::from_millis(20)).await;
        }
    }
}

/// `http(s)` URLs only – otherwise mpv would also open local files or other protocols.
fn checked_url(url: &str) -> Result<String, String> {
    let parsed = url::Url::parse(url).map_err(|e| format!("invalid url: {e}"))?;
    if !matches!(parsed.scheme(), "http" | "https") {
        return Err(format!("unsupported url scheme: {}", parsed.scheme()));
    }
    Ok(parsed.into())
}

/// Checks a command from the UI against `ALLOWED_COMMANDS` and `ALLOWED_PROPERTIES`.
fn check_command(args: &[Value]) -> Result<(), String> {
    let name = args.first().and_then(Value::as_str).unwrap_or_default();
    if !ALLOWED_COMMANDS.contains(&name) {
        return Err(format!("command not allowed: {name}"));
    }
    let arg = |i: usize| args.get(i).and_then(Value::as_str).unwrap_or_default();
    match name {
        "set_property" if !ALLOWED_PROPERTIES.contains(&arg(1)) => Err(format!("property not allowed: {}", arg(1))),
        "sub-add" => checked_url(arg(1)).map(drop),
        "script-message-to" if arg(1) != "kinovna" => Err("script-message-to: only the kinovna script".into()),
        _ => Ok(()),
    }
}

/// Directory of bundled resources without the `\\?\` prefix (Windows): with such a path mpv does not load
/// scripts from `--config-dir`.
fn resource_dir(app: &AppHandle) -> Option<PathBuf> {
    app.path().resource_dir().ok().map(|dir| strip_verbatim(&dir))
}

fn strip_verbatim(dir: &std::path::Path) -> PathBuf {
    let text = dir.to_string_lossy();
    match text.strip_prefix(r"\\?\") {
        Some(rest) if !rest.starts_with(r"UNC\") => PathBuf::from(rest),
        _ => dir.to_path_buf(),
    }
}

/// Where mpv is usually installed. An app launched from Finder or the menu does not have the shell's `PATH`
/// (Homebrew), so the known locations are tried explicitly.
const SYSTEM_MPV: &[&str] = &[
    "/opt/homebrew/bin/mpv",
    "/usr/local/bin/mpv",
    "/Applications/mpv.app/Contents/MacOS/mpv",
    "/usr/bin/mpv",
    "/snap/bin/mpv",
];

/// Error when mpv is missing; the UI translates it (`desktop.mpvMissing`).
pub const MPV_MISSING: &str = "mpv_missing";

/// mpv: `KINOVNA_MPV`, bundled `mpv/` next to the app, known install locations, otherwise from `PATH`.
fn mpv_binary(app: &AppHandle) -> PathBuf {
    if let Some(path) = std::env::var_os("KINOVNA_MPV") {
        return path.into();
    }
    let exe = if cfg!(windows) { "mpv.exe" } else { "mpv" };
    resource_dir(app)
        .map(|dir| dir.join("mpv").join(exe))
        .filter(|path| path.is_file())
        .or_else(|| {
            (!cfg!(windows))
                .then(|| SYSTEM_MPV.iter().map(PathBuf::from).find(|path| path.is_file()))
                .flatten()
        })
        .unwrap_or_else(|| exe.into())
}

/// Bundled mpv configuration (OSD scripts, look). The user's mpv configuration is not used,
/// so that the player looks and behaves the same everywhere.
fn config_dir(app: &AppHandle) -> Option<PathBuf> {
    resource_dir(app).map(|dir| dir.join("mpv-config")).filter(|dir| dir.is_dir())
}

fn ipc_path(n: u64) -> String {
    let pid = std::process::id();
    #[cfg(windows)]
    return format!(r"\\.\pipe\kinovna-mpv-{pid}-{n}");
    #[cfg(unix)]
    return std::env::temp_dir().join(format!("kinovna-mpv-{pid}-{n}.sock")).to_string_lossy().into_owned();
}

#[cfg(windows)]
async fn open_ipc(path: &str) -> std::io::Result<IpcStream> {
    tokio::net::windows::named_pipe::ClientOptions::new().open(path)
}

#[cfg(unix)]
async fn open_ipc(path: &str) -> std::io::Result<IpcStream> {
    tokio::net::UnixStream::connect(path).await
}

/// Waits until mpv creates the IPC server.
async fn connect(path: &str, process: &mut Process, tail: &StdMutex<VecDeque<String>>) -> Result<IpcStream, String> {
    let deadline = Instant::now() + CONNECT_TIMEOUT;
    loop {
        match open_ipc(path).await {
            Ok(stream) => return Ok(stream),
            Err(e) => {
                if let Some(status) = process.exited() {
                    let detail = last_lines(tail).unwrap_or(status);
                    return Err(format!("mpv exited: {detail}"));
                }
                if Instant::now() >= deadline {
                    return Err(format!("mpv IPC is not available: {e}"));
                }
                sleep(Duration::from_millis(100)).await;
            }
        }
    }
}

fn last_lines(tail: &StdMutex<VecDeque<String>>) -> Option<String> {
    let tail = tail.lock().unwrap_or_else(PoisonError::into_inner);
    let lines: Vec<&str> = tail.iter().rev().take(3).map(String::as_str).collect();
    (!lines.is_empty()).then(|| lines.into_iter().rev().collect::<Vec<_>>().join("\n"))
}

fn emit(app: &AppHandle, event: PlayerEvent) {
    let _ = app.emit(EVENT, event);
}

/// Where and how the video is shown.
enum Display {
    /// A separate full-screen mpv window with its own OSD.
    Window,
    /// mpv.exe draws into the main window (Windows, HWND).
    #[cfg_attr(not(windows), allow(dead_code))]
    Wid(isize),
    /// In-process libmpv in the app (macOS), the video is drawn by `libmpv.rs`.
    #[cfg_attr(not(target_os = "macos"), allow(dead_code))]
    Library,
}

/// Player options: a separate mpv gets them as `--name=value`, libmpv via
/// `mpv_set_option_string`.
fn player_options(
    app: &AppHandle,
    ipc: &str,
    display: &Display,
    start_s: f64,
    subtitles: &[String],
    options: &LoadOptions,
) -> Vec<(String, String)> {
    let mut list: Vec<(String, String)> = vec![("input-ipc-server".into(), ipc.into())];
    let mut add = |name: &str, value: &str| list.push((name.into(), value.into()));
    match display {
        Display::Window => {
            add("fullscreen", "yes");
            add("force-window", "yes");
        }
        // the controls and the "next episode" prompt are drawn by the app UI over the video, OSD scripts are not needed
        Display::Wid(parent) => {
            add("wid", &parent.to_string());
            add("force-window", "yes");
            add("load-scripts", "no");
            add("input-default-bindings", "no");
        }
        Display::Library => {
            add("vo", "libmpv");
            add("load-scripts", "no");
            add("input-default-bindings", "no");
        }
    }
    for (name, value) in [
        ("keep-open", "no"),
        ("idle", "yes"),
        ("ytdl", "no"),
        ("save-position-on-quit", "no"),
        ("resume-playback", "no"),
        ("hwdec", "auto-safe"),
        ("msg-level", "all=error"),
        // buffer: the default 150 MiB is enough for a 4K remux (60–80 Mbit/s) for only ~15 s;
        // the computer has enough memory, 2 minutes ahead (at most 512 MiB) and a bit back for a short seek
        ("cache", "yes"),
        ("cache-secs", "120"),
        ("demuxer-readahead-secs", "120"),
        ("demuxer-max-bytes", "512MiB"),
        ("demuxer-max-back-bytes", "128MiB"),
    ] {
        add(name, value);
    }
    if let Some(dir) = config_dir(app) {
        add("config-dir", &dir.display().to_string());
    }
    // log of the last playback (mpv overwrites it on startup) for finding slow seeks,
    // stuttering and errors: Windows %LOCALAPPDATA%\cz.kinovna.desktop\logs, macOS ~/Library/Logs/…
    if let Ok(dir) = app.path().app_log_dir()
        && std::fs::create_dir_all(&dir).is_ok()
    {
        add("log-file", &dir.join("mpv.log").display().to_string());
    }
    if start_s > 0.0 {
        add("start", &format!("+{start_s:.3}"));
    }
    if let Some(title) = options.title.as_deref().filter(|t| !t.is_empty()) {
        add("force-media-title", title);
    }
    for subtitle in subtitles {
        add("sub-files-append", subtitle);
    }
    list
}

/// Starts a separate mpv process.
fn spawn_process(app: &AppHandle, list: &[(String, String)], url: &str, tail: &Arc<StdMutex<VecDeque<String>>>) -> Result<Child, String> {
    let binary = mpv_binary(app);
    let mut command = Command::new(&binary);
    command
        .args(list.iter().map(|(name, value)| format!("--{name}={value}")))
        .arg("--")
        .arg(url)
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(Stdio::piped())
        .kill_on_drop(true);
    #[cfg(windows)]
    command.creation_flags(0x0800_0000); // CREATE_NO_WINDOW

    let mut child = command
        .spawn()
        .map_err(|e| match e.kind() {
            std::io::ErrorKind::NotFound => MPV_MISSING.to_owned(),
            _ => format!("mpv could not be started ({}): {e}", binary.display()),
        })?;

    if let Some(stderr) = child.stderr.take() {
        let tail = tail.clone();
        tauri::async_runtime::spawn(async move {
            let mut lines = BufReader::new(stderr).lines();
            while let Ok(Some(line)) = lines.next_line().await {
                let mut tail = tail.lock().unwrap_or_else(PoisonError::into_inner);
                if tail.len() == STDERR_TAIL {
                    tail.pop_front();
                }
                tail.push_back(line);
            }
        });
    }
    Ok(child)
}

async fn spawn(
    app: &AppHandle,
    player: &Player,
    url: &str,
    start_s: f64,
    subtitles: &[String],
    options: &LoadOptions,
) -> Result<Arc<Session>, String> {
    let n = player.counter.fetch_add(1, Ordering::Relaxed);
    let ipc = ipc_path(n);
    let display = if !options.embed || !embed_supported(app) {
        Display::Window
    } else {
        #[cfg(windows)]
        let display = Display::Wid(crate::embed::parent(app)?);
        #[cfg(not(windows))]
        let display = Display::Library;
        display
    };
    let list = player_options(app, &ipc, &display, start_s, subtitles, options);
    let tail = Arc::new(StdMutex::new(VecDeque::with_capacity(STDERR_TAIL)));

    let mut process = match display {
        #[cfg(target_os = "macos")]
        Display::Library => Process::Library(crate::libmpv::start(app, &list, url, tail.clone()).await?),
        _ => Process::Child(spawn_process(app, &list, url, &tail)?),
    };

    #[cfg(windows)]
    if let (Display::Wid(parent), Process::Child(child)) = (&display, &process)
        && let Some(pid) = child.id()
    {
        crate::embed::set_video_mode(app, true);
        tauri::async_runtime::spawn(crate::embed::keep_below_webview(*parent, pid));
    }

    let stream = connect(&ipc, &mut process, &tail).await?;
    let (reader, writer) = tokio::io::split(stream);
    let (writer_tx, writer_rx) = mpsc::unbounded_channel();
    let (kill_tx, kill_rx) = watch::channel(false);
    let session = Arc::new(Session {
        load: AtomicU64::new(options.load_id),
        writer: writer_tx,
        pending: StdMutex::new(HashMap::new()),
        next_request: AtomicU64::new(1),
        expected: AtomicBool::new(false),
        alive: AtomicBool::new(true),
        kill: kill_tx,
    });

    tauri::async_runtime::spawn(write_loop(writer, writer_rx));
    for (id, name) in OBSERVED.iter().enumerate() {
        let line = json!({ "command": ["observe_property", id + 1, name] }).to_string();
        let _ = session.writer.send(line);
    }
    tauri::async_runtime::spawn(read_loop(app.clone(), session.clone(), reader));
    tauri::async_runtime::spawn(monitor(app.clone(), session.clone(), process, kill_rx, tail));
    Ok(session)
}

async fn write_loop<W: AsyncWrite + Unpin>(mut writer: W, mut rx: mpsc::UnboundedReceiver<String>) {
    while let Some(mut line) = rx.recv().await {
        line.push('\n');
        if writer.write_all(line.as_bytes()).await.is_err() {
            break;
        }
    }
}

/// Reads mpv messages: matches responses to pending commands, sends the rest to the UI.
async fn read_loop<R: AsyncRead + Unpin>(app: AppHandle, session: Arc<Session>, reader: R) {
    let mut lines = BufReader::new(reader).lines();
    let mut last_time = Instant::now() - TIME_THROTTLE;
    // last position held back by throttling (sent as soon as the throttle expires)
    let mut held_time: Option<Value> = None;
    loop {
        let flush_at = last_time + TIME_THROTTLE;
        let line = tokio::select! {
            line = lines.next_line() => line,
            () = sleep_until(flush_at), if held_time.is_some() => {
                last_time = Instant::now();
                let value = held_time.take().unwrap_or(Value::Null);
                let load = session.load.load(Ordering::SeqCst);
                emit(&app, PlayerEvent::Property { load, name: "time-pos".into(), value });
                continue;
            }
        };
        let Ok(Some(line)) = line else { break };
        let Ok(message) = serde_json::from_str::<Value>(&line) else { continue };

        if let Some(id) = message.get("request_id").and_then(Value::as_u64) {
            let tx = session.pending.lock().unwrap_or_else(PoisonError::into_inner).remove(&id);
            if let Some(tx) = tx {
                let result = match message.get("error").and_then(Value::as_str) {
                    Some("success") => Ok(message.get("data").cloned().unwrap_or(Value::Null)),
                    error => Err(error.unwrap_or("unknown error").to_owned()),
                };
                let _ = tx.send(result);
            }
            continue;
        }

        let Some(event) = message.get("event").and_then(Value::as_str) else { continue };
        let load = session.load.load(Ordering::SeqCst);
        if event == "property-change" {
            let name = message.get("name").and_then(Value::as_str).unwrap_or_default().to_owned();
            let value = message.get("data").cloned().unwrap_or(Value::Null);
            if name == "time-pos" {
                if last_time.elapsed() < TIME_THROTTLE {
                    held_time = Some(value);
                    continue;
                }
                last_time = Instant::now();
                held_time = None;
            }
            emit(&app, PlayerEvent::Property { load, name, value });
        } else {
            emit(&app, PlayerEvent::Event { load, name: event.to_owned(), data: message });
        }
    }
}

/// Watches the process: after it ends (end, window closed, crash) sends `exit` to the UI.
async fn monitor(
    app: AppHandle,
    session: Arc<Session>,
    process: Process,
    mut kill: watch::Receiver<bool>,
    tail: Arc<StdMutex<VecDeque<String>>>,
) {
    let code = process.wait(&mut kill).await;
    // clean up the window before the player reports as ended (a new one then starts with a clean window)
    #[cfg(windows)]
    crate::embed::set_video_mode(&app, false);
    session.alive.store(false, Ordering::SeqCst);
    session.fail_pending();
    let expected = session.expected.load(Ordering::SeqCst);
    let message = (!expected && code != Some(0))
        .then(|| last_lines(&tail).unwrap_or_else(|| format!("mpv exited ({code:?})")));
    let load = session.load.load(Ordering::SeqCst);
    emit(&app, PlayerEvent::Exit { load, code, expected, message });

    let player = app.state::<Player>();
    let mut current = player.session.lock().await;
    if current.as_ref().is_some_and(|s| Arc::ptr_eq(s, &session)) {
        *current = None;
    }
}

/// Starts playing the plan from `start_ms` (for HLS relative to the start of the stream). A running mpv
/// is reused (next episode without closing the window).
#[tauri::command]
pub async fn player_load(
    app: AppHandle,
    player: State<'_, Player>,
    plan: LoadPlan,
    start_ms: i64,
    options: LoadOptions,
) -> Result<(), String> {
    let url = checked_url(&plan.url)?;
    let subtitles = plan
        .subtitles
        .iter()
        .filter(|s| s.available)
        .filter_map(|s| s.url.as_deref())
        .map(checked_url)
        .collect::<Result<Vec<_>, _>>()?;
    let start_s = start_ms.max(0) as f64 / 1000.0;

    let mut current = player.session.lock().await;
    // a player that is just terminating (Back and immediately the next title) is not reused: wait
    // for it to end so that its cleanup does not affect the new one (window background, embedded video)
    if let Some(stopping) = current.clone().filter(|s| s.expected.load(Ordering::SeqCst)) {
        let deadline = Instant::now() + QUIT_GRACE + Duration::from_secs(1);
        while stopping.alive.load(Ordering::SeqCst) && Instant::now() < deadline {
            sleep(Duration::from_millis(20)).await;
        }
        *current = None;
    }
    if let Some(session) = current.clone().filter(|s| s.alive.load(Ordering::SeqCst)) {
        session.load.store(options.load_id, Ordering::SeqCst);
        session.command(json!(["set_property", "start", format!("+{start_s:.3}")])).await?;
        let title = options.title.clone().unwrap_or_default();
        session.command(json!(["set_property", "force-media-title", title])).await?;
        // the pause of the previous title would persist after `loadfile` (Back while paused and immediately the next title)
        session.command(json!(["set_property", "pause", false])).await?;
        session.command(json!(["change-list", "sub-files", "clr", ""])).await?;
        for subtitle in &subtitles {
            session.command(json!(["change-list", "sub-files", "append", subtitle])).await?;
        }
        session.command(json!(["loadfile", url, "replace"])).await?;
        return Ok(());
    }
    *current = Some(spawn(&app, &player, &url, start_s, &subtitles, &options).await?);
    Ok(())
}

/// Command for mpv (`["set_property", "pause", true]`, `["seek", 120, "absolute"]`…).
#[tauri::command]
pub async fn player_command(player: State<'_, Player>, args: Vec<Value>) -> Result<Value, String> {
    check_command(&args)?;
    let session = player.current().await.ok_or("mpv is not running")?;
    session.command(Value::Array(args)).await
}

/// Ends playback (first `quit`, after a while kills the process).
#[tauri::command]
pub async fn player_stop(player: State<'_, Player>) -> Result<(), String> {
    let Some(session) = player.current().await else { return Ok(()) };
    session.expected.store(true, Ordering::SeqCst);
    let _ = session.writer.send(json!({ "command": ["quit"] }).to_string());
    tauri::async_runtime::spawn(async move {
        sleep(QUIT_GRACE).await;
        if session.alive.load(Ordering::SeqCst) {
            let _ = session.kill.send(true);
        }
    });
    Ok(())
}

#[cfg(test)]
mod tests {
    use serde_json::json;

    use super::{check_command, checked_url};

    #[test]
    fn verbatim_prefix_is_removed() {
        use std::path::Path;
        assert_eq!(super::strip_verbatim(Path::new(r"\\?\D:\App")), Path::new(r"D:\App"));
        assert_eq!(super::strip_verbatim(Path::new(r"\\?\UNC\srv\share")), Path::new(r"\\?\UNC\srv\share"));
        assert_eq!(super::strip_verbatim(Path::new("/opt/kinovna")), Path::new("/opt/kinovna"));
    }

    #[test]
    fn only_http_urls() {
        assert!(checked_url("https://kino.local/api/v1/stream/x?sig=1").is_ok());
        assert!(checked_url("file:///etc/passwd").is_err());
        assert!(checked_url("C:\\Windows\\win.ini").is_err());
    }

    #[test]
    fn commands_are_allowlisted() {
        let ok = |v: serde_json::Value| check_command(v.as_array().unwrap());
        assert!(ok(json!(["set_property", "pause", true])).is_ok());
        assert!(ok(json!(["seek", 10, "absolute"])).is_ok());
        assert!(ok(json!(["sub-add", "http://h/s.vtt", "select"])).is_ok());
        assert!(ok(json!(["script-message-to", "kinovna", "setup", "{}"])).is_ok());
        assert!(ok(json!(["run", "calc.exe"])).is_err());
        assert!(ok(json!(["loadfile", "C:/x.mkv"])).is_err());
        assert!(ok(json!(["set_property", "input-ipc-server", "x"])).is_err());
        assert!(ok(json!(["sub-add", "C:/x.srt"])).is_err());
        assert!(ok(json!(["script-message-to", "other", "x"])).is_err());
    }
}
