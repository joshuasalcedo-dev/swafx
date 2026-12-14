package io.joshuasalcedo.swafx.webview.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.joshuasalcedo.swafx.webview.exception.WebviewBadRequestException;
import io.joshuasalcedo.swafx.webview.exception.WebviewNativeFailureException;
import io.joshuasalcedo.swafx.webview.exception.WebviewNotFoundException;
import io.joshuasalcedo.swafx.webview.exception.WebviewNotImplementedException;
import io.joshuasalcedo.swafx.webview.exception.WebviewPayloadTooLargeException;
import io.joshuasalcedo.swafx.webview.exception.WebviewReplyException;
import io.joshuasalcedo.swafx.webview.exception.WebviewStoppingException;
import io.joshuasalcedo.swafx.webview.exception.WebviewTimeoutException;
import io.joshuasalcedo.swafx.webview.protocol.Frame;
import io.joshuasalcedo.swafx.webview.runtime.Reply;
import io.joshuasalcedo.swafx.webview.runtime.WebviewRuntime;
import io.joshuasalcedo.swafx.webview.support.Eventually;
import io.joshuasalcedo.swafx.webview.support.FakeNative;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The typed client over a real runtime and a fake native side that keeps windows the way the Rust
 * runtime does: ids {@code wv-<n>}, {@code view.<view>.closed} on close, 404 for unknown views, and
 * the §4 error texts.
 */
class WebviewClientTest {

  private static final JsonMapper JSON = JsonMapper.builder().build();
  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  private final FakeNative fake = new FakeNative();
  private final Map<String, String> views = new ConcurrentHashMap<>(); // view -> title
  private final AtomicInteger next = new AtomicInteger();
  private WebviewRuntime runtime;
  private WebviewClient client;

  @BeforeEach
  void start() {
    fake.on("app.open", frame -> {
      JsonNode options = JSON.readTree(frame.payload());
      String view = "wv-" + next.incrementAndGet();
      views.put(view, options.path("title").asString("WebView"));
      return FakeNative.ok("{\"view\":\"" + view + "\"}");
    });
    fake.on("app.list", frame -> FakeNative.ok(views.entrySet().stream()
        .map(v -> "{\"view\":\"" + v.getKey() + "\",\"title\":\"" + v.getValue()
            + "\",\"url\":\"about:blank\",\"dataDirectory\":null}")
        .reduce((a, b) -> a + "," + b).map(s -> "[" + s + "]").orElse("[]")));
    fake.otherwise(frame -> {
      String[] tokens = frame.subject().split("\\.");
      if (tokens.length < 3 || !tokens[0].equals("view")) return FakeNative.error(404, "no subject '" + frame.subject() + "'");
      String view = tokens[1];
      if (!views.containsKey(view)) return FakeNative.error(404, "no view '" + view + "'");
      return switch (tokens[2]) {
        case "close" -> {
          views.remove(view);
          fake.emit(Frame.of("view." + view + ".closed"));
          yield FakeNative.ok("");
        }
        case "eval" -> {
          String script = new String(frame.payload(), StandardCharsets.UTF_8);
          yield script.equals("1+1") ? FakeNative.ok("2") : script.equals("undefined") ? FakeNative.ok("") : FakeNative.ok("{\"a\":[1,true]}");
        }
        case "cookies" -> FakeNative.ok("[{\"name\":\"sid\",\"value\":\"fake-secret\",\"domain\":\".example.com\","
            + "\"path\":\"/\",\"httpOnly\":true,\"secure\":true}]");
        case "size" -> JSON.readTree(frame.payload()).has("height") ? FakeNative.ok("")
            : FakeNative.error(400, "invalid payload: missing field `height`");
        case "capture" -> FakeNative.error(404, "'" + frame.subject() + "' is not implemented in this port");
        default -> FakeNative.ok("");
      };
    });
    runtime = new WebviewRuntime(() -> fake, TIMEOUT);
    runtime.start();
    client = new WebviewClient(runtime.channel(), TIMEOUT);
  }

  @AfterEach
  void stop() throws Exception {
    runtime.close();
    runtime.whenStopped().handle((code, e) -> code).get(10, TimeUnit.SECONDS);
  }

  private JsonNode sentJson(String subject) {
    return JSON.readTree(sent(subject).payload());
  }

  private Frame sent(String subject) {
    return fake.received.stream().filter(f -> f.subject().equals(subject)).reduce((a, b) -> b).orElseThrow();
  }

  // ---- app.* ----

  @Test
  void openSendsOnlyTheOptionsSetAndReturnsTheViewId() {
    Path profile = Path.of(System.getProperty("java.io.tmpdir"), "swaswa-webview-test-profile").toAbsolutePath();
    String view = client.open(WindowOptions.url("https://example.com/").title("Example").size(640, 480)
        .visible(false).decorations(false).devtools(true).resizable(false).initializationScript("window.x = 1")
        .dataDirectory(profile).ownerWindow(42).icon(new byte[] {1, 2, 3}));

    assertThat(view).isEqualTo("wv-1");
    JsonNode options = sentJson("app.open");
    assertThat(options.propertyNames()).containsExactlyInAnyOrder("url", "title", "width", "height", "headless",
        "decorations", "devtools", "resizable", "initializationScript", "dataDirectory", "ownerWindow", "icon");
    assertThat(options.path("headless").asBoolean()).as("visible(false) is §5.1 headless").isTrue();
    assertThat(options.path("width").asDouble()).isEqualTo(640.0);
    assertThat(options.path("dataDirectory").asString()).isEqualTo(profile.toString());
    assertThat(options.path("icon").asString()).isEqualTo("AQID");
    assertThat(sent("app.open").header("Content-Type")).isEqualTo("application/json");

    client.open(WindowOptions.html("<p>hi</p>"));
    assertThat(sentJson("app.open").propertyNames()).containsExactly("html");
  }

  @Test
  void windowOptionsRefuseWhatTheNativeSideWouldAndHideWhatIsPrivate() {
    assertThatThrownBy(() -> WindowOptions.create().dataDirectory(Path.of("relative")))
        .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("absolute");
    assertThatThrownBy(() -> WindowOptions.create().icon(new byte[WindowOptions.MAX_ICON_BYTES + 1]))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> WindowOptions.create().size(0, 10)).isInstanceOf(IllegalArgumentException.class);
    Path profile = Path.of(System.getProperty("java.io.tmpdir"), "private-profile").toAbsolutePath();
    String text = WindowOptions.html("<b>secret page</b>").dataDirectory(profile).initializationScript("token()").toString();
    assertThat(text).doesNotContain("secret page", "private-profile", "token()");
  }

  @Test
  void listReturnsEveryViewAndQuitStopsTheLoop() throws Exception {
    client.open(WindowOptions.create().title("one"));
    client.open(WindowOptions.create().title("two"));
    assertThat(client.list()).extracting(ViewInfo::view, ViewInfo::title)
        .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("wv-1", "one"), org.assertj.core.groups.Tuple.tuple("wv-2", "two"));
    assertThat(client.list().getFirst().dataDirectory()).isNull();

    client.quit();
    assertThat(runtime.whenStopped().get(5, TimeUnit.SECONDS)).isZero();
  }

  // ---- view.<view>.* ----

  @Test
  void viewCommandsGoToTheirSubjectsWithTheirContentTypes() {
    String view = client.open(WindowOptions.create());
    client.navigate(view, "https://example.com/");
    client.loadHtml(view, "<p>x</p>");
    client.title(view, "Title");
    client.size(view, 800, 600);
    client.position(view, 10, 20);
    client.bounds(view, 0, 0, 1024, 768);
    client.show(view);
    client.hide(view);
    client.focus(view);

    assertThat(fake.subjects()).containsSubsequence("view.wv-1.navigate", "view.wv-1.load-html", "view.wv-1.title",
        "view.wv-1.size", "view.wv-1.position", "view.wv-1.bounds", "view.wv-1.show", "view.wv-1.hide", "view.wv-1.focus");
    assertThat(sent("view.wv-1.navigate").header("Content-Type")).isEqualTo("text/plain");
    assertThat(new String(sent("view.wv-1.navigate").payload(), StandardCharsets.UTF_8)).isEqualTo("https://example.com/");
    assertThat(sent("view.wv-1.load-html").header("Content-Type")).isEqualTo("text/html");
    assertThat(sentJson("view.wv-1.size").toString()).isEqualTo("{\"width\":800.0,\"height\":600.0}");
    assertThat(sentJson("view.wv-1.position").toString()).isEqualTo("{\"x\":10.0,\"y\":20.0}");
    assertThat(sentJson("view.wv-1.bounds").toString()).isEqualTo("{\"x\":0,\"y\":0,\"width\":1024,\"height\":768}");
    assertThat(sent("view.wv-1.show").payload()).isEmpty();
  }

  @Test
  void evalReturnsTheValueAsJson() {
    String view = client.open(WindowOptions.create());
    assertThat(client.eval(view, "1+1").asInt()).isEqualTo(2);
    assertThat(client.eval(view, "undefined").isNull()).isTrue();
    assertThat(client.eval(view, "({a:[1,true]})").path("a").get(1).asBoolean()).isTrue();
    assertThat(sent("view.wv-1.eval").header("Content-Type")).isEqualTo("text/javascript");
  }

  @Test
  void cookiesAreTypedAndTheirValuesNeverPrinted() {
    String view = client.open(WindowOptions.create());
    List<WebviewCookie> cookies = client.cookies(view, "https://example.com/");
    assertThat(cookies).containsExactly(new WebviewCookie("sid", "fake-secret", ".example.com", "/", true, true));
    assertThat(cookies.toString()).doesNotContain("fake-secret").contains("sid");
  }

  @Test
  void aViewIdIsOneSubjectToken() {
    assertThatThrownBy(() -> client.show("wv-1.close")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> client.show("")).isInstanceOf(IllegalArgumentException.class);
  }

  // ---- events ----

  @Test
  void closeIsFollowedByViewClosed() {
    List<String> closed = new CopyOnWriteArrayList<>();
    client.onViewClosed(closed::add);
    String view = client.open(WindowOptions.create());
    client.close(view);
    Eventually.until(() -> closed.size() == 1, TIMEOUT);
    assertThat(closed).containsExactly("wv-1");
    assertThat(client.list()).isEmpty();
  }

  @Test
  void nativeLogRecordsAreTyped() {
    List<NativeLogRecord> records = new CopyOnWriteArrayList<>();
    client.onLog(records::add);
    fake.emit("app.log", "{\"level\":\"warn\",\"target\":\"wry::webview\",\"message\":\"careful\"}");
    Eventually.until(() -> records.size() == 1, TIMEOUT);
    assertThat(records).containsExactly(new NativeLogRecord("warn", "wry::webview", "careful"));
  }

  // ---- §4 errors ----

  @Test
  void errorRepliesBecomeTypedExceptionsWithStatusAndTheNativeText() {
    assertThatThrownBy(() -> client.show("wv-9"))
        .isInstanceOfSatisfying(WebviewNotFoundException.class, e -> {
          assertThat(e.status()).isEqualTo(404);
          assertThat(e.subject()).isEqualTo("view.wv-9.show");
          assertThat(e.nativeMessage()).isEqualTo("no view 'wv-9'");
        })
        .hasMessage("view.wv-9.show failed (404): no view 'wv-9'");
    String view = client.open(WindowOptions.create());
    fake.on("view." + view + ".size", frame -> FakeNative.error(400, "invalid payload: missing field `height`"));
    assertThatThrownBy(() -> client.size(view, 1, 2)).isInstanceOf(WebviewBadRequestException.class)
        .hasMessageContaining("missing field `height`");
  }

  @Test
  void aSubjectThisPortLeavesOutIsItsOwnType() throws Exception {
    String view = client.open(WindowOptions.create());
    Reply reply = runtime.channel().request("view." + view + ".capture", "{}".getBytes(StandardCharsets.UTF_8), TIMEOUT)
        .get(5, TimeUnit.SECONDS);
    assertThatThrownBy(() -> reply.orThrow("view." + view + ".capture"))
        .isInstanceOf(WebviewNotImplementedException.class)
        .isNotInstanceOf(WebviewNotFoundException.class)
        .hasMessageContaining("is not implemented in this port");
  }

  @Test
  void everySection4StatusHasItsType() {
    assertThat(error(400, "bad")).isInstanceOf(WebviewBadRequestException.class);
    assertThat(error(404, "no subject 'x'")).isInstanceOf(WebviewNotFoundException.class);
    assertThat(error(404, "'app.play' is not implemented in this port")).isInstanceOf(WebviewNotImplementedException.class);
    assertThat(error(413, "too large")).isInstanceOf(WebviewPayloadTooLargeException.class);
    assertThat(error(500, "webview refused")).isInstanceOf(WebviewNativeFailureException.class);
    assertThat(error(503, "stopping")).isInstanceOf(WebviewStoppingException.class);
    assertThat(error(403, "an extension's window")).isInstanceOf(io.joshuasalcedo.swafx.webview.exception.WebviewForbiddenException.class);
    assertThat(error(409, "busy")).isInstanceOf(io.joshuasalcedo.swafx.webview.exception.WebviewConflictException.class);
    assertThat(error(501, "not here")).isInstanceOf(io.joshuasalcedo.swafx.webview.exception.WebviewNotSupportedException.class);
    WebviewReplyException other = error(418, "a teapot");
    assertThat(other.getClass()).isEqualTo(WebviewReplyException.class);
    assertThat(other.status()).isEqualTo(418);
    // A body that is not text/plain is never put in a message: it may be a payload with credentials.
    WebviewReplyException json = WebviewReplyException.of("x.y",
        new Reply(500, "application/json", "{\"sess\":\"fake-sess\"}".getBytes(StandardCharsets.UTF_8)));
    assertThat(json.getMessage()).doesNotContain("fake-sess").isEqualTo("x.y failed (500)");
  }

  @Test
  void noReplyInTimeIsATimeout() {
    fake.on("app.list", frame -> null);
    WebviewClient impatient = new WebviewClient(runtime.channel(), Duration.ofMillis(100));
    assertThatThrownBy(impatient::list).isInstanceOf(WebviewTimeoutException.class).hasMessageContaining("app.list");
  }

  private static WebviewReplyException error(int status, String text) {
    return WebviewReplyException.of("x.y", FakeNative.error(status, text));
  }
}
