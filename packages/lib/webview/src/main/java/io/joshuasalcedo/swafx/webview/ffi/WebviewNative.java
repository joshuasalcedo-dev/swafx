package io.joshuasalcedo.swafx.webview.ffi;

import java.util.function.Consumer;

/**
 * The native library's three functions (PROTOCOL.md §6), as the runtime uses them. {@link
 * FfmWebviewNative} calls the real library through FFM; tests use an in-process stand-in.
 */
public interface WebviewNative {

  /** {@link #send}: the frame was taken. */
  int SENT = 0;
  /** {@link #send}: no event loop is running. */
  int NOT_RUNNING = 1;
  /** {@link #send}: the frame is malformed or over a limit. */
  int MALFORMED = 2;

  /** {@code wv_version}: the library's version, e.g. {@code 0.1.0}. */
  String version();

  /**
   * {@code wv_run}: runs the event loop on the calling thread until {@code app.quit}. {@code
   * onMessage} gets every frame the native side sends, mostly on this thread: it must return
   * quickly and must not throw. Returns the loop's exit code.
   *
   * @throws IllegalStateException if a loop is already running, or it failed to run
   */
  int run(Consumer<byte[]> onMessage);

  /** {@code wv_send}: hands one frame to the loop from any thread: {@link #SENT}, {@link #NOT_RUNNING} or {@link #MALFORMED}. */
  int send(byte[] frame);
}
