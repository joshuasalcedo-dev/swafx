package io.joshuasalcedo.swafx.webview.event;

/**
 * A person moving or sizing a view's window (its title bar or an edge dragged), or a floating view
 * inside its window ({@code view.<view>.move}, feature {@code dock}, Windows): when they start, while
 * they do (about 30 times a second), and when they let go. Bounds are the outer ones and the pointer
 * is where it is, both in physical screen pixels; {@code ctrl}, {@code shift}, {@code alt} are held keys.
 */
public record WindowMove(String view, Phase phase, int x, int y, int width, int height, int cursorX, int cursorY,
    boolean ctrl, boolean shift, boolean alt) implements WebviewEvent {

  public enum Phase {
    STARTED,
    MOVING,
    ENDED
  }
}
