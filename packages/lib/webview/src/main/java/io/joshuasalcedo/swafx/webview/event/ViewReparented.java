package io.joshuasalcedo.swafx.webview.event;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A view moved to another window, its page running on ({@code view.<view>.reparented}, feature
 * {@code dock}): into {@code host}'s window ({@code adopt}), or out into a window of its own
 * ({@code detach}, {@code host} null).
 */
public record ViewReparented(String view, @Nullable String host) implements WebviewEvent {

  /** The view whose window it is in now; empty when it has a window of its own. */
  public Optional<String> hostView() {
    return Optional.ofNullable(host);
  }
}
