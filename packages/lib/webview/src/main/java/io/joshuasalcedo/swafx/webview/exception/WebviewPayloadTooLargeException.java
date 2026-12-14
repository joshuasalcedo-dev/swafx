package io.joshuasalcedo.swafx.webview.exception;

/** A {@code 413} reply (PROTOCOL.md §4): The payload is over a limit. */
public class WebviewPayloadTooLargeException extends WebviewReplyException {

  public WebviewPayloadTooLargeException(String subject, String nativeMessage) {
    super(subject, 413, nativeMessage);
  }
}
