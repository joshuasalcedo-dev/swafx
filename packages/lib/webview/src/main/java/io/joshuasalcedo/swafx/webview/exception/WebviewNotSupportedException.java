package io.joshuasalcedo.swafx.webview.exception;

/**
 * A {@code 501} reply (PROTOCOL.md §4): this system cannot do it, e.g. a window's native handle on
 * Linux, or a border colour before Windows 11.
 */
public class WebviewNotSupportedException extends WebviewReplyException {

  public WebviewNotSupportedException(String subject, String nativeMessage) {
    super(subject, 501, nativeMessage);
  }
}
