package io.joshuasalcedo.swafx.webview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import io.joshuasalcedo.swafx.webview.client.CookieSpec;
import io.joshuasalcedo.swafx.webview.client.Geometry;
import io.joshuasalcedo.swafx.webview.client.Progress;
import io.joshuasalcedo.swafx.webview.client.StateChange;
import io.joshuasalcedo.swafx.webview.client.Theme;
import io.joshuasalcedo.swafx.webview.client.View;
import io.joshuasalcedo.swafx.webview.client.ViewInfo;
import io.joshuasalcedo.swafx.webview.client.WindowChange;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import io.joshuasalcedo.swafx.webview.client.WebviewCookie;
import io.joshuasalcedo.swafx.webview.client.WindowOptions;
import io.joshuasalcedo.swafx.webview.event.CloseRequested;
import io.joshuasalcedo.swafx.webview.event.Moved;
import io.joshuasalcedo.swafx.webview.event.NewWindowRequested;
import io.joshuasalcedo.swafx.webview.event.PageLoad;
import io.joshuasalcedo.swafx.webview.event.Resized;
import io.joshuasalcedo.swafx.webview.event.TitleChanged;
import io.joshuasalcedo.swafx.webview.event.ViewReparented;
import io.joshuasalcedo.swafx.webview.event.WebviewEvent;
import io.joshuasalcedo.swafx.webview.event.WindowState;
import io.joshuasalcedo.swafx.webview.runtime.WebviewRuntime;

/**
 * Real windows, on the real native library: opt in with the library file, e.g. the generic one
 *
 * <pre>
 * cargo build -p swaswa-webview-dylib
 * mvn -pl :swaswa-webview -am test -Dtest=WebviewNativeSmokeTest -Dsurefire.failIfNoSpecifiedTests=false "-Dswaswa.webview.library.path=$PWD\rust-target\debug\swaswa_webview.dll"
 * </pre>
 *
 * One loop for the class (a process runs one): a hidden window first, then (generic library only)
 * a visible window that goes through every feature, then a plain visible one, then {@code app.quit}
 * and the loop stops. No network: pages are given as HTML; cookies are set for a made-up site.
 */
@EnabledIfSystemProperty(named = "swaswa.webview.library.path", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class WebviewNativeSmokeTest {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private WebviewRuntime runtime;
  private WebviewClient client;
  private Path profiles;
  private final BlockingQueue<String> closed = new LinkedBlockingQueue<>();
  private final List<WebviewEvent> events = new java.util.concurrent.CopyOnWriteArrayList<>();
  private boolean features;

  @BeforeAll
  void startTheRealLoop() throws Exception {
    Path library = Path.of(System.getProperty("swaswa.webview.library.path"));
    runtime = WebviewRuntime.forLibrary(null, library, TIMEOUT);
    assertThat(runtime.version()).as("wv_version").isEqualTo("0.1.0");
    runtime.start(); // returns after app.ready with Protocol: 1
    assertThat(runtime.isRunning()).isTrue();
    client = new WebviewClient(runtime.channel(), TIMEOUT);
    client.onViewClosed(closed::add);
    client.on(WebviewEvent.class, events::add);
    features = library.getFileName().toString().contains("swaswa_webview");
    profiles = Files.createTempDirectory("swaswa-webview-smoke");
  }

  @AfterAll
  void stop() {
    if (runtime != null) runtime.close();
  }

  /**
   * An event of kind {@code type} that {@code matches}, among those since the last {@code
   * events.clear()}, waiting up to 10 s for it.
   */
  private <T extends WebviewEvent> T awaitEvent(Class<T> type, Predicate<T> matches) throws InterruptedException {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (System.nanoTime() < end) {
      for (WebviewEvent event : events) {
        if (type.isInstance(event) && matches.test(type.cast(event))) return type.cast(event);
      }
      Thread.sleep(50);
    }
    throw new AssertionError("no " + type.getSimpleName() + " came; got " + events);
  }

  @Test
  @Order(1)
  void aHiddenWindowOpensAndCloses() throws Exception {
    String view = client.open(WindowOptions.html("<p>hidden</p>").title("swaswa-webview hidden").visible(false)
        .dataDirectory(profiles.resolve("hidden")));
    assertThat(client.list()).extracting(ViewInfo::view).containsExactly(view);
    assertThat(client.eval(view, "1+1").asInt()).isEqualTo(2);

    client.close(view);
    assertThat(closed.poll(10, TimeUnit.SECONDS)).isEqualTo(view);
    assertThat(client.list()).isEmpty();
  }

  @Test
  @Order(2)
  void theGenericLibrarysFeaturesWorkOnARealWindow() throws Throwable {
    assumeTrue(features, "only swaswa_webview has the features");
    client.warm(null); // a window is open already or not: 200 either way
    events.clear();
    View view = client.view(client.open(WindowOptions.html(
            "<!doctype html><html><head><title>features</title></head><body><p>features</p></body></html>")
        .title("swaswa-webview features").size(640, 480).minSize(320, 240).position(120, 120).theme(Theme.DARK)
        .confirmClose(true).fileDrop(true).devtools(true).newWindows(WindowOptions.NewWindows.JAVA).downloads(false)
        .dataDirectory(profiles.resolve("features"))));
    awaitEvent(PageLoad.class, e -> e.view().equals(view.id()) && e.state() == PageLoad.State.FINISHED);
    awaitEvent(TitleChanged.class, e -> e.title().equals("features"));

    Geometry geometry = view.geometry();
    assertThat(geometry.width()).isEqualTo(640, org.assertj.core.data.Offset.offset(1.0));
    assertThat(geometry.visible()).isTrue();
    assertThat(view.monitors()).isNotEmpty().anyMatch(m -> m.current());
    var handle = view.handle();
    assertThat(handle.kind()).isEqualTo("hwnd");
    assertThat(handle.handle()).isNotZero();

    events.clear();
    view.size(800, 600);
    awaitEvent(Resized.class, e -> Math.abs(e.width() - 800) < 1 && Math.abs(e.height() - 600) < 1);
    view.position(200, 150);
    awaitEvent(Moved.class, e -> Math.abs(e.x() - 200) < 1);
    view.state(StateChange.create().maximized(true));
    awaitEvent(WindowState.class, WindowState::maximized);
    view.state(StateChange.create().maximized(false).alwaysOnTop(false));
    awaitEvent(WindowState.class, WindowState::restored);
    view.minSize(0, 0);
    view.theme(Theme.LIGHT);
    view.focus();

    assertThat(view.devtools(null)).isEmpty(); // WebView2 cannot tell
    view.setCookie(CookieSpec.named("smoke").value("made-up").domain("example.com"));
    assertThat(view.allCookies()).anyMatch(c -> c.name().equals("smoke"));
    view.deleteCookie(CookieSpec.named("smoke").domain("example.com"));
    assertThat(view.allCookies()).noneMatch(c -> c.name().equals("smoke"));

    view.zoom(1.25);
    view.window(WindowChange.create().attention(WindowChange.Attention.NONE).maxSize(0, 0));
    view.progress(Progress.of(50));
    view.progress(Progress.none());
    events.clear();
    view.eval("window.open('https://example.com/popup?token=made-up'); 1");
    assertThat(awaitEvent(NewWindowRequested.class, e -> true).url()).startsWith("https://example.com/popup");
    events.clear();
    view.reload();
    awaitEvent(PageLoad.class, e -> e.state() == PageLoad.State.FINISHED);

    // What swaswa-fx does over a JavaFX stage: a hidden, undecorated, fixed-size window owned by
    // another window (here this one), placed in physical pixels, then shown without taking the focus.
    long foregroundBefore = Win32.foreground();
    String owned = client.open(WindowOptions.html("<p>owned</p>").title("swaswa-webview owned").size(300, 200)
        .ownerWindow(handle.handle()).decorations(false).resizable(false).visible(false));
    assertNoFocusTaken("opening an owned window", foregroundBefore);
    client.bounds(owned, 300, 300, 400, 250);
    client.show(owned);
    assertNoFocusTaken("showing an owned window", foregroundBefore);
    assertThat(client.eval(owned, "1+1").asInt()).isEqualTo(2);
    assertThat(client.geometry(owned).visible()).isTrue();
    client.close(owned);
    assertThat(closed.poll(10, TimeUnit.SECONDS)).isEqualTo(owned);

    // The close button asks (confirmClose): WM_CLOSE as the button sends it.
    events.clear();
    postClose(handle.handle());
    awaitEvent(CloseRequested.class, e -> e.view().equals(view.id()));
    assertThat(client.list()).extracting(ViewInfo::view).contains(view.id());
    view.close();
    assertThat(closed.poll(10, TimeUnit.SECONDS)).isEqualTo(view.id());
  }

  /** Posts WM_CLOSE to {@code hwnd}, as a window's close button does. */
  private static void postClose(long hwnd) throws Throwable {
    MethodHandle post = Linker.nativeLinker().downcallHandle(
        SymbolLookup.libraryLookup("user32", Arena.global()).find("PostMessageW").orElseThrow(),
        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG,
            ValueLayout.JAVA_LONG));
    int posted = (int) post.invokeExact(MemorySegment.ofAddress(hwnd), 0x0010, 0L, 0L);
    assertThat(posted).as("PostMessageW").isNotZero();
  }

  /**
   * What swaswa-fx does, with the owner as JavaFX has it: a window of another thread (the FX
   * thread), which at times does not pump its messages (busy). Nothing the loop does for the owned
   * window may wait on that thread: open, bounds, show and eval all answer while it is blocked, and
   * the foreground stays where it was.
   */
  @Test
  @Order(3)
  void anOwnedWindowOverABusyOwnerOnAnotherThreadNeverWaitsForItNorTakesTheFocus() throws Throwable {
    try (Win32.OwnerThread owner = Win32.OwnerThread.start("swaswa-webview smoke owner")) {
      owner.awaitIdle(); // its own creation (shown, perhaps activated) settles first
      // The control: the same open while the owner's thread pumps.
      long idleStart = System.nanoTime();
      String control = client.open(WindowOptions.html("<p>control</p>").title("swaswa-webview owned (control)")
          .size(300, 200).ownerWindow(owner.hwnd()).decorations(false).resizable(false).visible(false));
      long idleMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - idleStart);
      client.close(control);
      assertThat(closed.poll(10, TimeUnit.SECONDS)).isEqualTo(control);
      System.out.println("smoke: owned open with the owner idle took " + idleMs + " ms");
      owner.awaitIdle();
      long before = Win32.foreground();
      // Blocked far longer than any of the calls below takes: one that waited on the owner's
      // thread would answer only once it pumps again.
      owner.busyFor(Duration.ofSeconds(12));
      long started = System.nanoTime();
      String owned = timed("open", () -> client.open(WindowOptions.html("<p>owned by another thread</p>")
          .title("swaswa-webview owned (cross-thread)").size(300, 200).ownerWindow(owner.hwnd()).decorations(false)
          .resizable(false).visible(false)));
      assertNoFocusTaken("open", before);
      timed("bounds", () -> {
        client.bounds(owned, 320, 320, 400, 250);
        return null;
      });
      timed("show", () -> {
        client.show(owned);
        return null;
      });
      assertNoFocusTaken("show", before);
      assertThat(timed("eval", () -> client.eval(owned, "1+1")).asInt()).isEqualTo(2);
      assertThat(owner.isBusy()).as("all of it answered while the owner's thread was blocked (%d ms)",
          TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isTrue();

      // Hidden and shown again, then a second owned window closed, all while the owner is blocked
      // (fx hides and closes views while the FX thread may be busy, e.g. closing the stage).
      timed("hide", () -> {
        client.hide(owned);
        return null;
      });
      timed("show again", () -> {
        client.show(owned);
        return null;
      });
      String second = timed("open a second", () -> client.open(WindowOptions.html("<p>second</p>")
          .title("swaswa-webview owned (second)").size(200, 100).ownerWindow(owner.hwnd()).decorations(false)
          .resizable(false).visible(false)));
      timed("show the second", () -> {
        client.show(second);
        return null;
      });
      timed("close the second", () -> {
        client.close(second);
        return null;
      });
      assertThat(closed.poll(10, TimeUnit.SECONDS)).isEqualTo(second);
      assertNoFocusTaken("hide, show and close", before);
      assertThat(owner.isBusy()).as("the owner's thread was still blocked").isTrue();

      owner.awaitIdle();
      assertThat(Win32.isVisible(Win32.findWindow("swaswa-webview owned (cross-thread)"))).as("shown").isTrue();
      assertNoFocusTaken("the owner pumping again", before);
      assertThat(Win32.foreground()).as("never the owned window")
          .isNotEqualTo(Win32.findWindow("swaswa-webview owned (cross-thread)"));
      client.close(owned);
      assertThat(closed.poll(10, TimeUnit.SECONDS)).isEqualTo(owned);
    }
  }

  /** {@code call}'s result, and how long it took (WebView2's creation alone varies from 0.3 to 2.5 s). */
  private static <T> T timed(String what, java.util.concurrent.Callable<T> call) throws Exception {
    long start = System.nanoTime();
    T result = call.call();
    long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    System.out.println("smoke: " + what + " with the owner blocked took " + ms + " ms");
    assertThat(ms).as("%s took %d ms", what, ms).isLessThan(8000);
    return result;
  }

  /**
   * The foreground is where it was, or another program took it (the user, a notification): never a
   * window of this process that was not it.
   */
  private static void assertNoFocusTaken(String after, long before) throws Throwable {
    long now = Win32.foreground();
    if (now != before) {
      assertThat(Win32.ofThisProcess(now)).as("after %s the foreground is %s, not %d", after, Win32.describe(now), before)
          .isFalse();
    }
  }

  /**
   * swaswa-fx's CHILD mode: a view embedded by handle in a window of another thread (the FX thread's stage), which
   * is blocked meanwhile. Nothing waits on that thread, nothing takes the focus, the view sits where it is placed
   * (logical and physical pixels, from the parent's client area), and it closes when the parent window is destroyed.
   */
  @Test
  @Order(4)
  void aViewEmbeddedInABusyForeignWindowNeverWaitsForItAndClosesWithIt() throws Throwable {
    assumeTrue(features, "only swaswa_webview has dock");
    Win32.OwnerThread parent = Win32.OwnerThread.start("swaswa-webview smoke parent");
    try {
      parent.awaitIdle();
      long before = Win32.foreground();
      double scale = Win32.scale(parent.hwnd());
      parent.busyFor(Duration.ofSeconds(12));
      String child = timed("embed", () -> client.open(WindowOptions.html("<p>embedded</p>").parentWindow(parent.hwnd())
          .position(20, 30).size(300, 200).visible(false)));
      assertNoFocusTaken("embedding", before);
      long container = Win32.child(parent.hwnd(), "SwaswaWebviewHost");
      assertThat(container).as("a container of ours in the parent").isNotZero();
      assertThat(Win32.isVisible(container)).as("made hidden").isFalse();
      assertThat(Win32.rectIn(container, parent.hwnd())).containsExactly((int) Math.round(20 * scale),
          (int) Math.round(30 * scale), (int) Math.round(300 * scale), (int) Math.round(200 * scale));

      timed("place", () -> {
        client.place(child, 40, 50, 320, 240);
        return null;
      });
      assertThat(Win32.rectIn(container, parent.hwnd())).containsExactly((int) Math.round(40 * scale),
          (int) Math.round(50 * scale), (int) Math.round(320 * scale), (int) Math.round(240 * scale));
      timed("place physical", () -> {
        client.placePhysical(child, 10, 12, 200, 100);
        return null;
      });
      assertThat(Win32.rectIn(container, parent.hwnd())).containsExactly(10, 12, 200, 100);
      timed("show", () -> {
        client.show(child);
        return null;
      });
      assertThat(Win32.isVisible(container)).isTrue();
      assertNoFocusTaken("showing it", before);
      assertThat(timed("eval", () -> client.eval(child, "1+1")).asInt()).isEqualTo(2);
      timed("hide", () -> {
        client.hide(child);
        return null;
      });
      assertThat(Win32.isVisible(container)).isFalse();
      timed("show again", () -> {
        client.show(child);
        return null;
      });
      assertThatThrownByReply(() -> client.geometry(child), 400);
      assertThat(parent.isBusy()).as("all of it while the parent's thread was blocked").isTrue();
      assertNoFocusTaken("all of it", before);

      // The parent is destroyed (by its own thread, as JavaFX closes a stage): the view closes with it.
      parent.awaitIdle();
      parent.close();
      assertThat(closed.poll(10, TimeUnit.SECONDS)).as("closed with its parent").isEqualTo(child);
      assertThat(client.list()).extracting(ViewInfo::view).doesNotContain(child);
      assertThat(Win32.isWindow(container)).isFalse();
    } finally {
      parent.close();
    }
  }

  /** A view embedded in a view's window, moved, raised, a window adopted and torn off again; closing in order. */
  @Test
  @Order(5)
  void viewsMoveBetweenTheAppsWindows() throws Throwable {
    assumeTrue(features, "only swaswa_webview has dock");
    events.clear();
    String host = client.open(WindowOptions.html("<p>host</p>").title("swaswa-webview host").size(900, 600).position(80, 80));
    String embedded = client.open(WindowOptions.html("<p>embedded</p>").parent(host).position(0, 40).size(400, 300));
    assertThatThrownByReply(() -> client.geometry(embedded), 400);
    client.place(embedded, 10, 50, 380, 280);
    client.front(embedded);
    assertThat(client.eval(embedded, "1+1").asInt()).isEqualTo(2);
    assertThat(client.clientArea(host).width()).isPositive();

    String other = client.open(WindowOptions.html("<p>other</p>").title("swaswa-webview other").size(400, 300));
    client.adopt(host, other, 450, 50, 400, 300);
    assertThat(awaitEvent(ViewReparented.class, e -> e.view().equals(other)).host()).isEqualTo(host);
    assertThatThrownByReply(() -> client.geometry(other), 400);
    assertThat(client.eval(other, "1+1").asInt()).as("its page ran on").isEqualTo(2);
    client.detach(other, "torn off", 200, 200, 400, 300);
    assertThat(awaitEvent(ViewReparented.class, e -> e.view().equals(other) && e.host() == null).hostView()).isEmpty();
    assertThat(client.geometry(other).width()).isEqualTo(400, org.assertj.core.data.Offset.offset(1.0));

    String owned = client.open(WindowOptions.html("<p>owned</p>").owner(host).size(200, 100).visible(false));
    client.cursor();
    client.windowAt(0, 0, null);

    closed.clear();
    client.close(host);
    List<String> order = List.of(closed.poll(10, TimeUnit.SECONDS), closed.poll(10, TimeUnit.SECONDS), closed.poll(10, TimeUnit.SECONDS));
    assertThat(order).as("what is in or owned by the host closes first").containsExactlyInAnyOrder(embedded, owned, host);
    assertThat(order.getLast()).isEqualTo(host);
    client.close(other);
    assertThat(closed.poll(10, TimeUnit.SECONDS)).isEqualTo(other);
  }

  private static void assertThatThrownByReply(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, int status) {
    org.assertj.core.api.Assertions.assertThatThrownBy(call)
        .isInstanceOfSatisfying(io.joshuasalcedo.swafx.webview.exception.WebviewReplyException.class, e -> assertThat(e.status()).isEqualTo(status));
  }

  @Test
  @Order(6)
  void aVisibleWindowRoundTripsThenTheLoopQuits() throws Exception {
    Path profile = profiles.resolve("visible");
    String view = client.open(WindowOptions.html("<p>starting</p>").title("swaswa-webview smoke")
        .size(640, 480).dataDirectory(profile));
    List<ViewInfo> views = client.list();
    assertThat(views).extracting(ViewInfo::view).containsExactly(view);
    assertThat(views.getFirst().dataDirectory()).isEqualTo(profile);

    client.loadHtml(view, "<!doctype html><html><head><title>smoke</title></head><body><p>hello</p></body></html>");
    assertThat(client.eval(view, "1+1").asInt()).isEqualTo(2);
    List<WebviewCookie> cookies = client.cookies(view, "https://example.com/");
    assertThat(cookies).isNotNull();
    client.title(view, "swaswa-webview smoke (renamed)");
    client.size(view, 800, 600);
    assertThat(client.list().getFirst().title()).isEqualTo("swaswa-webview smoke (renamed)");

    client.close(view);
    assertThat(closed.poll(10, TimeUnit.SECONDS)).isEqualTo(view);
    assertThat(client.list()).isEmpty();

    client.quit();
    assertThat(runtime.whenStopped().get(30, TimeUnit.SECONDS)).isZero();
    assertThat(runtime.isRunning()).isFalse();
  }
}
