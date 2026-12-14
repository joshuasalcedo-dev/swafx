package io.joshuasalcedo.swafx.webview.event;

import java.nio.file.Path;
import org.jspecify.annotations.Nullable;

/**
 * A download in a window opened with {@code downloads(true)} ({@code view.<view>.download}, feature
 * {@code navigation}): started, then finished or failed. {@code path} is where it is written; null
 * when the engine did not say (always on macOS). {@link #toString()} shows only the URL's origin and
 * no path.
 */
public record Download(String view, State state, String url, @Nullable Path path) implements WebviewEvent {

  public enum State {
    STARTED,
    FINISHED,
    FAILED
  }

  @Override
  public String toString() {
    return "Download[" + view + ", " + state + ", " + WebviewEvents.origin(url) + "]";
  }
}
