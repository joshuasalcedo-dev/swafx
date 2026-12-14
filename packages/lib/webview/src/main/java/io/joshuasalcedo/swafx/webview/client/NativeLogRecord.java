package io.joshuasalcedo.swafx.webview.client;

/**
 * One {@code app.log} record (PROTOCOL.md §2.2): a log record of the native side (the runtime, Tao,
 * Wry). The runtime also logs it through slf4j, as {@code io.joshuasalcedo.swafx.webview.native}.
 *
 * @param level {@code error}, {@code warn}, {@code info}, {@code debug} or {@code trace}
 * @param target the Rust module that logged it, e.g. {@code wry::webview}
 */
public record NativeLogRecord(String level, String target, String message) {}
