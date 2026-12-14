# TODO

## Webview (swaswa-webview)

`swaswa-webview` is wired into `swaswa-fx` as an optional dependency (`requires static`), and keeping it optional is
intentional. Only `WebviewPaneMfx` uses it, and the only caller is the showcase's `ui.core.webview` page
(`WebviewDemo`, `ShowcaseWebview`). The gaps below are about how it's tested and used, not about it being optional.

### 1. Run the native Java tests in CI

- [x] In `.github/workflows/verify.yml`, build `swaswa-webview-dylib` **before** `mvn verify`, not after it.
- [x] Pass the built library to Maven, so the tests that are skipped by default run:
      `mvn -B -ntp verify "-Dswaswa.webview.library.path=${{ github.workspace }}\rust-target\debug\swaswa_webview.dll"`
      (`.cargo/config.toml` sets the target dir to `rust-target`).
- [x] Turn on the window tests in the same job (`-Dswaswa.fx.windowTests=true`) if they're stable on `windows-latest`.
- [ ] Confirm that `WebviewNativeSmokeTest`, `WebviewPaneSmokeTest` and `NativeWindowHandleSmokeTest` actually run
      (not just get skipped) in the CI log. (Needs a CI run; if the window tests prove flaky on `windows-latest`,
      drop `-Dswaswa.fx.windowTests=true` from the `mvn verify` step.)

Why: the FFI binding, window parenting and geometry sync are the most fragile parts, and none of them are tested
by `mvn verify` today.

### 2. Give it one real use, or freeze it

- [ ] Decide: is the webview a product feature (for example, a rich HTML chat or message pane), or not?
- [ ] If it is, build that one real feature on `WebviewPaneMfx`, and fix the API (runtime, docking, reparenting)
      based on what that feature actually needs.
- [ ] If it isn't, freeze it: mark the API experimental in the README, or move `packages/lib/webview` and
      `packages/crates/*` to their own repo, so swafx stays a pure JavaFX library.

Why: two Rust crates, an FFI protocol, Spring auto-configuration and docking/MDI code are being maintained for a
demo page.

### 3. Known limits to document (if it stays)

- [x] Document in `packages/lib/fx/README.md` that `WebviewPaneMfx` is a native window placed over the scene:
      JavaFX popups, menus, tooltips and toasts can't draw over it, it doesn't clip correctly inside a `ScrollPane`,
      and JavaFX effects and transforms don't apply to it.
- [x] Recommend one webview per large area (a window or a big content region), never one per small component.
