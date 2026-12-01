fn main() {
    // The app's own commands get `allow-<command>` permissions, which are granted by the capability
    // (local window and remote server, see `server.rs`).
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(
        tauri_build::AppManifest::new().commands(&[
            "server_get",
            "server_check",
            "server_connect",
            "server_change",
            "server_ready",
            "player_load",
            "player_command",
            "player_stop",
            "debug_open",
            "open_external",
            "update_install",
        ]),
    ))
    .expect("tauri build");
}
