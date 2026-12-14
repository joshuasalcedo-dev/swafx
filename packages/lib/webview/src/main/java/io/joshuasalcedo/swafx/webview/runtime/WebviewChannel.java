package io.joshuasalcedo.swafx.webview.runtime;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Requests to the native runtime and the events it sends, as frames (PROTOCOL.md). Any subject goes
 * through unchanged: the built-in {@code app.*} and {@code view.*} ones ({@link
 * io.joshuasalcedo.swafx.webview.client.WebviewClient} types them), and those a product library's extension serves
 * (e.g. {@code acme.*}), which get typed clients in their own modules.
 */
public interface WebviewChannel {

  /**
   * Sends {@code payload} to {@code subject} with a fresh {@code Reply-To}, labelled {@code
   * contentType} when not empty. Completes with the reply whatever its status (see {@link
   * Reply#orThrow}); fails with {@link io.joshuasalcedo.swafx.webview.exception.WebviewTimeoutException} when no
   * reply comes within {@code timeout}, {@link io.joshuasalcedo.swafx.webview.exception.WebviewUnavailableException}
   * when no loop runs or it stops first, and {@link
   * io.joshuasalcedo.swafx.webview.exception.WebviewFrameRejectedException} when the native side refuses the frame.
   */
  CompletableFuture<Reply> request(String subject, byte[] payload, String contentType, Duration timeout);

  /**
   * {@link #request(String, byte[], String, Duration)} with headers of its own: {@code headers}'s
   * subject and headers (a canvas picture's {@code Format}, {@code Width}, {@code Height}), a fresh
   * {@code Reply-To} added. A channel that cannot send headers supports only a frame without any.
   */
  default CompletableFuture<Reply> request(io.joshuasalcedo.swafx.webview.protocol.Frame headers, byte[] payload, String contentType, Duration timeout) {
    if (!headers.headers().isEmpty()) throw new UnsupportedOperationException("this channel sends no headers of a request's own");
    return request(headers.subject(), payload, contentType, timeout);
  }

  /** {@link #request(String, byte[], String, Duration)} with a JSON payload (§3's default). */
  default CompletableFuture<Reply> request(String subject, byte[] payload, Duration timeout) {
    return request(subject, payload, "application/json", timeout);
  }

  /**
   * Every event whose subject starts with {@code prefix}, in the order the native side sent them, on
   * one event thread, until the subscription is closed. A listener that throws is logged and keeps
   * its subscription.
   */
  Subscription subscribe(String prefix, Consumer<Event> listener);

  /**
   * Sends {@code frame} as it is, waiting for nothing: for messages that get no reply, such as
   * Java's answer to a page's call ({@code view.<view>.call.<n>}, PROTOCOL.md §2.3), which carries
   * its own {@code Status}. Fails with {@link io.joshuasalcedo.swafx.webview.exception.WebviewUnavailableException}
   * when no loop runs and {@link io.joshuasalcedo.swafx.webview.exception.WebviewFrameRejectedException} when the
   * native side refuses the frame. A channel that only requests does not support it.
   */
  default void publish(io.joshuasalcedo.swafx.webview.protocol.Frame frame) {
    throw new UnsupportedOperationException("this channel only sends requests");
  }
}
