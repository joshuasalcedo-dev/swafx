package io.joshuasalcedo.swafx.webview.client;

/**
 * Where the pointer is on the screen ({@link WebviewClient#cursor}, feature {@code dock}): in the
 * logical pixels of the monitor it is on (as a window's {@link Geometry}), and in physical pixels,
 * with that monitor's scale.
 */
public record Cursor(double x, double y, double physicalX, double physicalY, double scale) {}
