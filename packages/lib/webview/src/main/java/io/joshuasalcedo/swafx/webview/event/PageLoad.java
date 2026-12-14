package io.joshuasalcedo.swafx.webview.event;

/**
 * A view's page started or finished loading ({@code view.<view>.page-load}, feature {@code
 * navigation}): every navigation, the first page's too. {@code url} is where the page is now, for an
 * address bar; {@link #toString()} shows only its origin.
 */
public record PageLoad(String view, State state, String url) implements WebviewEvent {

  public enum State {
    STARTED,
    FINISHED
  }

  @Override
  public String toString() {
    return "PageLoad[" + view + ", " + state + ", " + WebviewEvents.origin(url) + "]";
  }
}
