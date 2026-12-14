package io.joshuasalcedo.swafx.webview.client;

/**
 * One cookie of a view's store (PROTOCOL.md §5.3). The value is a credential: {@link #toString()}
 * never shows it, and nothing in this library logs it.
 */
public record WebviewCookie(String name, String value, String domain, String path, boolean httpOnly, boolean secure) {

  @Override
  public String toString() {
    return "WebviewCookie[" + name + ", domain=" + domain + ", path=" + path + ", value=<redacted>]";
  }
}
