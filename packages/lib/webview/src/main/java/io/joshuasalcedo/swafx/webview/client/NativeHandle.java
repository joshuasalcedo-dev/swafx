package io.joshuasalcedo.swafx.webview.client;

/**
 * A window's native handle ({@link WebviewClient#handle}), for code that talks to the system itself:
 * {@code kind} is {@code hwnd} on Windows, {@code nswindow} on macOS.
 */
public record NativeHandle(String kind, long handle) {}
