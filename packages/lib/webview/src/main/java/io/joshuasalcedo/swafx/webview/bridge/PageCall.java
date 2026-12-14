package io.joshuasalcedo.swafx.webview.bridge;

import org.jspecify.annotations.Nullable;

/**
 * A page's call that Java answered, for watching an app while it is developed ({@link
 * PageBridge#onCall}): a command ({@code name} the command) or a route ({@code name} the method and
 * path), with what the page sent, what Java answered (or why it failed) and how long Java took.
 * {@link #toString()} shows neither what was sent nor what was answered: either may hold personal data.
 *
 * @param args       what the page sent: a command's arguments as JSON, a route's body as text; may be null
 * @param result     what Java answered (before it became JSON); null when it failed
 * @param error      why it failed (the exception's message), or null
 * @param durationMs from the call reaching Java to the answer
 */
public record PageCall(String view, String name, @Nullable Object args, @Nullable Object result, @Nullable String error,
    double durationMs) {

  @Override
  public String toString() {
    return "PageCall[" + view + " " + name + (error != null ? " failed" : "") + ", " + Math.round(durationMs) + " ms]";
  }
}
