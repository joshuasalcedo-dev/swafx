package io.joshuasalcedo.swafx.webview.event;

/** A view's window moved to a display of another scale ({@code view.<view>.scale}, feature {@code window}). */
public record ScaleChanged(String view, double scale) implements WebviewEvent {}
