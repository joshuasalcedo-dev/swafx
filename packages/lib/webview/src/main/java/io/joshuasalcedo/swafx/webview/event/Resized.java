package io.joshuasalcedo.swafx.webview.event;

/**
 * A view's window has a new inner size, in logical pixels ({@code view.<view>.resized}, feature
 * {@code window}). While the user drags its edge, at most one per round of the event loop: the last size.
 */
public record Resized(String view, double width, double height) implements WebviewEvent {}
