package io.joshuasalcedo.swafx.webview.exception;

/** A {@code 503} reply (PROTOCOL.md §4): The event loop is stopping. */
public class WebviewStoppingException extends WebviewReplyException {

  public WebviewStoppingException(String subject, String nativeMessage) {
    super(subject, 503, nativeMessage);
  }
}
