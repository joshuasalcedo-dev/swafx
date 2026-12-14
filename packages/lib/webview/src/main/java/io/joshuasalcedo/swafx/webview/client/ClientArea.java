package io.joshuasalcedo.swafx.webview.client;

/**
 * Where a window's client area (its page's) is on the screen ({@link WebviewClient#clientArea},
 * feature {@code dock}): physical pixels, and the window's scale (physical pixels per logical one).
 */
public record ClientArea(int x, int y, int width, int height, double scale) {

  /** Its width in logical pixels. */
  public double logicalWidth() {
    return width / scale;
  }

  /** Its height in logical pixels. */
  public double logicalHeight() {
    return height / scale;
  }
}
