package io.joshuasalcedo.swafx.webview.exception;

/**
 * {@code wv_send} refused the frame before reading what it asks for: it is malformed (e.g. an invalid
 * subject) or over a limit (PROTOCOL.md §1.3, §6).
 */
public class WebviewFrameRejectedException extends WebviewException {

  private final String subject;

  public WebviewFrameRejectedException(String subject) {
    super(subject + ": the native side refused the frame as malformed or over a limit");
    this.subject = subject;
  }

  public String subject() {
    return subject;
  }
}
