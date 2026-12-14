package io.joshuasalcedo.swafx.webview.exception;

/**
 * The runtime could not start: an unsupported platform (macOS), a loop already running in this
 * process, a library that cannot be found or loaded, one that speaks another protocol, or no {@code
 * app.ready} in time.
 */
public class WebviewStartException extends WebviewException {

  public WebviewStartException(String message) {
    super(message);
  }

  public WebviewStartException(String message, Throwable cause) {
    super(message, cause);
  }
}
