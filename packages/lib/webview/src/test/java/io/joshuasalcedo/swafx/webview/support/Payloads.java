package io.joshuasalcedo.swafx.webview.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code packages/crates/webview/protocol/fixtures/payloads.json}, the shared per-subject cases
 * (PROTOCOL.md §7), read from the crate itself, not a copy.
 */
public final class Payloads {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  public static final Path FILE = Path.of("..", "..", "crates", "webview", "protocol", "fixtures", "payloads.json");

  /** Numbers compare by value: {@code 400} is {@code 400.0}. */
  private static final Comparator<JsonNode> NUMBERS_BY_VALUE = (a, b) -> {
    if (a.equals(b)) return 0;
    if (a.isNumber() && b.isNumber()) return Double.compare(a.asDouble(), b.asDouble());
    return 1;
  };

  private Payloads() {}

  public static JsonNode all() {
    try {
      return JSON.readTree(Files.readString(FILE));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Every valid payload the fixtures list for {@code subject} (any feature). */
  public static List<JsonNode> valid(String subject) {
    List<JsonNode> valid = new ArrayList<>();
    for (JsonNode request : all().path("requests")) {
      if (request.path("subject").asString().equals(subject)) request.path("valid").forEach(valid::add);
    }
    if (valid.isEmpty()) throw new AssertionError("payloads.json has no cases for " + subject);
    return valid;
  }

  /** The reply example of {@code subject}. */
  public static JsonNode reply(String subject) {
    for (JsonNode reply : all().path("replies")) {
      if (reply.path("subject").asString().equals(subject)) return reply.path("example");
    }
    throw new AssertionError("payloads.json has no reply example for " + subject);
  }

  /** Whether {@code sent} (the bytes Java sent) is one of the fixtures' valid payloads for {@code subject}. */
  public static boolean isValid(String subject, byte[] sent) {
    for (JsonNode valid : valid(subject)) {
      if (valid.isNull() && sent.length == 0) return true;
      if (valid.isString() && valid.asString().equals(new String(sent, StandardCharsets.UTF_8))) return true;
      if (valid.isContainer() && sent.length > 0 && valid.equals(NUMBERS_BY_VALUE, JSON.readTree(sent))) return true;
    }
    return false;
  }
}
