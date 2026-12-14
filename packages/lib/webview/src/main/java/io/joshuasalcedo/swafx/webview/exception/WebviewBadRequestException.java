package io.joshuasalcedo.swafx.webview.exception;

/** A {@code 400} reply (PROTOCOL.md §4): The payload or subject is malformed, e.g. {@code size} without {@code height}. */
public class WebviewBadRequestException extends WebviewReplyException {

  public WebviewBadRequestException(String subject, String nativeMessage) {
    super(subject, 400, nativeMessage);
  }
}
