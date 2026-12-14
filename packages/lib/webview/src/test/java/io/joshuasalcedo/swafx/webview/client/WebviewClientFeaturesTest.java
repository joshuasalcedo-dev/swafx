package io.joshuasalcedo.swafx.webview.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import io.joshuasalcedo.swafx.webview.event.Closed;
import io.joshuasalcedo.swafx.webview.event.Resized;
import io.joshuasalcedo.swafx.webview.event.WebviewEvent;
import io.joshuasalcedo.swafx.webview.exception.WebviewConflictException;
import io.joshuasalcedo.swafx.webview.exception.WebviewForbiddenException;
import io.joshuasalcedo.swafx.webview.exception.WebviewNotImplementedException;
import io.joshuasalcedo.swafx.webview.exception.WebviewNotSupportedException;
import io.joshuasalcedo.swafx.webview.protocol.Frame;
import io.joshuasalcedo.swafx.webview.runtime.WebviewRuntime;
import io.joshuasalcedo.swafx.webview.support.Eventually;
import io.joshuasalcedo.swafx.webview.support.FakeNative;
import io.joshuasalcedo.swafx.webview.support.Payloads;

/**
 * The feature subjects (PROTOCOL.md, features {@code window}, {@code devtools}, {@code
 * cookie-store}, {@code dialog}, {@code navigation}): every payload Java sends is one {@code
 * payloads.json} lists as valid for its subject, and every reply example decodes.
 */
class WebviewClientFeaturesTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(5);

  private final FakeNative fake = new FakeNative();
  private WebviewRuntime runtime;
  private WebviewClient client;

  @BeforeEach
  void start() {
    fake.otherwise(frame -> FakeNative.ok(""));
    runtime = new WebviewRuntime(() -> fake, TIMEOUT);
    runtime.start();
    client = new WebviewClient(runtime.channel(), TIMEOUT);
  }

  @AfterEach
  void stop() throws Exception {
    runtime.close();
    runtime.whenStopped().handle((code, e) -> code).get(10, TimeUnit.SECONDS);
  }

  /** The frame Java sent last, checked against the fixtures' valid payloads for its subject. */
  private Frame sentAndValid(String fixtureSubject) {
    Frame sent = fake.received.getLast();
    assertThat(sent.subject()).isEqualTo(fixtureSubject);
    assertThat(Payloads.isValid(fixtureSubject, sent.payload()))
        .as("%s sent %s, which payloads.json does not list as valid", fixtureSubject, new String(sent.payload()))
        .isTrue();
    return sent;
  }

  @Test
  void windowOptionsOfTheFeaturesAreFixturePayloads() {
    fake.on("app.open", frame -> FakeNative.ok("{\"view\":\"wv-1\"}"));
    client.open(WindowOptions.create().minSize(400, 300).maximized(true).fullscreen(false).alwaysOnTop(true)
        .confirmClose(true).theme(Theme.DARK).fileDrop(true).position(10, 20));
    sentAndValid("app.open");
    client.open(WindowOptions.create().userAgent("swaswa-test").newWindows(WindowOptions.NewWindows.BROWSER).downloads(true));
    sentAndValid("app.open");
    client.open(WindowOptions.create().newWindows(WindowOptions.NewWindows.JAVA));
    sentAndValid("app.open");
  }

  @Test
  void windowSubjectsSendFixturePayloads() {
    client.state("wv-1", StateChange.create().minimized(true));
    sentAndValid("view.wv-1.state");
    client.state("wv-1", StateChange.create().maximized(false).fullscreen(true).alwaysOnTop(true).resizable(false));
    sentAndValid("view.wv-1.state");
    client.minSize("wv-1", 400, 300);
    sentAndValid("view.wv-1.min-size");
    client.minSize("wv-1", 0, 0);
    sentAndValid("view.wv-1.min-size");
    client.theme("wv-1", Theme.DARK);
    assertThat(sentAndValid("view.wv-1.theme").header("Content-Type")).isEqualTo("text/plain");
    client.warm(null);
    sentAndValid("app.warm");
  }

  @Test
  void windowRepliesAreTyped() {
    fake.on("view.wv-1.geometry", frame -> FakeNative.ok(Payloads.reply("view.wv-1.geometry").toString()));
    fake.on("view.wv-1.monitors", frame -> FakeNative.ok(Payloads.reply("view.wv-1.monitors").toString()));
    fake.on("view.wv-1.handle", frame -> FakeNative.ok(Payloads.reply("view.wv-1.handle").toString()));
    assertThat(client.geometry("wv-1")).isEqualTo(new Geometry(10, 20, 800, 600, 1.25, false, false, false, true, true));
    sentAndValid("view.wv-1.geometry");
    List<Monitor> monitors = client.monitors("wv-1");
    assertThat(monitors).singleElement().satisfies(m -> {
      assertThat(m.primary()).isTrue();
      assertThat(m.width()).isEqualTo(1920);
    });
    assertThat(client.handle("wv-1")).isEqualTo(new NativeHandle("hwnd", 132456));
  }

  @Test
  void devtoolsAndCookieStoreSendFixturePayloads() {
    fake.on("view.wv-1.devtools", frame -> FakeNative.ok(Payloads.reply("view.wv-1.devtools").toString()));
    assertThat(client.devtools("wv-1", true)).isEmpty(); // Windows cannot tell
    sentAndValid("view.wv-1.devtools");
    client.devtools("wv-1", null);
    sentAndValid("view.wv-1.devtools");
    fake.on("view.wv-1.devtools", frame -> FakeNative.ok("{\"open\":true}"));
    assertThat(client.devtools("wv-1", null)).contains(true);

    client.setCookie("wv-1", CookieSpec.named("sid"));
    sentAndValid("view.wv-1.cookies.set");
    client.setCookie("wv-1", CookieSpec.named("sid").value("made-up").domain("example.com").path("/").secure(true)
        .httpOnly(true).sameSite(CookieSpec.SameSite.LAX).maxAge(Duration.ofHours(1)));
    sentAndValid("view.wv-1.cookies.set");
    client.deleteCookie("wv-1", CookieSpec.named("sid").domain("example.com").path("/"));
    sentAndValid("view.wv-1.cookies.delete");
    fake.on("view.wv-1.cookies.all", frame -> FakeNative.ok("[{\"name\":\"a\",\"value\":\"made-up\",\"domain\":\"x.org\",\"path\":\"/\",\"httpOnly\":false,\"secure\":true}]"));
    assertThat(client.allCookies("wv-1")).extracting(WebviewCookie::name).containsExactly("a");
    sentAndValid("view.wv-1.cookies.all");
    assertThat(CookieSpec.named("sid").value("made-up").toString()).doesNotContain("made-up");
  }

  @Test
  void dialogsSendFixturePayloadsAndTypeTheAnswer() {
    fake.on("app.dialog.file", frame -> FakeNative.ok(Payloads.reply("app.dialog.file").toString()));
    fake.on("app.dialog.message", frame -> FakeNative.ok(Payloads.reply("app.dialog.message").toString()));
    assertThat(client.openFile(FileDialog.create())).contains(Path.of("/abs/a.png"));
    sentAndValid("app.dialog.file");
    client.openFiles(FileDialog.create().title("Pick").filter("Images", "png", ".jpg"));
    sentAndValid("app.dialog.file");
    client.pickFolder(FileDialog.create());
    sentAndValid("app.dialog.file");
    assertThat(client.message(MessageDialog.of("", "Saved"))).isEqualTo(MessageDialog.Answer.YES);
    sentAndValid("app.dialog.message");
    client.message(MessageDialog.of("Delete?", "Delete it?").level(MessageDialog.Level.WARNING)
        .buttons(MessageDialog.Buttons.YES_NO).parent("wv-1"));
    sentAndValid("app.dialog.message");
    fake.on("app.dialog.file", frame -> FakeNative.ok("{\"paths\":[]}"));
    assertThat(client.saveFile(FileDialog.create())).isEmpty();
    assertThatThrownBy(() -> FileDialog.create().filter("none")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void navigationSubjectsSendFixturePayloads() {
    for (String action : List.of("reload", "back", "forward", "print", "clear-browsing-data")) {
      switch (action) {
        case "reload" -> client.reload("wv-1");
        case "back" -> client.back("wv-1");
        case "forward" -> client.forward("wv-1");
        case "print" -> client.print("wv-1");
        default -> client.clearBrowsingData("wv-1");
      }
      sentAndValid("view.wv-1." + action);
    }
    client.zoom("wv-1", 1.25);
    sentAndValid("view.wv-1.zoom");
    assertThatThrownBy(() -> client.zoom("wv-1", 0)).isInstanceOf(IllegalArgumentException.class);
    client.window("wv-1", WindowChange.create().borderColor(null));
    sentAndValid("view.wv-1.window");
    client.window("wv-1", WindowChange.create().attention(WindowChange.Attention.NONE));
    sentAndValid("view.wv-1.window");
    client.window("wv-1", WindowChange.create().decorations(false).borderColor(new int[] {255, 0, 0}).maxSize(1200, 900)
        .minimizable(false).maximizable(false).closable(true).skipTaskbar(true).allWorkspaces(false)
        .contentProtection(true).focusable(true).shadow(false).backgroundColor(0, 0, 0, 255)
        .attention(WindowChange.Attention.INFORMATIONAL));
    sentAndValid("view.wv-1.window");
    client.progress("wv-1", Progress.of(40));
    sentAndValid("view.wv-1.progress");
    client.progress("wv-1", Progress.indeterminate());
    sentAndValid("view.wv-1.progress");
    client.progress("wv-1", Progress.none());
    sentAndValid("view.wv-1.progress");
    assertThatThrownBy(() -> Progress.of(101)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void dockSubjectsSendFixturePayloadsAndTypeTheReplies() {
    fake.on("app.open", frame -> FakeNative.ok("{\"view\":\"wv-3\"}"));
    client.open(WindowOptions.create().parent("wv-1").position(10, 20).size(300, 200));
    sentAndValid("app.open");
    client.open(WindowOptions.create().owner("wv-1"));
    sentAndValid("app.open");
    client.open(WindowOptions.create().parentWindow(132456).position(0, 0).visible(false));
    sentAndValid("app.open");
    client.open(WindowOptions.create().transparent(true).backgroundColor(0, 0, 0, 0));
    sentAndValid("app.open");
    assertThatThrownBy(() -> WindowOptions.create().parentWindow(0)).isInstanceOf(IllegalArgumentException.class);

    client.place("wv-1", 0, 40, 800, 560);
    sentAndValid("view.wv-1.place");
    client.placePhysical("wv-1", 0, 50, 1000, 700);
    sentAndValid("view.wv-1.place");
    client.front("wv-1");
    sentAndValid("view.wv-1.front");
    client.floating("wv-1", true);
    sentAndValid("view.wv-1.floating");
    client.adopt("wv-1", "wv-2", 0, 0, 400, 300);
    sentAndValid("view.wv-1.adopt");
    client.detach("wv-1", "Torn off", 10, 10, 640, 480);
    sentAndValid("view.wv-1.detach");
    client.detachFollowingCursor("wv-1", "x", 640, 480);
    assertThat(fake.received.getLast().subject()).isEqualTo("view.wv-1.detach");
    client.setOwner("wv-1", 4242);
    sentAndValid("view.wv-1.set-owner");

    fake.on("app.cursor", frame -> FakeNative.ok(Payloads.reply("app.cursor").toString()));
    fake.on("app.window-at", frame -> FakeNative.ok(Payloads.reply("app.window-at").toString()));
    fake.on("view.wv-1.client", frame -> FakeNative.ok(Payloads.reply("view.wv-1.client").toString()));
    assertThat(client.cursor()).isEqualTo(new Cursor(800, 450, 1000, 562.5, 1.25));
    sentAndValid("app.cursor");
    assertThat(client.windowAt(100.5, -20, "wv-1")).contains("wv-2");
    sentAndValid("app.window-at");
    client.windowAt(100, 200, null);
    sentAndValid("app.window-at");
    ClientArea area = client.clientArea("wv-1");
    assertThat(area).isEqualTo(new ClientArea(108, 151, 1000, 700, 1.25));
    assertThat(area.logicalWidth()).isEqualTo(800);
    sentAndValid("view.wv-1.client");
    fake.on("app.window-at", frame -> FakeNative.ok("{\"view\":null}"));
    assertThat(client.windowAt(1, 1, null)).isEmpty();
  }

  @Test
  void newStatusesHaveTheirTypes() {
    fake.on("view.wv-1.geometry", frame -> FakeNative.error(403, "view 'wv-1' is an extension's window"));
    fake.on("view.wv-1.handle", frame -> FakeNative.error(501, "a window's native handle is given on Windows and macOS only"));
    fake.on("view.wv-1.zoom", frame -> FakeNative.error(404, "'view.wv-1.zoom' is not implemented in this port"));
    fake.on("acme.thing", frame -> FakeNative.error(409, "busy"));
    assertThatThrownBy(() -> client.geometry("wv-1")).isInstanceOf(WebviewForbiddenException.class);
    assertThatThrownBy(() -> client.handle("wv-1")).isInstanceOf(WebviewNotSupportedException.class);
    assertThatThrownBy(() -> client.zoom("wv-1", 2)).isInstanceOf(WebviewNotImplementedException.class);
    assertThatThrownBy(() -> runtime.channel().request("acme.thing", new byte[0], TIMEOUT).get().orThrow("acme.thing"))
        .isInstanceOf(WebviewConflictException.class);
  }

  @Test
  void eventsArriveAsRecordsForAllViewsOrOne() {
    List<WebviewEvent> all = new CopyOnWriteArrayList<>();
    List<Resized> one = new CopyOnWriteArrayList<>();
    client.on(WebviewEvent.class, all::add);
    View view = client.view("wv-1");
    view.onResized(one::add);
    fake.emit("view.wv-2.resized", "{\"width\":1.0,\"height\":2.0}");
    fake.emit("view.wv-1.resized", "{\"width\":3.0,\"height\":4.0}");
    fake.emit("view.wv-1.something-new", "{}");
    fake.emit(Frame.of("view.wv-1.closed"));
    Eventually.until(() -> all.size() == 3 && one.size() == 1, Duration.ofSeconds(5));
    assertThat(all).containsExactly(new Resized("wv-2", 1, 2), new Resized("wv-1", 3, 4), new Closed("wv-1"));
    assertThat(one).containsExactly(new Resized("wv-1", 3, 4));
  }

  @Test
  void aViewHandleIsStatelessAndDelegates() {
    View view = client.view("wv-7");
    assertThat(view).isEqualTo(client.view("wv-7")).hasToString("View[wv-7]");
    view.state(StateChange.create().minimized(true));
    assertThat(fake.received.getLast().subject()).isEqualTo("view.wv-7.state");
    view.zoom(1.5);
    assertThat(fake.received.getLast().subject()).isEqualTo("view.wv-7.zoom");
    view.close();
    assertThat(fake.received.getLast().subject()).isEqualTo("view.wv-7.close");
    assertThatThrownBy(() -> client.view("not a view")).isInstanceOf(IllegalArgumentException.class);
  }
}
