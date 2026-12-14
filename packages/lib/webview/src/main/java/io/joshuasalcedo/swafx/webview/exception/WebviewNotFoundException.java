package io.joshuasalcedo.swafx.webview.exception;

/** A {@code 404} reply (PROTOCOL.md §4): No such view, socket or subject. */
public class WebviewNotFoundException extends WebviewReplyException {

  public WebviewNotFoundException(String subject, String nativeMessage) {
    super(subject, 404, nativeMessage);
  }
}
