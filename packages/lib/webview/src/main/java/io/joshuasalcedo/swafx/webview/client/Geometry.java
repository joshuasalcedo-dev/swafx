package io.joshuasalcedo.swafx.webview.client;

/**
 * Where a view's window is and how it is shown ({@link WebviewClient#geometry}, PROTOCOL.md §5.8):
 * its outer position and inner size in logical pixels, and the display's scale (physical pixels per
 * logical one).
 */
public record Geometry(double x, double y, double width, double height, double scaleFactor, boolean minimized,
    boolean maximized, boolean fullscreen, boolean focused, boolean visible) {}
