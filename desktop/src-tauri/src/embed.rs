//! mpv video inside the main window (Windows): mpv draws into the app window (`--wid`) and the webview
//! above it is transparent during playback, so the UI controls sit directly on the video.

use std::time::Duration;

use tauri::{AppHandle, Manager, window::Color};
use windows::Win32::{
    Foundation::{HWND, LPARAM},
    UI::WindowsAndMessaging::{
        EnumChildWindows, GetWindowThreadProcessId, HWND_BOTTOM, SWP_NOACTIVATE, SWP_NOMOVE, SWP_NOSIZE,
        SetWindowPos,
    },
};
use windows::core::BOOL;

use crate::server::MAIN;

/// Window background color outside playback (the web's `--color-bg`).
const OPAQUE: Color = Color(7, 7, 11, 255);

/// HWND of the main window for `--wid`.
pub fn parent(app: &AppHandle) -> Result<isize, String> {
    let window = app.get_webview_window(MAIN).ok_or("main window is missing")?;
    let hwnd = window.hwnd().map_err(|e| e.to_string())?;
    Ok(hwnd.0 as isize)
}

/// Transparent webview background so the video underneath is visible (`false` = back to opaque).
pub fn set_video_mode(app: &AppHandle, video: bool) {
    if let Some(window) = app.get_webview_window(MAIN) {
        let _ = window.set_background_color(Some(if video { Color(0, 0, 0, 0) } else { OPAQUE }));
    }
}

struct Search {
    pid: u32,
    found: Option<HWND>,
}

unsafe extern "system" fn find_child(hwnd: HWND, lparam: LPARAM) -> BOOL {
    // SAFETY: `lparam` is a pointer to `Search` valid for the duration of the `EnumChildWindows` call.
    let search = unsafe { &mut *(lparam.0 as *mut Search) };
    let mut pid = 0u32;
    unsafe { GetWindowThreadProcessId(hwnd, Some(&mut pid)) };
    if pid == search.pid {
        search.found = Some(hwnd);
        return BOOL(0);
    }
    BOOL(1)
}

/// Moves the window mpv created inside the main window below the webview. mpv creates it only
/// after startup, so it retries for a while.
pub async fn keep_below_webview(parent: isize, pid: u32) {
    for _ in 0..100 {
        if send_to_back(parent, pid) {
            return;
        }
        tokio::time::sleep(Duration::from_millis(100)).await;
    }
}

/// `true` when the mpv window exists and was moved to the bottom.
fn send_to_back(parent: isize, pid: u32) -> bool {
    let mut search = Search { pid, found: None };
    unsafe {
        let _ = EnumChildWindows(
            Some(HWND(parent as *mut _)),
            Some(find_child),
            LPARAM(&mut search as *mut Search as isize),
        );
    }
    let Some(hwnd) = search.found else { return false };
    unsafe {
        let _ = SetWindowPos(hwnd, Some(HWND_BOTTOM), 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
    }
    true
}
