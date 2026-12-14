package io.joshuasalcedo.swafx.webview.event;

/** A view's page changed its {@code document.title} ({@code view.<view>.title-changed}, feature {@code navigation}). */
public record TitleChanged(String view, String title) implements WebviewEvent {}
