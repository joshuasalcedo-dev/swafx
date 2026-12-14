package io.joshuasalcedo.swafx.webview.client;

/**
 * A monitor ({@link WebviewClient#monitors}), in the asking window's logical pixels, so it compares
 * with that window's {@link Geometry}: where it is on the desktop, its size, its scale, whether it
 * is the primary one and whether the window is on it.
 */
public record Monitor(String name, double x, double y, double width, double height, double scaleFactor,
    boolean primary, boolean current) {}
