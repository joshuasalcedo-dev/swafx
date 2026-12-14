package io.joshuasalcedo.swafx.webview.exception;

/**
 * Base of every failure this library reports. Messages name subjects, statuses and the native side's
 * own error text; never a payload's bytes, cookies, tokens or profile paths.
 */
public class WebviewException extends RuntimeException {

  public WebviewException(String message) {
    super(message);
  }

  public WebviewException(String message, Throwable cause) {
    super(message, cause);
  }
}
