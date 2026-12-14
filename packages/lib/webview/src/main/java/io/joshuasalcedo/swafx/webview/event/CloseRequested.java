package io.joshuasalcedo.swafx.webview.event;

/**
 * The user asked to close a view's window opened with {@code confirmClose} (its close button,
 * Alt+F4): it stays open until Java closes it ({@code view.<view>.close-requested}, feature {@code window}).
 */
public record CloseRequested(String view) implements WebviewEvent {}
