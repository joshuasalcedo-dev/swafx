package io.joshuasalcedo.swafx.webview.exception;

/** No event loop to talk to: not started yet, stopping, or stopped. Nothing was done. */
public class WebviewUnavailableException extends WebviewException {

  public WebviewUnavailableException(String message) {
    super(message);
  }
}
