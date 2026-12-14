package io.joshuasalcedo.swafx.webview.bridge;

/**
 * A page's request to a route ({@code request('GET', '/users/42')}, or a fetch of {@code
 * <base>api/...}): which view it came from (set by the native side, never by the page), the method,
 * the path from {@code /} (still percent-encoded), the query after {@code ?} (raw, empty for none),
 * and the body as text (JSON, usually; empty for none).
 */
public record PageRequest(String view, HttpMethod method, String path, String rawQuery, String body) {

  @Override
  public String toString() {
    return "PageRequest[" + view + " " + method + " " + path + "]";
  }
}
