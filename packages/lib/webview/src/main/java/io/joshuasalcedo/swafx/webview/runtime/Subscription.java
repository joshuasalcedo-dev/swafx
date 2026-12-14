package io.joshuasalcedo.swafx.webview.runtime;

/** A listener's registration; closing it stops further deliveries. Closing twice is harmless. */
@FunctionalInterface
public interface Subscription extends AutoCloseable {
  @Override
  void close();
}
