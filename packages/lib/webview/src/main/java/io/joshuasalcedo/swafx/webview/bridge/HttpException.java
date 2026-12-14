package io.joshuasalcedo.swafx.webview.bridge;

/**
 * Thrown by a route or a command to answer with a status other than 500, e.g. {@code throw new
 * HttpException(404, "no user 42")}. The page gets the status and the message.
 */
public class HttpException extends RuntimeException {

  private final int status;

  public HttpException(int status, String message) {
    super(message);
    if (status < 400 || status > 599) throw new IllegalArgumentException("an error status is 400 to 599: " + status);
    this.status = status;
  }

  public int status() {
    return status;
  }
}
