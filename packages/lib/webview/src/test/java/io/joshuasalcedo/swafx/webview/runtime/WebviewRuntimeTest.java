package io.joshuasalcedo.swafx.webview.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import io.joshuasalcedo.swafx.webview.exception.WebviewFrameRejectedException;
import io.joshuasalcedo.swafx.webview.exception.WebviewStartException;
import io.joshuasalcedo.swafx.webview.exception.WebviewTimeoutException;
import io.joshuasalcedo.swafx.webview.exception.WebviewUnavailableException;
import io.joshuasalcedo.swafx.webview.protocol.Frame;
import io.joshuasalcedo.swafx.webview.support.Eventually;
import io.joshuasalcedo.swafx.webview.support.FakeNative;

/** The runtime against an in-process fake native loop: handshake, requests, events, stopping. */
class WebviewRuntimeTest {

  private static final Duration SHORT = Duration.ofSeconds(5);

  private final FakeNative fake = new FakeNative();
  private final List<WebviewRuntime> started = new CopyOnWriteArrayList<>();

  private WebviewRuntime runtime() {
    WebviewRuntime runtime = new WebviewRuntime(() -> fake, SHORT);
    started.add(runtime);
    return runtime;
  }

  private WebviewRuntime running() {
    WebviewRuntime runtime = runtime();
    runtime.start();
    return runtime;
  }

  @AfterEach
  void stopEveryLoop() throws Exception {
    for (WebviewRuntime runtime : started) {
      runtime.close();
      runtime.whenStopped().handle((code, e) -> code).get(10, TimeUnit.SECONDS);
    }
    // One loop per process: the next test starts its own.
    Eventually.until(() -> !fake.running(), SHORT);
  }

  // ---- the app.ready handshake ----

  @Test
  void startReturnsOnceAppReadySaysProtocol1() {
    WebviewRuntime runtime = runtime();
    assertThat(runtime.isRunning()).isFalse();
    runtime.start();
    assertThat(runtime.isRunning()).isTrue();
    assertThat(runtime.version()).isEqualTo("0.0.0-fake");
    assertThat(fake.received).as("no request before app.ready").isEmpty();
  }

  @Test
  void aLibrarySpeakingAnotherProtocolFailsStartAndIsQuit() throws Exception {
    fake.protocol = "2";
    WebviewRuntime runtime = runtime();
    assertThatThrownBy(runtime::start).isInstanceOf(WebviewStartException.class).hasMessageContaining("protocol 2");
    assertThat(runtime.whenStopped().get(5, TimeUnit.SECONDS)).isZero();
    assertThat(fake.subjects()).containsExactly("app.quit");
    assertThat(runtime.isRunning()).isFalse();
  }

  @Test
  void anAppReadyWithoutAProtocolHeaderIsRefusedToo() {
    fake.protocol = null;
    assertThatThrownBy(runtime()::start).isInstanceOf(WebviewStartException.class).hasMessageContaining("protocol null");
  }

  @Test
  void noAppReadyWithinTheStartTimeoutFailsStart() throws Exception {
    fake.sendReady = false;
    WebviewRuntime runtime = new WebviewRuntime(() -> fake, Duration.ofMillis(200));
    started.add(runtime);
    assertThatThrownBy(runtime::start).isInstanceOf(WebviewStartException.class).hasMessageContaining("no app.ready");
    assertThat(runtime.whenStopped().get(5, TimeUnit.SECONDS)).isZero();
  }

  @Test
  void aLoopThatFailsToRunFailsStart() {
    fake.failRun = new IllegalStateException("the native event loop is already running, or it failed");
    assertThatThrownBy(runtime()::start).isInstanceOf(WebviewStartException.class).hasMessageContaining("failed");
  }

  @Test
  void aRuntimeStartsOnceAndOneLoopRunsPerProcess() throws Exception {
    WebviewRuntime first = running();
    assertThatThrownBy(first::start).isInstanceOf(WebviewStartException.class).hasMessageContaining("starts once");
    WebviewRuntime second = new WebviewRuntime(() -> new FakeNative(), SHORT);
    assertThatThrownBy(second::start).isInstanceOf(WebviewStartException.class).hasMessageContaining("already runs");
    first.close();
    first.whenStopped().get(5, TimeUnit.SECONDS);
    WebviewRuntime third = new WebviewRuntime(FakeNative::new, SHORT);
    started.add(third);
    third.start();
    assertThat(third.isRunning()).isTrue();
  }

  @Test
  void macOsFailsFastWithoutLoadingTheLibrary() {
    assertThat(Platform.supported("Mac OS X")).isFalse();
    assertThat(Platform.supported("Windows 11")).isTrue();
    assertThat(Platform.supported("Linux")).isTrue();
    String os = System.getProperty("os.name");
    System.setProperty("os.name", "Mac OS X");
    try {
      WebviewRuntime runtime = new WebviewRuntime(() -> {
        throw new AssertionError("the library must not be loaded on macOS");
      }, SHORT);
      assertThatThrownBy(runtime::start).isInstanceOf(WebviewStartException.class)
          .hasMessageContaining("macOS").hasMessageContaining("main thread");
      assertThat(runtime.whenStopped()).isCompleted();
    } finally {
      System.setProperty("os.name", os);
    }
  }

  // ---- requests ----

  @Test
  void requestsFailBeforeStartAndAfterStop() throws Exception {
    WebviewRuntime runtime = runtime();
    assertThat(runtime.channel().request("app.list", new byte[0], SHORT))
        .failsWithin(SHORT).withThrowableOfType(ExecutionException.class)
        .withCauseInstanceOf(WebviewUnavailableException.class);
    runtime.start();
    runtime.close();
    assertThat(runtime.channel().request("app.list", new byte[0], SHORT))
        .failsWithin(SHORT).withThrowableOfType(ExecutionException.class)
        .withCauseInstanceOf(WebviewUnavailableException.class);
  }

  @Test
  void anySubjectPassesThroughUnchangedBothWays() throws Exception {
    fake.on("acme.widgets.make", frame -> new io.joshuasalcedo.swafx.webview.runtime.Reply(202, "application/x-acme", frame.payload()));
    WebviewRuntime runtime = running();
    byte[] payload = {0, 1, 2, (byte) 0xff};
    Reply reply = runtime.channel().request("acme.widgets.make", payload, "application/x-acme", SHORT).get(5, TimeUnit.SECONDS);

    Frame sent = fake.received.getFirst();
    assertThat(sent.subject()).isEqualTo("acme.widgets.make");
    assertThat(sent.payload()).isEqualTo(payload);
    assertThat(sent.header("Content-Type")).isEqualTo("application/x-acme");
    assertThat(sent.header("Reply-To")).startsWith("_inbox.");
    assertThat(reply.status()).isEqualTo(202);
    assertThat(reply.contentType()).isEqualTo("application/x-acme");
    assertThat(reply.payload()).isEqualTo(payload);
    assertThat(reply.toString()).doesNotContain("\u0001");
  }

  @Test
  void anEmptyPayloadCarriesNoContentType() throws Exception {
    fake.on("app.list", frame -> FakeNative.ok("[]"));
    running().channel().request("app.list", new byte[0], SHORT).get(5, TimeUnit.SECONDS);
    assertThat(fake.received.getFirst().header("Content-Type")).isNull();
  }

  @Test
  void aRequestWithoutAReplyTimesOut() {
    fake.on("acme.slow", frame -> null);
    CompletableFuture<Reply> reply = running().channel().request("acme.slow", new byte[0], Duration.ofMillis(150));
    assertThat(reply).failsWithin(SHORT).withThrowableOfType(ExecutionException.class)
        .havingCause().isInstanceOfSatisfying(WebviewTimeoutException.class, e -> {
          assertThat(e.subject()).isEqualTo("acme.slow");
          assertThat(e.timeout()).isEqualTo(Duration.ofMillis(150));
        });
  }

  @Test
  void aFrameTheNativeSideRefusesFailsAtOnce() {
    CompletableFuture<Reply> reply = running().channel().request("acme..bad", new byte[0], SHORT);
    assertThat(reply).failsWithin(SHORT).withThrowableOfType(ExecutionException.class)
        .withCauseInstanceOf(WebviewFrameRejectedException.class);
  }

  @Test
  void repliesCompleteOffTheDispatchThread() throws Exception {
    CountDownLatch release = new CountDownLatch(1);
    fake.on("acme.wait", frame -> {
      try {
        release.await(5, TimeUnit.SECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      return FakeNative.ok("{}");
    });
    CompletableFuture<Thread> completedOn = running().channel().request("acme.wait", new byte[0], SHORT)
        .thenApply(reply -> Thread.currentThread());
    release.countDown();
    Thread thread = completedOn.get(5, TimeUnit.SECONDS);
    assertThat(thread.isVirtual()).isTrue();
    assertThat(thread.getName()).isNotEqualTo("swaswa-webview-dispatcher");
  }

  // ---- events ----

  @Test
  void eventsArriveInOrderOnOneEventThreadForMatchingPrefixesOnly() {
    WebviewRuntime runtime = running();
    List<String> seen = new CopyOnWriteArrayList<>();
    List<String> threads = new CopyOnWriteArrayList<>();
    List<String> others = new CopyOnWriteArrayList<>();
    runtime.channel().subscribe("acme.tick", event -> {
      seen.add(event.text());
      threads.add(Thread.currentThread().getName());
    });
    runtime.channel().subscribe("view.", event -> others.add(event.subject()));
    IntStream.range(0, 300).forEach(i -> fake.emit("acme.tick", Integer.toString(i)));

    Eventually.until(() -> seen.size() == 300, SHORT);
    assertThat(seen).containsExactlyElementsOf(IntStream.range(0, 300).mapToObj(Integer::toString).toList());
    assertThat(threads).containsOnly("swaswa-webview-events");
    assertThat(others).isEmpty();
  }

  @Test
  void aThrowingListenerKeepsItsSubscriptionAndAClosedOneHearsNothing() {
    WebviewRuntime runtime = running();
    List<String> kept = new CopyOnWriteArrayList<>();
    List<String> closedOne = new CopyOnWriteArrayList<>();
    runtime.channel().subscribe("acme.", event -> {
      kept.add(event.subject());
      throw new IllegalStateException("listener bug");
    });
    Subscription subscription = runtime.channel().subscribe("acme.", event -> closedOne.add(event.subject()));
    subscription.close();
    fake.emit("acme.one", "{}");
    fake.emit("acme.two", "{}");
    Eventually.until(() -> kept.size() == 2, SHORT);
    assertThat(kept).containsExactly("acme.one", "acme.two");
    assertThat(closedOne).isEmpty();
  }

  @Test
  void appLogIsLoggedAtItsLevelAndDeliveredToSubscribers() {
    Logger nativeLogger = (Logger) LoggerFactory.getLogger("io.joshuasalcedo.swafx.webview.native");
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    nativeLogger.addAppender(appender);
    try {
      WebviewRuntime runtime = running();
      List<Event> delivered = new CopyOnWriteArrayList<>();
      runtime.channel().subscribe("app.log", delivered::add);
      fake.emit("app.log", "{\"level\":\"warn\",\"target\":\"wry::webview\",\"message\":\"a warning\"}");
      fake.emit("app.log", "{\"level\":\"error\",\"target\":\"swaswa_webview_ffi\",\"message\":\"an error\"}");

      Eventually.until(() -> appender.list.size() == 2 && delivered.size() == 2, SHORT);
      assertThat(appender.list).extracting(e -> e.getLevel().toString(), ILoggingEvent::getFormattedMessage)
          .containsExactly(org.assertj.core.groups.Tuple.tuple("WARN", "[wry::webview] a warning"),
              org.assertj.core.groups.Tuple.tuple("ERROR", "[swaswa_webview_ffi] an error"));
      assertThat(delivered.getFirst().text()).contains("a warning");
    } finally {
      nativeLogger.detachAppender(appender);
    }
  }

  // ---- stopping ----

  @Test
  void quitStopsTheLoopAndFailsWhatIsStillWaiting() throws Exception {
    fake.on("acme.never", frame -> null);
    WebviewRuntime runtime = running();
    CompletableFuture<Reply> waiting = runtime.channel().request("acme.never", new byte[0], Duration.ofMinutes(1));

    assertThat(runtime.quit()).isTrue();
    assertThat(runtime.whenStopped().get(5, TimeUnit.SECONDS)).isZero();
    assertThat(waiting).isCompletedExceptionally();
    assertThat(waiting).failsWithin(SHORT).withThrowableOfType(ExecutionException.class)
        .withCauseInstanceOf(WebviewUnavailableException.class);
    assertThat(runtime.isRunning()).isFalse();
    assertThat(runtime.quit()).as("nothing left to quit").isFalse();
  }

  @Test
  void closeQuitsWaitsForTheLoopAndIsIdempotent() throws Exception {
    WebviewRuntime runtime = running();
    runtime.close();
    assertThat(runtime.whenStopped()).isCompletedWithValue(0);
    assertThat(fake.subjects()).containsExactly("app.quit");
    runtime.close();
    WebviewRuntime neverStarted = runtime();
    neverStarted.close();
    assertThat(neverStarted.whenStopped()).isCompleted();
    assertThat(fake.runs.get()).isEqualTo(1);
  }

  @Test
  void aLoopThatEndsOnItsOwnStopsTheRuntime() throws Exception {
    WebviewRuntime runtime = running();
    fake.stop();
    assertThat(runtime.whenStopped().get(5, TimeUnit.SECONDS)).isZero();
    assertThat(runtime.isRunning()).isFalse();
  }
}
