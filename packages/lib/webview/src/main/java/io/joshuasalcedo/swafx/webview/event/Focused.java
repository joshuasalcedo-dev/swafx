package io.joshuasalcedo.swafx.webview.event;

/** A view's window became, or stopped being, the active window ({@code view.<view>.focused}, feature {@code window}). */
public record Focused(String view, boolean focused) implements WebviewEvent {}
