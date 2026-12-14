package io.joshuasalcedo.swafx.webview.support;

import java.time.Duration;
import java.util.function.BooleanSupplier;

/** Waits for a condition (tests of work that runs on other threads). */
public final class Eventually {

  private Eventually() {}

  public static void until(BooleanSupplier condition, Duration atMost) {
    long deadline = System.nanoTime() + atMost.toNanos();
    while (!condition.getAsBoolean()) {
      if (System.nanoTime() > deadline) throw new AssertionError("not true within " + atMost);
      try {
        Thread.sleep(10);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError("interrupted");
      }
    }
  }
}
