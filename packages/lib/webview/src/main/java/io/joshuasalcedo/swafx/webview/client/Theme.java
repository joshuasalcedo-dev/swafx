package io.joshuasalcedo.swafx.webview.client;

/**
 * Light or dark, for a window's frame and its page's {@code prefers-color-scheme} (PROTOCOL.md
 * §5.1). {@link #SYSTEM} follows the system's setting, and changes when it does.
 */
public enum Theme {
  SYSTEM,
  LIGHT,
  DARK;

  /** The protocol's name: {@code system}, {@code light} or {@code dark}. */
  public String wire() {
    return name().toLowerCase(java.util.Locale.ROOT);
  }

  /** The theme a protocol name says; {@link #SYSTEM} for anything else. */
  public static Theme ofWire(String name) {
    return switch (name) {
      case "light" -> LIGHT;
      case "dark" -> DARK;
      default -> SYSTEM;
    };
  }
}
