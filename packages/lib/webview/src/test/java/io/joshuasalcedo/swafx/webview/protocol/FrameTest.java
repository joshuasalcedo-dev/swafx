package io.joshuasalcedo.swafx.webview.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The frame codec against the conformance fixtures the Rust runtime runs (PROTOCOL.md §7), read
 * from {@code packages/crates/webview/protocol/fixtures} itself, not a copy.
 */
class FrameTest {

  /** Surefire runs in the module directory, packages/lib/webview. */
  private static final Path FIXTURES = Path.of("..", "..", "crates", "webview", "protocol", "fixtures");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  private static JsonNode fixture(String name) throws IOException {
    Path file = FIXTURES.resolve(name);
    assertThat(file).as("the shared fixtures, from the module directory").exists();
    return JSON.readTree(Files.readString(file));
  }

  private static byte[] bytes(JsonNode node, String text, String base64) {
    return node.has(text) ? node.get(text).asString().getBytes(StandardCharsets.UTF_8)
        : Base64.getDecoder().decode(node.get(base64).asString());
  }

  private static List<Frame.Header> pairs(JsonNode array) {
    List<Frame.Header> headers = new ArrayList<>();
    array.forEach(pair -> headers.add(new Frame.Header(pair.get(0).asString(), pair.get(1).asString())));
    return headers;
  }

  @Test
  void decodesEveryFixtureFrame() throws Exception {
    JsonNode cases = fixture("frames.json").get("decode");
    assertThat(cases.size()).isPositive();
    for (JsonNode c : cases) {
      String name = c.get("name").asString();
      Frame frame = Frame.decode(bytes(c, "frame", "frameBase64"));
      JsonNode expect = c.get("expect");
      assertThat(frame.subject()).as(name).isEqualTo(expect.get("subject").asString());
      assertThat(frame.headers()).as(name).isEqualTo(pairs(expect.get("headers")));
      assertThat(frame.payload()).as(name).isEqualTo(bytes(expect, "payload", "payloadBase64"));
    }
  }

  @Test
  void encodesEveryFixtureMessageExactlyAndRoundTrips() throws Exception {
    for (JsonNode c : fixture("frames.json").get("encode")) {
      String name = c.get("name").asString();
      Frame frame = new Frame(c.get("subject").asString(), pairs(c.get("headers")),
          c.get("payload").asString().getBytes(StandardCharsets.UTF_8));
      assertThat(new String(frame.encode(), StandardCharsets.UTF_8)).as(name).isEqualTo(c.get("frame").asString());
      assertThat(Frame.decode(frame.encode())).as(name + " round-trips").isEqualTo(frame);
    }
  }

  @Test
  void refusesEveryFixtureErrorWithItsKindInTheOrderOfSection12() throws Exception {
    JsonNode cases = fixture("frames.json").get("errors");
    assertThat(cases.size()).isPositive();
    for (JsonNode c : cases) {
      String name = c.get("name").asString();
      assertThatThrownBy(() -> Frame.decode(c.get("frame").asString().getBytes(StandardCharsets.UTF_8)))
          .as(name)
          .isInstanceOfSatisfying(FrameException.class, e -> assertThat(e.kind()).as(name).isEqualTo(c.get("error").asString()));
    }
  }

  @Test
  void subjectsMatchTheFixtures() throws Exception {
    JsonNode subjects = fixture("subjects.json");
    for (JsonNode subject : subjects.get("valid")) {
      assertThat(Frame.validSubject(subject.asString())).as(subject.asString()).isTrue();
    }
    for (JsonNode subject : subjects.get("invalid")) {
      assertThat(Frame.validSubject(subject.asString())).as(subject.asString()).isFalse();
    }
  }

  @Test
  void headerBlocksMatchTheFixtures() throws Exception {
    JsonNode blocks = fixture("headers.json");
    for (JsonNode c : blocks.get("valid")) {
      byte[] block = c.get("block").asString().getBytes(StandardCharsets.UTF_8);
      assertThat(Frame.headers(block)).as(c.toString()).isEqualTo(pairs(c.get("headers")));
    }
    for (JsonNode block : blocks.get("invalid")) {
      assertThatThrownBy(() -> Frame.headers(block.asString().getBytes(StandardCharsets.UTF_8)))
          .as(block.toString())
          .isInstanceOfSatisfying(FrameException.class, e -> assertThat(e.error()).isEqualTo(FrameError.BAD_HEADER));
    }
  }

  @Test
  void limitsAreDecidedFromTheLineBeforeTheRestIsRead() {
    // A payload just over 64 MiB, announced but not sent: refused as too large, not truncated.
    byte[] line = ("MSG app.list 2 " + (Frame.MAX_PAYLOAD + 1) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
    assertThatThrownBy(() -> Frame.decode(line))
        .isInstanceOfSatisfying(FrameException.class, e -> assertThat(e.error()).isEqualTo(FrameError.TOO_LARGE));
    byte[] headers = ("MSG app.list " + (Frame.MAX_HEADERS + 1) + " 0\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
    assertThatThrownBy(() -> Frame.decode(headers))
        .isInstanceOfSatisfying(FrameException.class, e -> assertThat(e.error()).isEqualTo(FrameError.TOO_LARGE));
  }

  @Test
  void toStringNeverShowsThePayloadAndHeadersAreCaseInsensitive() {
    Frame frame = Frame.of("_inbox.1").with("Status", "200")
        .withPayload("{\"value\":\"fake-cookie\"}".getBytes(StandardCharsets.UTF_8), "application/json");
    assertThat(frame.toString()).doesNotContain("fake-cookie").contains("_inbox.1");
    assertThat(frame.header("status")).isEqualTo("200");
    assertThat(frame.header("CONTENT-TYPE")).isEqualTo("application/json");
    assertThat(frame.header("Reply-To")).isNull();
  }
}
