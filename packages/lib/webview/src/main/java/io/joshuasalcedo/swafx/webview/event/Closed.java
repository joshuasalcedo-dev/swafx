package io.joshuasalcedo.swafx.webview.event;

/** A view's window closed ({@code view.<view>.closed}), by the user or by Java. */
public record Closed(String view) implements WebviewEvent {}
