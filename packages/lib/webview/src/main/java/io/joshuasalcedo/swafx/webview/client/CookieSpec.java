package io.joshuasalcedo.swafx.webview.client;

import java.time.Duration;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A cookie to set or delete ({@link WebviewClient#setCookie}, {@link WebviewClient#deleteCookie},
 * PROTOCOL.md §5.3, feature {@code cookie-store}). Only the name is needed: the domain defaults to
 * the page's host, the path to {@code /}, and without {@link #maxAge} it is a session cookie. A
 * delete finds the cookie by name, domain and path. The value is a credential: {@link #toString()}
 * never shows it.
 */
public final class CookieSpec {

  /** How the cookie goes along with requests from other sites. */
  public enum SameSite {
    STRICT("Strict"),
    LAX("Lax"),
    NONE("None");

    private final String wire;

    SameSite(String wire) {
      this.wire = wire;
    }
  }

  private final String name;
  private String value = "";
  private @Nullable String domain;
  private @Nullable String path;
  private boolean secure;
  private boolean httpOnly;
  private @Nullable SameSite sameSite;
  private @Nullable Duration maxAge;

  private CookieSpec(String name) {
    this.name = Objects.requireNonNull(name, "name");
  }

  public static CookieSpec named(String name) {
    return new CookieSpec(name);
  }

  public CookieSpec value(String value) {
    this.value = Objects.requireNonNull(value, "value");
    return this;
  }

  public CookieSpec domain(String domain) {
    this.domain = domain;
    return this;
  }

  public CookieSpec path(String path) {
    this.path = path;
    return this;
  }

  public CookieSpec secure(boolean secure) {
    this.secure = secure;
    return this;
  }

  public CookieSpec httpOnly(boolean httpOnly) {
    this.httpOnly = httpOnly;
    return this;
  }

  public CookieSpec sameSite(SameSite sameSite) {
    this.sameSite = sameSite;
    return this;
  }

  /** How long it lives; a session cookie unless set. */
  public CookieSpec maxAge(Duration maxAge) {
    this.maxAge = maxAge;
    return this;
  }

  ObjectNode toJson() {
    ObjectNode json = JsonNodeFactory.instance.objectNode().put("name", name);
    if (!value.isEmpty()) json.put("value", value);
    if (domain != null) json.put("domain", domain);
    if (path != null) json.put("path", path);
    if (secure) json.put("secure", true);
    if (httpOnly) json.put("httpOnly", true);
    if (sameSite != null) json.put("sameSite", sameSite.wire);
    if (maxAge != null) json.put("maxAge", maxAge.toSeconds());
    return json;
  }

  @Override
  public String toString() {
    return "CookieSpec[" + name + (domain != null ? ", domain=" + domain : "") + ", value=<redacted>]";
  }
}
