package io.joshuasalcedo.swafx.webview.runtime;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.webview.protocol.Frame;

/**
 * A message the native side sent on its own (not a reply): {@code view.<view>.closed}, {@code
 * app.log}, or an extension's event. {@link #toString()} omits the payload.
 */
public record Event(String subject, List<Frame.Header> headers, byte[] payload) {

  public Event {
    headers = List.copyOf(headers);
    payload = payload == null ? new byte[0] : payload;
  }

  /** The first value of header {@code name}, compared without regard to case; null if absent. */
  public @Nullable String header(String name) {
    for (Frame.Header header : headers) {
      if (header.name().equalsIgnoreCase(name)) return header.value();
    }
    return null;
  }

  /** The payload as UTF-8 text. */
  public String text() {
    return new String(payload, StandardCharsets.UTF_8);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Event that && subject.equals(that.subject) && headers.equals(that.headers)
        && Arrays.equals(payload, that.payload);
  }

  @Override
  public int hashCode() {
    return 31 * (31 * subject.hashCode() + headers.hashCode()) + Arrays.hashCode(payload);
  }

  @Override
  public String toString() {
    return "Event[" + subject + ", " + payload.length + " bytes]";
  }
}
