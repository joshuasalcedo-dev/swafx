/**
 * What the native side reports about views (PROTOCOL.md §2.2), as records: {@link
 * io.joshuasalcedo.swafx.webview.event.WebviewEvent} and its kinds. Subscribe with {@link
 * io.joshuasalcedo.swafx.webview.client.WebviewClient#on}; {@link io.joshuasalcedo.swafx.webview.event.WebviewEvents#decode} turns a
 * raw {@link io.joshuasalcedo.swafx.webview.runtime.Event} into one.
 *
 * <p>No record's {@code toString()} shows a URL's path or query, or a file's path: they may carry
 * tokens and names.
 */
package io.joshuasalcedo.swafx.webview.event;
