package io.joshuasalcedo.swafx.webview.exception;

/** A {@code 409} reply (PROTOCOL.md §4): it clashes with what is already there, e.g. a second login for one session. */
public class WebviewConflictException extends WebviewReplyException {

  public WebviewConflictException(String subject, String nativeMessage) {
    super(subject, 409, nativeMessage);
  }
}
