//! `protocol/fixtures/payloads.json` (PROTOCOL.md §7): every subject's payloads, taken or refused
//! with `400` by the same parsing and checks the handlers run. Cases of features this build leaves
//! out are skipped: a build without them answers their subjects `404` instead.

use serde_json::Value;

use crate::payload::{self, Outcome};

const PAYLOADS: &str = include_str!("../protocol/fixtures/payloads.json");

fn built(feature: &Value) -> bool {
    feature.as_str().is_none_or(|feature| crate::FEATURES.contains(&feature))
}

/// The payload's bytes as Java sends them: none, text, or JSON. `{absolute}` is a directory of
/// this machine.
fn bytes(payload: &Value) -> Vec<u8> {
    let absolute = std::env::temp_dir().to_string_lossy().into_owned();
    let json = |v: &Value| serde_json::to_string(v).unwrap().replace("{absolute}", &absolute.replace('\\', "\\\\"));
    match payload {
        Value::Null => Vec::new(),
        Value::String(text) => text.clone().into_bytes(),
        other => json(other).into_bytes(),
    }
}

/// What the native side does with `payload` for `subject` before acting on it.
fn take(subject: &str, payload: &[u8]) -> Result<(), Outcome> {
    take_with(subject, payload, &serde_json::Map::new())
}

/// [`take`], with the message's headers (a canvas picture is described by them).
fn take_with(subject: &str, payload: &[u8], _headers: &serde_json::Map<String, Value>) -> Result<(), Outcome> {
    let tokens: Vec<&str> = subject.split('.').collect();
    let json_or_empty = |p: &[u8]| -> Result<(), Outcome> { payload::value(p).map(|_| ()) };
    match tokens.as_slice() {
        ["app", "open"] => payload::json::<payload::OpenRequest>(payload)?.check(),
        ["app", "warm"] => payload::json::<payload::WarmBody>(payload)?.check(),
        ["app", "dialog", "file"] => payload::json::<payload::FileDialogBody>(payload).map(|_| ()),
        ["app", "dialog", "message"] => payload::json::<payload::MessageDialogBody>(payload).map(|_| ()),
        ["view", _, "navigate" | "load-html" | "eval" | "cookies" | "title"] => payload::text(payload).map(|_| ()),
        ["view", _, "size" | "min-size"] => payload::json::<payload::SizeBody>(payload).map(|_| ()),
        ["view", _, "position"] => payload::json::<payload::PositionBody>(payload).map(|_| ()),
        ["view", _, "bounds"] => payload::json::<payload::BoundsBody>(payload).map(|_| ()),
        ["view", _, "state"] => payload::json::<payload::StateBody>(payload).map(|_| ()),
        ["view", _, "theme"] => payload::theme(payload).map(|_| ()),
        ["view", _, "devtools"] => payload::json::<payload::DevtoolsBody>(payload).map(|_| ()),
        ["view", _, "cookies", "set" | "delete"] => payload::json::<payload::CookieBody>(payload).map(|_| ()),
        ["view", _, "zoom"] => payload::zoom(payload).map(|_| ()),
        ["view", _, "window"] => payload::json::<payload::WindowBody>(payload)?.check(),
        ["view", _, "progress"] => payload::json::<payload::ProgressBody>(payload)?.check(),
        ["app", "window-at"] => payload::json::<payload::WindowAtBody>(payload).map(|_| ()),
        ["view", _, "place"] => payload::json::<payload::PlaceBody>(payload).map(|_| ()),
        ["view", _, "adopt"] => payload::json::<payload::AdoptBody>(payload).map(|_| ()),
        ["view", _, "detach"] => payload::json::<payload::DetachBody>(payload).map(|_| ()),
        ["view", _, "set-owner"] => payload::json::<payload::SetOwnerBody>(payload).map(|_| ()),
        #[cfg(feature = "bridge")]
        ["view", _, "frame", _] => {
            let mut message = crate::frame::Message::new(subject).payload(payload.to_vec());
            for (name, value) in _headers {
                message = message.header(name, value.as_str().unwrap_or_default());
            }
            crate::page::picture(&message).map(|_| ())
        }
        ["view", _, "emit", ..] | ["view", _, "call", _] => json_or_empty(payload),
        ["view", _, "shortcuts"] => payload::json::<Vec<String>>(payload).map(|_| ()),
        ["view", _, "floating"] => match payload::text(payload)?.trim() {
            "true" | "false" => Ok(()),
            _ => Err(Outcome::error(400, "floating is true or false")),
        },
        // Subjects without a payload: whatever comes is not read.
        ["app", "list" | "quit" | "cursor"]
        | ["view", _, "show" | "hide" | "focus" | "close" | "front" | "client" | "geometry" | "monitors" | "handle" | "reload" | "back" | "forward" | "print" | "clear-browsing-data"]
        | ["view", _, "cookies", "all"] => json_or_empty(payload),
        _ => panic!("payloads.json names a subject the conformance test does not know: {subject}"),
    }
}

#[test]
fn every_subjects_payloads_are_taken_or_refused_with_400() {
    let fixtures: Value = serde_json::from_str(PAYLOADS).unwrap();
    let mut checked = 0;
    for case in fixtures["requests"].as_array().unwrap() {
        if !built(&case["feature"]) {
            continue;
        }
        let subject = case["subject"].as_str().unwrap();
        let headers = case["headers"].as_object().cloned().unwrap_or_default();
        let decode = |v: &Value| {
            use base64::Engine;
            base64::engine::general_purpose::STANDARD.decode(v.as_str().unwrap()).unwrap()
        };
        for valid in case["validBase64"].as_array().into_iter().flatten() {
            if let Err(outcome) = take_with(subject, &decode(valid), &headers) {
                panic!("{subject} refused {valid}: {}", String::from_utf8_lossy(&outcome.body));
            }
            checked += 1;
        }
        for invalid in case["invalidBase64"].as_array().into_iter().flatten() {
            assert_eq!(take_with(subject, &decode(invalid), &headers).err().map(|o| o.status), Some(400), "{subject} {invalid}");
            checked += 1;
        }
        for valid in case["valid"].as_array().into_iter().flatten() {
            if let Err(outcome) = take(subject, &bytes(valid)) {
                panic!("{subject} refused {valid}: {}", String::from_utf8_lossy(&outcome.body));
            }
            checked += 1;
        }
        for invalid in case["invalid"].as_array().into_iter().flatten() {
            match take(subject, &bytes(invalid)) {
                Ok(()) => panic!("{subject} took {invalid}"),
                Err(outcome) => assert_eq!(outcome.status, 400, "{subject} {invalid}"),
            }
            checked += 1;
        }
    }
    assert!(checked > 20);
}

#[test]
fn every_event_has_examples_and_a_java_record() {
    let fixtures: Value = serde_json::from_str(PAYLOADS).unwrap();
    for event in fixtures["events"].as_array().unwrap() {
        let subject = event["subject"].as_str().unwrap();
        assert!(crate::frame::valid_subject(subject), "{subject}");
        assert!(event["java"].is_string(), "{subject}");
        assert!(!event["examples"].as_array().unwrap().is_empty(), "{subject}");
    }
}

#[test]
fn every_subject_that_answers_404_without_its_feature_is_in_the_fixtures() {
    let fixtures: Value = serde_json::from_str(PAYLOADS).unwrap();
    let subjects: Vec<&str> = fixtures["requests"].as_array().unwrap().iter().map(|c| c["subject"].as_str().unwrap()).collect();
    for subject in ["app.warm", "app.dialog.file", "app.dialog.message", "view.wv-1.state", "view.wv-1.geometry", "view.wv-1.devtools",
                    "view.wv-1.cookies.all", "view.wv-1.cookies.set", "view.wv-1.cookies.delete", "view.wv-1.zoom", "view.wv-1.window",
                    "view.wv-1.progress", "view.wv-1.reload", "view.wv-1.print", "view.wv-1.clear-browsing-data", "view.wv-1.handle",
                    "view.wv-1.monitors", "view.wv-1.min-size", "view.wv-1.theme", "view.wv-1.back", "view.wv-1.forward"] {
        assert!(subjects.contains(&subject), "{subject} has no cases");
    }
}
