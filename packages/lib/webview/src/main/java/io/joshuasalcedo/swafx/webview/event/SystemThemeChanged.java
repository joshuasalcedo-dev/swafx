package io.joshuasalcedo.swafx.webview.event;

import io.joshuasalcedo.swafx.webview.client.Theme;

/**
 * The system's theme changed ({@code view.<view>.system-theme}, feature {@code window}): {@link
 * Theme#LIGHT} or {@link Theme#DARK}.
 */
public record SystemThemeChanged(String view, Theme theme) implements WebviewEvent {}
