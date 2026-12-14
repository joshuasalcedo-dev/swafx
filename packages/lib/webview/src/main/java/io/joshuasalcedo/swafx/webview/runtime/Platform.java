package io.joshuasalcedo.swafx.webview.runtime;

import java.util.Locale;

/** Where the runtime can run. */
public final class Platform {

  private Platform() {}

  /**
   * Whether the event loop can run on a thread of its own here. Not on macOS, where it must run on
   * the process's main thread, which a JVM application does not give away.
   */
  public static boolean supported() {
    return supported(System.getProperty("os.name", ""));
  }

  static boolean supported(String osName) {
    return !osName.toLowerCase(Locale.ROOT).startsWith("mac");
  }
}
