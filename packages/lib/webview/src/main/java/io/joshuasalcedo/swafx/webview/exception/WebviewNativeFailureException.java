package io.joshuasalcedo.swafx.webview.exception;

/** A {@code 500} reply (PROTOCOL.md §4): It failed on the native side, e.g. the webview refused a URL. */
public class WebviewNativeFailureException extends WebviewReplyException {

  public WebviewNativeFailureException(String subject, String nativeMessage) {
    super(subject, 500, nativeMessage);
  }
}
