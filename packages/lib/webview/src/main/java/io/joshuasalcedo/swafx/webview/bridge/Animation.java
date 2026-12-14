package io.joshuasalcedo.swafx.webview.bridge;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;

/**
 * A canvas Java animates: each frame painted for the time it is shown, sent once the one before is
 * on the canvas. A shown page puts each at the display's refresh, so it runs at the display's rate,
 * in step with it; a page that draws slower slows it, never floods it. It runs until {@link #stop()},
 * until the painter fails, or until the view closes.
 *
 * <pre>{@code Animation spin = Animation.start(client, view, "chart", seconds -> render(seconds));}</pre>
 */
public final class Animation {

  /** Paints the frame shown {@code seconds} after the animation started. */
  @FunctionalInterface
  public interface Painter {
    CanvasFrame paint(double seconds) throws Exception;
  }

  private final AtomicBoolean running = new AtomicBoolean(true);
  private final CompletableFuture<Long> stopped = new CompletableFuture<>();
  private volatile double framesPerSecond;
  private volatile long frames;

  private Animation() {}

  /** Starts animating view {@code view}'s {@code <canvas id="canvas">} with {@code painter}; returns at once. */
  public static Animation start(WebviewClient client, String view, String canvas, Painter painter) {
    Objects.requireNonNull(client, "client");
    Objects.requireNonNull(painter, "painter");
    if (!canvas.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalArgumentException("not a canvas id (letters, digits, - and _): " + canvas);
    Animation animation = new Animation();
    Thread.ofPlatform().daemon().name("swaswa-animation-" + view + "-" + canvas).start(() -> animation.run(client, view, canvas, painter));
    return animation;
  }

  private void run(WebviewClient client, String view, String canvas, Painter painter) {
    long started = System.nanoTime(), second = started;
    long inSecond = 0;
    try {
      while (running.get()) {
        CanvasFrame frame = painter.paint((System.nanoTime() - started) / 1e9);
        client.drawFrame(view, canvas, frame);
        frames++;
        inSecond++;
        long now = System.nanoTime();
        if (now - second >= 500_000_000L) { // measured over half a second
          framesPerSecond = inSecond * 1e9 / (now - second);
          second = now;
          inSecond = 0;
        }
      }
      stopped.complete(frames);
    } catch (Throwable failed) {
      running.set(false);
      stopped.completeExceptionally(failed); // the view closed, the canvas went, or the painter failed
    }
  }

  /** Stops after the frame on its way; {@link #whenStopped()} completes then. */
  public void stop() {
    running.set(false);
  }

  public boolean running() {
    return running.get();
  }

  /** Frames drawn a second, measured over the last half second (0 until then). */
  public double framesPerSecond() {
    return framesPerSecond;
  }

  public long frames() {
    return frames;
  }

  /** Completes with how many frames were drawn once it stops; fails with why if it stopped on its own. */
  public CompletableFuture<Long> whenStopped() {
    return stopped;
  }
}
