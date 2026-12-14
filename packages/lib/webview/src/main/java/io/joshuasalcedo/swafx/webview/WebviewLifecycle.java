package io.joshuasalcedo.swafx.webview;

import java.util.Objects;
import org.springframework.context.SmartLifecycle;
import io.joshuasalcedo.swafx.webview.runtime.WebviewRuntime;

/**
 * Starts the {@link WebviewRuntime} with the application context (waiting for {@code app.ready}) and
 * stops it on shutdown: {@code app.quit}, then waiting for the loop to end. A runtime starts once.
 */
public class WebviewLifecycle implements SmartLifecycle {

  private final WebviewRuntime runtime;
  private volatile boolean started;

  public WebviewLifecycle(WebviewRuntime runtime) {
    this.runtime = Objects.requireNonNull(runtime, "runtime");
  }

  @Override
  public void start() {
    if (started) return;
    runtime.start();
    started = true;
  }

  @Override
  public void stop() {
    if (!started) return;
    started = false;
    runtime.close();
  }

  @Override
  public boolean isRunning() {
    return started && runtime.isRunning();
  }
}
