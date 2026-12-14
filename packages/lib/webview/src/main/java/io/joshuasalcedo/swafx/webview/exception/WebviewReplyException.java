package io.joshuasalcedo.swafx.webview.exception;

import java.nio.charset.StandardCharsets;
import io.joshuasalcedo.swafx.webview.runtime.Reply;

/**
 * The native side answered with an error status (PROTOCOL.md §4). Carries the subject, the status
 * and the native side's message: a {@code text/plain} error text, which by contract says what is
 * wrong without the values it was given. A body of any other type is never put in the message.
 *
 * <p>{@link #of} picks the most specific subtype for the status.
 */
public class WebviewReplyException extends WebviewException {

  /** The tail of the native side's 404 text for a subject this port does not serve. */
  static final String NOT_IMPLEMENTED = "' is not implemented in this port";

  private static final int MAX_TEXT = 300;

  private final String subject;
  private final int status;
  private final String nativeMessage;

  public WebviewReplyException(String subject, int status, String nativeMessage) {
    super(subject + " failed (" + status + ")" + (nativeMessage.isEmpty() ? "" : ": " + nativeMessage));
    this.subject = subject;
    this.status = status;
    this.nativeMessage = nativeMessage;
  }

  /** The exception for an error reply to {@code subject}. */
  public static WebviewReplyException of(String subject, Reply reply) {
    String text = text(reply);
    return switch (reply.status()) {
      case 400 -> new WebviewBadRequestException(subject, text);
      case 403 -> new WebviewForbiddenException(subject, text);
      case 404 -> text.startsWith("'") && text.endsWith(NOT_IMPLEMENTED)
          ? new WebviewNotImplementedException(subject, text)
          : new WebviewNotFoundException(subject, text);
      case 409 -> new WebviewConflictException(subject, text);
      case 413 -> new WebviewPayloadTooLargeException(subject, text);
      case 500 -> new WebviewNativeFailureException(subject, text);
      case 501 -> new WebviewNotSupportedException(subject, text);
      case 503 -> new WebviewStoppingException(subject, text);
      default -> new WebviewReplyException(subject, reply.status(), text);
    };
  }

  private static String text(Reply reply) {
    if (!reply.contentType().toLowerCase(java.util.Locale.ROOT).startsWith("text/plain")) return "";
    String text = new String(reply.payload(), StandardCharsets.UTF_8).strip();
    return text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) + "…" : text;
  }

  public String subject() {
    return subject;
  }

  /** The reply's status: 400, 403, 404, 409, 413, 500, 501, 503, or another an extension uses. */
  public int status() {
    return status;
  }

  /** The native side's error text; empty when the reply had none, or not as text. */
  public String nativeMessage() {
    return nativeMessage;
  }
}
