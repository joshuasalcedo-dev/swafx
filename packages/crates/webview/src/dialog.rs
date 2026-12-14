//! Feature `dialog`: native dialogs (`app.dialog.file`, `app.dialog.message`, PROTOCOL.md §5.7).
//! Each is built on the event loop thread, where its parent window lives, and answered from a
//! thread of its own: a dialog never holds the loop up, so the other windows keep working.

use std::future::Future;
use std::pin::Pin;

use serde_json::json;
use tao::window::Window;

use crate::payload::{FileDialogBody, FileDialogKind, MessageButtons, MessageDialogBody, MessageLevel, Outcome};

pub(crate) type Answer = Pin<Box<dyn Future<Output = Outcome> + Send>>;

/// Waits for `answer` on a thread of its own and hands it to `reply`.
pub(crate) fn answer_later(answer: Answer, reply: impl FnOnce(Outcome) + Send + 'static) {
    let spawned = std::thread::Builder::new().name("swaswa-dialog".into()).spawn(move || reply(pollster::block_on(answer)));
    if let Err(error) = spawned {
        log::error!("no thread for a dialog: {error}");
    }
}

/// An open, save or folder dialog. Answers `{"paths":[...]}`: empty when the user cancelled.
pub(crate) fn file(body: FileDialogBody, parent: Option<&Window>) -> Answer {
    let mut dialog = rfd::AsyncFileDialog::new();
    if let Some(title) = &body.title {
        dialog = dialog.set_title(title);
    }
    if let Some(directory) = &body.directory {
        dialog = dialog.set_directory(directory);
    }
    if let Some(name) = &body.file_name {
        dialog = dialog.set_file_name(name);
    }
    for filter in &body.filters {
        let extensions: Vec<&str> = filter.extensions.iter().map(|e| e.trim_start_matches('.')).collect();
        dialog = dialog.add_filter(&filter.name, &extensions);
    }
    if let Some(window) = parent {
        dialog = dialog.set_parent(window);
    }
    match body.kind {
        FileDialogKind::Open => Box::pin(async move { paths(dialog.pick_file().await.into_iter().collect()) }),
        FileDialogKind::OpenMany => Box::pin(async move { paths(dialog.pick_files().await.unwrap_or_default()) }),
        FileDialogKind::Save => Box::pin(async move { paths(dialog.save_file().await.into_iter().collect()) }),
        FileDialogKind::Folder => Box::pin(async move { paths(dialog.pick_folder().await.into_iter().collect()) }),
    }
}

fn paths(handles: Vec<rfd::FileHandle>) -> Outcome {
    let paths: Vec<String> = handles.iter().map(|h| h.path().to_string_lossy().into_owned()).collect();
    Outcome::json(&json!({ "paths": paths }))
}

/// A message box. Answers `{"answer":"ok"|"cancel"|"yes"|"no"}`; closing it without a button
/// answers `cancel` (`no` for yes/no).
pub(crate) fn message(body: MessageDialogBody, parent: Option<&Window>) -> Answer {
    let mut dialog = rfd::AsyncMessageDialog::new()
        .set_title(&body.title)
        .set_description(&body.text)
        .set_level(match body.level {
            MessageLevel::Info => rfd::MessageLevel::Info,
            MessageLevel::Warning => rfd::MessageLevel::Warning,
            MessageLevel::Error => rfd::MessageLevel::Error,
        })
        .set_buttons(match body.buttons {
            MessageButtons::Ok => rfd::MessageButtons::Ok,
            MessageButtons::OkCancel => rfd::MessageButtons::OkCancel,
            MessageButtons::YesNo => rfd::MessageButtons::YesNo,
            MessageButtons::YesNoCancel => rfd::MessageButtons::YesNoCancel,
        });
    if let Some(window) = parent {
        dialog = dialog.set_parent(window);
    }
    let buttons = body.buttons;
    Box::pin(async move { Outcome::json(&json!({ "answer": answer(dialog.show().await, buttons) })) })
}

fn answer(result: rfd::MessageDialogResult, buttons: MessageButtons) -> &'static str {
    match result {
        rfd::MessageDialogResult::Ok => "ok",
        rfd::MessageDialogResult::Yes => "yes",
        rfd::MessageDialogResult::No => "no",
        rfd::MessageDialogResult::Cancel => "cancel",
        // A backend that names its buttons: by their label, else as dismissed.
        rfd::MessageDialogResult::Custom(label) => match label.to_ascii_lowercase().as_str() {
            "ok" => "ok",
            "yes" => "yes",
            "no" => "no",
            _ if buttons == MessageButtons::YesNo => "no",
            _ => "cancel",
        },
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_box_closed_without_a_button_is_dismissed() {
        let custom = || rfd::MessageDialogResult::Custom("Close".into());
        assert_eq!(answer(custom(), MessageButtons::YesNo), "no");
        assert_eq!(answer(custom(), MessageButtons::OkCancel), "cancel");
        assert_eq!(answer(rfd::MessageDialogResult::Custom("YES".into()), MessageButtons::YesNo), "yes");
        assert_eq!(answer(rfd::MessageDialogResult::Ok, MessageButtons::Ok), "ok");
    }
}
