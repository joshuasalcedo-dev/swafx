//! Extension windows must remain isolated even when the generic library enables every feature.
use swaswa_webview_ffi::extension::attachments_for;
use swaswa_webview_ffi::{Attachments, FEATURES, WindowSpec};
#[test]
fn every_feature_is_on_in_this_build() {
    assert_eq!(
        FEATURES,
        [
            "window",
            "devtools",
            "cookie-store",
            "dialog",
            "navigation",
            "dock",
            "bridge"
        ]
    );
}

/// The contrast: with these features a window Java opens does get the bridge, so the empty
/// attachments of an extension's windows are not just an empty build.
#[test]
fn a_window_java_opens_gets_the_bridge_in_this_build() {
    let open = swaswa_webview_ffi::payload::json::<swaswa_webview_ffi::payload::OpenRequest>(
        br#"{"html":"<p>"}"#,
    )
    .ok()
    .unwrap();
    let java =
        swaswa_webview_ffi::runtime::attachments(&open, swaswa_webview_ffi::runtime::Opener::Java);
    assert!(java.ipc);
    assert_eq!(java.custom_protocols, ["swaswa"]);
    assert!(java.runtime_scripts.contains(&"bridge"));
    assert!(java.window_reports && java.moves);
}

#[test]
fn extension_windows_only_get_their_own_script() {
    for visible in [true, false] {
        for scripted in [true, false] {
            let spec = WindowSpec {
                url: "https://example.invalid/".into(),
                title: "Extension".into(),
                width: 800.0,
                height: 600.0,
                decorations: true,
                visible,
                data_directory: None,
                initialization_script: scripted.then(|| "window.extensionReady = true".into()),
            };
            assert_eq!(
                attachments_for(&spec),
                Attachments {
                    own_script: scripted,
                    ..Attachments::default()
                }
            );
        }
    }
}
