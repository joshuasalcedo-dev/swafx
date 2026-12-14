package io.joshuasalcedo.swafx.webview.event;

/**
 * A key the window answers itself was pressed in its page ({@code view.<view>.shortcut}, feature
 * {@code bridge}): {@code Mod+S}. The page did nothing with it.
 */
public record Shortcut(String view, String shortcut) implements WebviewEvent {}
