package io.joshuasalcedo.swafx.webview.event;

/**
 * A view's window was minimized, maximized, made fullscreen, or back from one of them ({@code
 * view.<view>.window-state}, feature {@code window}).
 */
public record WindowState(String view, boolean minimized, boolean maximized, boolean fullscreen) implements WebviewEvent {

  /** Shown normally: neither minimized, maximized nor fullscreen. */
  public boolean restored() {
    return !minimized && !maximized && !fullscreen;
  }
}
