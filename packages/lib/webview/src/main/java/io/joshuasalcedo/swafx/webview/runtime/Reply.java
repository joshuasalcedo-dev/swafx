package io.joshuasalcedo.swafx.webview.runtime;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import io.joshuasalcedo.swafx.webview.exception.WebviewReplyException;

/**
 * A reply from the native side (PROTOCOL.md §4): its {@code Status}, {@code Content-Type} and
 * payload. A reply may carry credentials (cookies, an extension's captured session): {@link
 * #toString()} never shows the payload.
 */
public record Reply(int status, String contentType, byte[] payload) {

  public Reply {
    contentType = contentType == null ? "" : contentType;
    payload = payload == null ? new byte[0] : payload;
  }

  public boolean ok() {
    return status == 200;
  }

  /** The payload as UTF-8 text. */
  public String text() {
    return new String(payload, StandardCharsets.UTF_8);
  }

  /**
   * This reply if it is a {@code 200}; otherwise the typed exception for its status.
   *
   * @throws WebviewReplyException for any other status
   */
  public Reply orThrow(String subject) {
    if (ok()) return this;
    throw WebviewReplyException.of(subject, this);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Reply that && status == that.status && contentType.equals(that.contentType)
        && Arrays.equals(payload, that.payload);
  }

  @Override
  public int hashCode() {
    return 31 * (31 * status + contentType.hashCode()) + Arrays.hashCode(payload);
  }

  @Override
  public String toString() {
    return "Reply[status=" + status + ", " + contentType + ", " + payload.length + " bytes]";
  }
}
