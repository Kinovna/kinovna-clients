//! App update from the release in `Kinovna/kinovna-releases` (Tauri updater, packages
//! signed with the release key). The UI learns that a new version exists from the server (banner on the
//! server pages); here we only download `latest.json` and the signed package for this platform,
//! install it and restart the app.

use serde::Serialize;
use tauri::{AppHandle, Manager, ipc::Channel};
use tauri_plugin_updater::UpdaterExt;

/// Inno Setup installer (Windows): no prompts, only a progress window; the app is launched after installation
/// by the installer itself (`[Run]` with `WizardSilent` in kinovna.iss).
#[cfg(windows)]
const INNO_ARGS: &[&str] = &["/SILENT", "/SUPPRESSMSGBOXES", "/NORESTART"];

/// Download progress for the UI (`total` is missing when the server did not report the size).
#[derive(Clone, Serialize)]
pub struct Progress {
    downloaded: u64,
    total: Option<u64>,
}

/// Update error for the UI: `code` is translated as `desktop.update.<code>`.
#[derive(Debug, Serialize)]
pub struct UpdateError {
    code: &'static str,
    message: String,
}

impl UpdateError {
    fn new(code: &'static str, err: impl std::fmt::Display) -> Self {
        Self { code, message: err.to_string() }
    }
}

/// Installed from the Microsoft Store (MSIX package): the Store updates it and the app must not
/// offer its own updates or downloads.
pub fn store_managed() -> bool {
    #[cfg(windows)]
    {
        use windows::Win32::Foundation::APPMODEL_ERROR_NO_PACKAGE;
        use windows::Win32::Storage::Packaging::Appx::GetCurrentPackageFullName;
        let mut len = 0u32;
        // only asks for the length: a packaged process gets ERROR_INSUFFICIENT_BUFFER
        let result = unsafe { GetCurrentPackageFullName(&mut len, None) };
        return result != APPMODEL_ERROR_NO_PACKAGE;
    }
    #[allow(unreachable_code)]
    false
}

/// Can this installation update itself? Not in a development build, in a Store package (the Store
/// updates it), in Flatpak (Flatpak updates it) and on Linux outside AppImage and deb (run from a
/// copy of the binary).
pub fn supported() -> bool {
    if cfg!(dev) || store_managed() {
        return false;
    }
    #[cfg(target_os = "linux")]
    {
        use tauri::utils::{config::BundleType, platform::bundle_type};
        if std::env::var_os("FLATPAK_ID").is_some() {
            return false;
        }
        let appimage = std::env::var_os("APPIMAGE").is_some();
        return appimage || matches!(bundle_type(), Some(BundleType::Deb));
    }
    #[allow(unreachable_code)]
    true
}

/// Downloads and installs the latest version, then restarts the app (Windows: the app exits
/// and the installer launches it after installation). Returns only with an error, or when there is no newer version.
#[tauri::command]
pub async fn update_install(app: AppHandle, progress: Channel<Progress>) -> Result<(), UpdateError> {
    if !supported() {
        return Err(UpdateError::new("unsupported", "this installation is not updated by the app"));
    }
    let builder = app.updater_builder();
    #[cfg(windows)]
    let builder = builder.installer_args(INNO_ARGS.iter().copied());
    let updater = builder.build().map_err(|e| UpdateError::new("failed", e))?;
    let update = updater
        .check()
        .await
        .map_err(|e| UpdateError::new("failed", e))?
        .ok_or_else(|| UpdateError::new("up_to_date", "no newer version"))?;

    let mut downloaded = 0u64;
    let bytes = update
        .download(
            |chunk, total| {
                downloaded += chunk as u64;
                let _ = progress.send(Progress { downloaded, total });
            },
            || {},
        )
        .await
        .map_err(|e| UpdateError::new("failed", e))?;
    // mpv must not outlive the app (installation on Windows ends with `process::exit` without RunEvent::Exit)
    app.state::<crate::mpv::Player>().shutdown().await;
    update.install(bytes).map_err(|e| UpdateError::new("failed", e))?;
    app.restart();
}
