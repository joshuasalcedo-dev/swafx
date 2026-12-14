package io.joshuasalcedo.swafx.webview.event;

/**
 * A view's window has moved: its outer position, in logical pixels ({@code view.<view>.moved},
 * feature {@code window}). While the user drags it, at most one per round of the event loop.
 */
public record Moved(String view, double x, double y) implements WebviewEvent {}
