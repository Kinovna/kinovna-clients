//! Server address: storing, verifying and switching the main window between the local
//! "Connect to server" screen (bundled web build) and the UI served by the server.
//!
//! After connecting, the window loads the UI directly from the server (same origin as the API), so relative
//! URLs of images, streams and subtitles work and the server needs no CORS. Server pages are granted
//! a capability only for the player and server commands (see `grant`).

use std::{
    collections::HashSet,
    path::PathBuf,
    sync::{Mutex, PoisonError},
    time::Duration,
};

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Manager, Url, ipc::CapabilityBuilder};

/// Main application window.
pub const MAIN: &str = "main";
/// Local page with the server selection (the web's `/connect` route).
pub const CONNECT_PATH: &str = "connect";

/// Commands that server pages may call (same as in `build.rs`).
const SERVER_PERMISSIONS: &[&str] = &[
    "core:default",
    "core:window:allow-set-fullscreen",
    "allow-server-get",
    "allow-server-change",
    "allow-server-ready",
    "allow-player-load",
    "allow-player-command",
    "allow-player-stop",
    "allow-debug-open",
    "allow-open-external",
    "allow-update-install",
];

#[derive(Default)]
pub struct ServerState {
    /// Stored server address (with a trailing slash so that `join` works).
    url: Mutex<Option<Url>>,
    /// Origins that already received the capability (added only once per run).
    granted: Mutex<HashSet<String>>,
    /// Connection order and the last one whose page reported in (`server_ready`).
    loads: Mutex<(u64, u64)>,
}

impl ServerState {
    pub fn url(&self) -> Option<Url> {
        self.url.lock().unwrap_or_else(PoisonError::into_inner).clone()
    }

    fn set_url(&self, url: Option<Url>) {
        *self.url.lock().unwrap_or_else(PoisonError::into_inner) = url;
    }
}

/// Error for the UI: `code` is a machine code (translated in `desktop.error.*`).
#[derive(Debug, Serialize)]
pub struct ServerError {
    code: &'static str,
    message: String,
}

impl ServerError {
    fn new(code: &'static str, message: impl ToString) -> Self {
        Self { code, message: message.to_string() }
    }
}

#[derive(Debug, Default, Serialize, Deserialize)]
struct Settings {
    server_url: Option<String>,
}

fn settings_path(app: &AppHandle) -> Result<PathBuf, ServerError> {
    app.path()
        .app_config_dir()
        .map(|dir| dir.join("settings.json"))
        .map_err(|e| ServerError::new("internal", e))
}

fn load_settings(app: &AppHandle) -> Settings {
    settings_path(app)
        .ok()
        .and_then(|path| std::fs::read(path).ok())
        .and_then(|bytes| serde_json::from_slice(&bytes).ok())
        .unwrap_or_default()
}

fn save_settings(app: &AppHandle, settings: &Settings) -> Result<(), ServerError> {
    let path = settings_path(app)?;
    if let Some(dir) = path.parent() {
        std::fs::create_dir_all(dir).map_err(|e| ServerError::new("internal", e))?;
    }
    let json = serde_json::to_vec_pretty(settings).map_err(|e| ServerError::new("internal", e))?;
    std::fs::write(path, json).map_err(|e| ServerError::new("internal", e))
}

/// Loads the stored address at app startup.
pub fn init(app: &AppHandle) {
    let url = load_settings(app).server_url.and_then(|s| normalize(&s).ok());
    app.state::<ServerState>().set_url(url);
}

/// Normalizes an address entered by the user (`kino.local:8096` → `http://kino.local:8096/`).
pub fn normalize(input: &str) -> Result<Url, ServerError> {
    let input = input.trim();
    let with_scheme = if input.contains("://") { input.to_owned() } else { format!("http://{input}") };
    let mut url = Url::parse(&with_scheme).map_err(|e| ServerError::new("invalid_url", e))?;
    if !matches!(url.scheme(), "http" | "https") || url.host_str().is_none_or(str::is_empty) {
        return Err(ServerError::new("invalid_url", input));
    }
    url.set_query(None);
    url.set_fragment(None);
    let path = url.path().trim_end_matches('/').to_owned();
    url.set_path(&format!("{path}/"));
    Ok(url)
}

/// Origin without a trailing slash (`http://host:8096`). A custom scheme (`tauri://localhost` on
/// macOS and Linux) has an opaque origin per WHATWG, `ascii_serialization` would return `null`
/// and navigation to the bundled UI would be blocked (black window), so it is assembled by hand.
fn origin(url: &Url) -> String {
    match url.origin() {
        origin @ url::Origin::Tuple(..) => origin.ascii_serialization(),
        url::Origin::Opaque(_) => {
            let host = url.host_str().unwrap_or_default();
            match url.port() {
                Some(port) => format!("{}://{host}:{port}", url.scheme()),
                None => format!("{}://{host}", url.scheme()),
            }
        }
    }
}

/// Origin of the bundled UI (in `tauri dev` the address of the Vite dev server).
pub fn shell_origin(app: &AppHandle) -> String {
    #[cfg(dev)]
    if let Some(dev) = &app.config().build.dev_url {
        return origin(dev);
    }
    let _ = app;
    if cfg!(windows) { "http://tauri.localhost".into() } else { "tauri://localhost".into() }
}

/// Navigation in the main window: the bundled UI and server pages stay in the app, links elsewhere
/// (TMDB, Trakt…) open in the browser.
pub fn allow_navigation(app: &AppHandle, url: &Url) -> bool {
    if matches!(url.scheme(), "about" | "data" | "blob") {
        return true;
    }
    let target = origin(url);
    let state = app.state::<ServerState>();
    let server = state.url();
    if target == shell_origin(app) || server.as_ref().is_some_and(|s| origin(s) == target) {
        return true;
    }
    // the server redirected from http to https (proxy): same server, the address is stored with https
    if let Some(upgraded) = server.as_ref().and_then(|s| https_upgrade(s, url)) {
        state.set_url(Some(upgraded.clone()));
        let _ = save_settings(app, &Settings { server_url: Some(upgraded.to_string()) });
        let _ = grant(app, &upgraded);
        return true;
    }
    if matches!(url.scheme(), "http" | "https" | "mailto") {
        let _ = tauri_plugin_opener::open_url(url.as_str(), None::<&str>);
    }
    false
}

/// Grants server pages access to the app commands.
fn grant(app: &AppHandle, url: &Url) -> Result<(), ServerError> {
    let state = app.state::<ServerState>();
    let mut granted = state.granted.lock().unwrap_or_else(PoisonError::into_inner);
    let origin = origin(url);
    if granted.contains(&origin) {
        return Ok(());
    }
    let mut capability = CapabilityBuilder::new(format!("server-{}", granted.len() + 1))
        .remote(format!("{origin}/*"))
        .window(MAIN);
    for permission in SERVER_PERMISSIONS {
        capability = capability.permission(*permission);
    }
    app.add_capability(capability).map_err(|e| ServerError::new("internal", e))?;
    granted.insert(origin);
    Ok(())
}

/// Stored address `http://host/…` with target `https://host/…` (default ports) → address with https.
fn https_upgrade(server: &Url, target: &Url) -> Option<Url> {
    let same_host = server.host_str() == target.host_str();
    let default_ports = server.port().is_none() && target.port().is_none();
    if server.scheme() != "http" || target.scheme() != "https" || !same_host || !default_ports {
        return None;
    }
    let mut upgraded = server.clone();
    upgraded.set_scheme("https").ok()?;
    Some(upgraded)
}

fn navigate(app: &AppHandle, url: Url) -> Result<(), ServerError> {
    let window = app
        .get_webview_window(MAIN)
        .ok_or_else(|| ServerError::new("internal", "main window is missing"))?;
    window.navigate(url).map_err(|e| ServerError::new("internal", e))
}

#[derive(Debug, Serialize)]
pub struct ServerInfo {
    url: String,
    name: String,
}

/// Stored server address (`null` = first launch).
#[tauri::command]
pub fn server_get(app: AppHandle) -> Option<String> {
    app.state::<ServerState>().url().map(String::from)
}

/// Addresses to try: with a given scheme only that one, otherwise `https` first, then `http`
/// (same as the Android client).
fn candidates(input: &str) -> Result<Vec<Url>, ServerError> {
    let input = input.trim();
    if input.contains("://") {
        return Ok(vec![normalize(input)?]);
    }
    Ok(vec![normalize(&format!("https://{input}"))?, normalize(&format!("http://{input}"))?])
}

/// Verifies that Kinovna runs at the address (public `GET /api/v1/setup`).
async fn check(client: &reqwest::Client, url: Url) -> Result<ServerInfo, ServerError> {
    #[derive(Deserialize)]
    struct Setup {
        server_name: String,
        #[allow(dead_code)]
        needs_setup: bool,
    }
    let endpoint = url.join("api/v1/setup").map_err(|e| ServerError::new("invalid_url", e))?;
    let response = client
        .get(endpoint)
        .send()
        .await
        .map_err(|e| ServerError::new("unreachable", e))?;
    if !response.status().is_success() {
        return Err(ServerError::new("not_kinovna", response.status()));
    }
    // the address after redirects (typically http → https on a proxy), otherwise the window would treat the redirected
    // page as a foreign site and open it in the browser
    let url = response
        .url()
        .as_str()
        .strip_suffix("api/v1/setup")
        .and_then(|base| normalize(base).ok())
        .unwrap_or(url);
    let setup: Setup = response.json().await.map_err(|e| ServerError::new("not_kinovna", e))?;
    Ok(ServerInfo { url: url.into(), name: setup.server_name })
}

/// Finds Kinovna at the given address; returns the address with the scheme that responded.
#[tauri::command]
pub async fn server_check(url: String) -> Result<ServerInfo, ServerError> {
    let client = reqwest::Client::builder()
        .timeout(Duration::from_secs(6))
        .build()
        .map_err(|e| ServerError::new("internal", e))?;
    let mut error = ServerError::new("unreachable", &url);
    for candidate in candidates(&url)? {
        match check(&client, candidate).await {
            Ok(info) => return Ok(info),
            // the server responded, but it is not Kinovna: that is more accurate than unavailability over http
            Err(e) if e.code == "not_kinovna" || error.code != "not_kinovna" => error = e,
            Err(_) => {}
        }
    }
    Err(error)
}

/// Stores the address and loads the server UI into the main window.
#[tauri::command]
pub fn server_connect(app: AppHandle, url: String) -> Result<(), ServerError> {
    let url = normalize(&url)?;
    save_settings(&app, &Settings { server_url: Some(url.to_string()) })?;
    app.state::<ServerState>().set_url(Some(url.clone()));
    grant(&app, &url)?;
    navigate(&app, url)?;
    watch_load(app);
    Ok(())
}

/// How long to wait for the server page to report in the window; otherwise back to server selection.
const LOAD_TIMEOUT: Duration = Duration::from_secs(20);

/// A server verified over HTTP may still fail to open in the window (WebView) – e.g.
/// `ERR_QUIC_PROTOCOL_ERROR`, certificate, proxy. On the WebView error page the app would be stuck
/// with no way back, so after a time without the page reporting it returns to server selection with an error.
fn watch_load(app: AppHandle) {
    let load = {
        let state = app.state::<ServerState>();
        let mut loads = state.loads.lock().unwrap_or_else(PoisonError::into_inner);
        loads.0 += 1;
        loads.0
    };
    tauri::async_runtime::spawn(async move {
        tokio::time::sleep(LOAD_TIMEOUT).await;
        let ready = app.state::<ServerState>().loads.lock().unwrap_or_else(PoisonError::into_inner).1;
        if ready < load {
            let _ = back_to_connect(&app, "&error=load_failed");
        }
    });
}

/// The server page has loaded in the window (called by the initialization script, see `lib.rs`).
#[tauri::command]
pub fn server_ready(app: AppHandle) {
    let state = app.state::<ServerState>();
    let mut loads = state.loads.lock().unwrap_or_else(PoisonError::into_inner);
    loads.1 = loads.0;
}

/// Returns the window to the local server selection (the stored address stays prefilled).
#[tauri::command]
pub fn server_change(app: AppHandle) -> Result<(), ServerError> {
    // manual return cancels waiting for the load (otherwise an error would arrive after a while)
    server_ready(app.clone());
    back_to_connect(&app, "")
}

fn back_to_connect(app: &AppHandle, query: &str) -> Result<(), ServerError> {
    let url = Url::parse(&format!("{}/{CONNECT_PATH}?change=1{query}", shell_origin(app)))
        .map_err(|e| ServerError::new("internal", e))?;
    navigate(app, url)
}

#[cfg(test)]
mod tests {
    use super::{Url, https_upgrade, normalize, origin};

    #[test]
    fn https_upgrade_same_host() {
        let server = Url::parse("http://kino.example/").unwrap();
        let upgraded = https_upgrade(&server, &Url::parse("https://kino.example/login").unwrap());
        assert_eq!(upgraded.unwrap().as_str(), "https://kino.example/");
        assert!(https_upgrade(&server, &Url::parse("https://other.example/").unwrap()).is_none());
        let port = Url::parse("http://kino.example:8096/").unwrap();
        assert!(https_upgrade(&port, &Url::parse("https://kino.example/").unwrap()).is_none());
    }

    #[test]
    fn custom_scheme_origin() {
        // macOS: the bundled UI runs on tauri://localhost (opaque origin)
        assert_eq!(origin(&Url::parse("tauri://localhost/connect").unwrap()), "tauri://localhost");
        assert_eq!(origin(&Url::parse("http://tauri.localhost/connect").unwrap()), "http://tauri.localhost");
        assert_eq!(origin(&Url::parse("http://kino.local:8096/x").unwrap()), "http://kino.local:8096");
    }

    #[test]
    fn normalizes_user_input() {
        assert_eq!(normalize("kino.local:8096").unwrap().as_str(), "http://kino.local:8096/");
        assert_eq!(normalize(" https://kino.example.com/ ").unwrap().as_str(), "https://kino.example.com/");
        assert_eq!(normalize("http://host/kinovna/?x=1#a").unwrap().as_str(), "http://host/kinovna/");
        assert!(normalize("ftp://host").is_err());
        assert!(normalize("").is_err());
    }

    #[test]
    fn https_first_without_scheme() {
        let urls: Vec<String> = super::candidates("kino.local:8096").unwrap().iter().map(|u| u.to_string()).collect();
        assert_eq!(urls, ["https://kino.local:8096/", "http://kino.local:8096/"]);
        assert_eq!(super::candidates("http://kino.local").unwrap().len(), 1);
    }
}
