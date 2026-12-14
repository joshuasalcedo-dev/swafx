package io.joshuasalcedo.swafx.webview.exception;

/**
 * A {@code 403} reply (PROTOCOL.md §4): the view is a window an extension opened, and the subject is one such a window never answers: no feature reaches it.
 */
public class WebviewForbiddenException extends WebviewReplyException {

  public WebviewForbiddenException(String subject, String nativeMessage) {
    super(subject, 403, nativeMessage);
  }
}
