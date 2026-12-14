package io.joshuasalcedo.swafx.webview.client;

import org.jspecify.annotations.Nullable;

/**
 * The taskbar button's progress ({@link WebviewClient#progress}, feature {@code navigation}): a
 * state and, for {@link State#NORMAL}, {@link State#PAUSED} and {@link State#ERROR}, how far, 0 to 100.
 */
public record Progress(State state, @Nullable Integer value) {

  public enum State {
    NONE,
    NORMAL,
    INDETERMINATE,
    PAUSED,
    ERROR
  }

  public Progress {
    java.util.Objects.requireNonNull(state, "state");
    if (value != null && (value < 0 || value > 100)) throw new IllegalArgumentException("a progress value is 0 to 100");
  }

  public static Progress none() {
    return new Progress(State.NONE, null);
  }

  public static Progress indeterminate() {
    return new Progress(State.INDETERMINATE, null);
  }

  public static Progress of(int percent) {
    return new Progress(State.NORMAL, percent);
  }
}
