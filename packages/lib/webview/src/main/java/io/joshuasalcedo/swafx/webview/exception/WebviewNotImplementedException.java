package io.joshuasalcedo.swafx.webview.exception;

/**
 * A {@code 404} whose text is {@code '<subject>' is not implemented in this port}: the native
 * runtime knows the subject but this port leaves it out (PROTOCOL.md marks which, e.g. {@code
 * app.play}). Distinct from {@link WebviewNotFoundException}, which is a missing view or an unknown
 * subject.
 */
public class WebviewNotImplementedException extends WebviewReplyException {

  public WebviewNotImplementedException(String subject, String nativeMessage) {
    super(subject, 404, nativeMessage);
  }
}
