package io.joshuasalcedo.swafx.webview.bridge;

/** A route's method: what a page's {@code request(method, path)} may use. */
public enum HttpMethod {
  GET,
  POST,
  PUT,
  PATCH,
  DELETE
}
