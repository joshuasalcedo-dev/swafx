package io.joshuasalcedo.swafx.webview.event;

/**
 * A page asked for a new window ({@code target=_blank}, {@code window.open}) in a window opened
 * with {@code newWindows(JAVA)} ({@code view.<view>.new-window}, feature {@code navigation}). Nothing
 * opened: Java decides. {@link #toString()} shows only the URL's origin.
 */
public record NewWindowRequested(String view, String url) implements WebviewEvent {

  @Override
  public String toString() {
    return "NewWindowRequested[" + view + ", " + WebviewEvents.origin(url) + "]";
  }
}
