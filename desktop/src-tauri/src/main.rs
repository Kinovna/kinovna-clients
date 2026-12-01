// No console window on Windows (even in a debug build, otherwise an empty terminal opens behind the app).
#![windows_subsystem = "windows"]

fn main() {
    kinovna_desktop_lib::run();
}
