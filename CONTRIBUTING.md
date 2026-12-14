# Contributing to SwaFX

Include a small reproducible example with a bug report. For UI changes, describe the expected interaction, operating system and Java version. Remove private URLs, cookies and application data from logs.

Use the tools listed in the [README](README.md). Run these checks from the repository root.

```powershell
mvn -B verify
cargo test --locked -p swaswa-webview-ffi --no-default-features
cargo test --locked -p swaswa-webview-ffi --features bridge
cargo test --locked --workspace
cargo clippy --locked --workspace --all-targets -- -D warnings
```

The default Java run includes headless FXML tests. For a control property, exercise the FXML attribute and its getter. For a protocol change, update the fixtures and [protocol](packages/crates/webview/PROTOCOL.md) alongside both implementations.

## Interactive Windows checks

Run these on an unlocked desktop. The tests open windows and check focus, positioning and browser behavior. Leave the keyboard and mouse idle during the run.

```powershell
cargo build --locked -p swaswa-webview-dylib
mvn verify "-Dswaswa.fx.windowTests=true" "-Dswaswa.webview.library.path=${PWD}\rust-target\debug\swaswa_webview.dll"
```

Report failures with the test name and the first assertion in the module's `target/surefire-reports` directory. Keep generated files and native binaries out of source changes.
