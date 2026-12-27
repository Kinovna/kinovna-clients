//! Kinovna desktop client (specification ch. 8): Tauri v2 with the shared web UI and mpv as the
//! player (Windows: embedded mpv.exe, macOS: in-process libmpv, Linux: standalone mpv).
//! Updates from Kinovna releases: `update.rs`.

#[cfg(windows)]
mod embed;
#[cfg(target_os = "macos")]
mod libmpv;
mod mpv;
mod server;
mod update;

use serde_json::json;
use tauri::{Manager, RunEvent, WebviewUrl, WebviewWindowBuilder, webview::NewWindowResponse};

/// F12, Ctrl+Shift+I (⌘⌥I on Mac) opens the developer tools: network, console, page errors.
const DEBUG_SHORTCUT: &str = r#"
window.addEventListener('keydown', (e) => {
    const inspector = (e.ctrlKey || e.metaKey) && (e.shiftKey || e.altKey) && e.code === 'KeyI';
    if (e.key === 'F12' || inspector) {
        e.preventDefault();
        window.__TAURI_INTERNALS__?.invoke('debug_open');
    }
}, true);
"#;

/// The server page has loaded (runs only in server documents, not on the error page
/// of the WebView the window ends up on when the server cannot be opened in it – see `server::server_ready`).
const READY_SIGNAL: &str = r#"
if (location.origin !== window.__KINOVNA_SHELL__?.origin) {
    window.__TAURI_INTERNALS__?.invoke('server_ready');
}
"#;

/// Links outside the app and the server (TMDB, IMDb, ČSFD, Histra…) go to the default browser: the click is
/// captured in the page and passed to the `open_external` command (a new WebView window is disabled).
/// Downloads (`a[download]`, the signed original of a version, #59) go there too: the WebView does not save
/// files on every platform, the browser does (the signed link needs no sign-in).
const EXTERNAL_LINKS: &str = r#"
document.addEventListener('click', (e) => {
    if (e.defaultPrevented || e.button !== 0) return;
    const link = e.target instanceof Element ? e.target.closest('a[href]') : null;
    if (!link) return;
    const url = new URL(link.href, location.href);
    const external = /^(https?|mailto):$/.test(url.protocol) && (url.origin !== location.origin || link.hasAttribute('download'));
    if (!external) return;
    e.preventDefault();
    window.__TAURI_INTERNALS__?.invoke('open_external', { url: url.href });
}, true);
"#;

/// Opens a link in the default browser (http, https and mailto only).
#[tauri::command]
fn open_external(url: String) {
    let allowed = url::Url::parse(&url)
        .is_ok_and(|u| matches!(u.scheme(), "http" | "https" | "mailto"));
    if allowed && let Err(err) = tauri_plugin_opener::open_url(&url, None::<&str>) {
        eprintln!("open_external {url}: {err}");
    }
}

/// Developer tools of the window (the Network tab shows requests to the server, their timing and response).
#[tauri::command]
fn debug_open(window: tauri::WebviewWindow) {
    window.open_devtools();
}

pub fn run() {
    #[cfg(target_os = "macos")]
    if std::env::args().any(|arg| arg == "--check-libmpv") {
        match libmpv::check_bundled() {
            Ok(()) => println!("libmpv OK"),
            Err(e) => {
                eprintln!("libmpv: {e}");
                std::process::exit(1);
            }
        }
        return;
    }
    let app = tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_updater::Builder::new().build())
        .manage(server::ServerState::default())
        .manage(mpv::Player::default())
        .setup(|app| {
            let handle = app.handle().clone();
            server::init(&handle);
            // the UI recognizes the desktop by `__KINOVNA_SHELL__` (origin of the bundled UI, app version,
            // video inside the window – otherwise a separate mpv window with its own OSD)
            let shell = json!({
                "origin": server::shell_origin(&handle),
                "version": handle.package_info().version.to_string(),
                "embed": mpv::embed_supported(),
                // updating directly from the app (update_install), otherwise just a download link
                "updater": update::supported(),
                // Microsoft Store install: no update banner (the Store updates the app)
                "store": update::store_managed(),
            });
            let navigation = handle.clone();
            let popup = handle.clone();
            WebviewWindowBuilder::new(app, server::MAIN, WebviewUrl::App(server::CONNECT_PATH.into()))
                .title("Kinovna")
                .inner_size(1440.0, 900.0)
                .min_inner_size(960.0, 600.0)
                .background_color(tauri::window::Color(7, 7, 11, 255))
                // WebView2 without HTTP/3 and without DNS HTTPS records: with split DNS pointing at a
                // local proxy, the router still passes Cloudflare's HTTPS record on. Its h3 offer ended in
                // ERR_QUIC_PROTOCOL_ERROR and its ECH key made the browser send the outer name
                // cloudflare-ech.com, which the proxy rejected (ERR_SSL_UNRECOGNIZED_NAME_ALERT).
                // (this replaces wry's default arguments, which is why they are repeated here)
                .additional_browser_args(
                    "--disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection,UseDnsHttpsSvcb,UseDnsHttpsSvcbAlpn,EncryptedClientHello --disable-quic",
                )
                .initialization_script(format!("window.__KINOVNA_SHELL__ = {shell};"))
                .initialization_script(DEBUG_SHORTCUT)
                .initialization_script(EXTERNAL_LINKS)
                .initialization_script(READY_SIGNAL)
                .on_navigation(move |url| server::allow_navigation(&navigation, url))
                .on_new_window(move |url, _features| {
                    // links with target=_blank (TMDB, Trakt…) go to the browser
                    server::allow_navigation(&popup, &url);
                    NewWindowResponse::Deny
                })
                .build()?;
            Ok(())
        })
        .on_window_event(|_window, event| {
            // libmpv video is drawn by an OpenGL context, new window sizes must be accommodated
            #[cfg(target_os = "macos")]
            if matches!(event, tauri::WindowEvent::Resized(_) | tauri::WindowEvent::ScaleFactorChanged { .. }) {
                libmpv::resized();
            }
            #[cfg(not(target_os = "macos"))]
            let _ = event;
        })
        .invoke_handler(tauri::generate_handler![
            server::server_get,
            server::server_check,
            server::server_connect,
            server::server_change,
            server::server_ready,
            mpv::player_load,
            mpv::player_command,
            mpv::player_stop,
            debug_open,
            open_external,
            update::update_install,
        ])
        .build(tauri::generate_context!())
        .expect("error while building the Kinovna desktop app");

    app.run(|handle, event| {
        if let RunEvent::Exit = event {
            // mpv must not outlive the app
            tauri::async_runtime::block_on(handle.state::<mpv::Player>().shutdown());
        }
    });
}
