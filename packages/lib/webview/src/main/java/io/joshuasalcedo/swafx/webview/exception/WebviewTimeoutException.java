package io.joshuasalcedo.swafx.webview.exception;

import java.time.Duration;

/** No reply came in time. The native side may still do what was asked. */
public class WebviewTimeoutException extends WebviewException {

  private final String subject;
  private final Duration timeout;

  public WebviewTimeoutException(String subject, Duration timeout) {
    super(subject + ": no reply within " + timeout);
    this.subject = subject;
    this.timeout = timeout;
  }

  public String subject() {
    return subject;
  }

  public Duration timeout() {
    return timeout;
  }
}
