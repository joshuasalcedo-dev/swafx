/**
 * The page's bridge to Java (feature {@code bridge} of the native runtime, PROTOCOL.md §2.3–2.4):
 * {@link io.joshuasalcedo.swafx.webview.bridge.PageBridge} answers the commands pages invoke ({@code
 * invoke('users.find', {id: 42})}), their requests to routes ({@code
 * request('GET', '/users/42')}, the controllers' generated client) and their requests for the app's
 * files ({@link io.joshuasalcedo.swafx.webview.bridge.Assets}). Java pushes to pages with {@link
 * io.joshuasalcedo.swafx.webview.client.WebviewClient#emit} and draws on their canvases with {@link
 * io.joshuasalcedo.swafx.webview.client.WebviewClient#drawFrame}. Only windows Java opens have a bridge: a window
 * an extension opens never does.
 */
package io.joshuasalcedo.swafx.webview.bridge;
