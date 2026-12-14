package io.joshuasalcedo.swafx.webview.runtime;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
import io.joshuasalcedo.swafx.webview.exception.WebviewException;
import io.joshuasalcedo.swafx.webview.exception.WebviewFrameRejectedException;
import io.joshuasalcedo.swafx.webview.exception.WebviewStartException;
import io.joshuasalcedo.swafx.webview.exception.WebviewTimeoutException;
import io.joshuasalcedo.swafx.webview.exception.WebviewUnavailableException;
import io.joshuasalcedo.swafx.webview.ffi.FfmWebviewNative;
import io.joshuasalcedo.swafx.webview.ffi.WebviewNative;
import io.joshuasalcedo.swafx.webview.protocol.Frame;
import io.joshuasalcedo.swafx.webview.protocol.FrameException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The native event loop, run from Java, and the {@link WebviewChannel} to it.
 *
 * <p>Threads: {@link #start} runs the loop ({@code wv_run}) on the platform thread {@code
 * swaswa-webview-event-loop}; its callback only queues each frame. One virtual thread, {@code
 * swaswa-webview-dispatcher}, reads the queue in order: it completes replies on virtual threads (so
 * a reply's continuation never holds up the next frame) and hands events to subscribers on one
 * ordered event thread, {@code swaswa-webview-events}.
 *
 * <p>{@link #start} returns once the native side has sent {@code app.ready} with {@code Protocol: 1};
 * no request is sent before that. {@code app.log} records are logged through slf4j (logger {@code
 * io.joshuasalcedo.swafx.webview.native}) at their own level, and delivered to subscribers like any event.
 *
 * <p>One loop per process: the native library runs at most one, so a second runtime cannot start
 * while one runs. Not on macOS, where the loop needs the process's main thread: {@link #start} fails
 * there at once.
 */
public final class WebviewRuntime implements AutoCloseable {

  /** The protocol version this class speaks; the library says its own on {@code app.ready}. */
  public static final String PROTOCOL = "1";

  private static final Logger log = LoggerFactory.getLogger(WebviewRuntime.class);
  private static final Logger nativeLog = LoggerFactory.getLogger("io.joshuasalcedo.swafx.webview.native");
  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** One loop per process: held from {@link #start} until the loop has stopped. */
  private static final AtomicBoolean PROCESS_LOOP = new AtomicBoolean();

  private enum State { NEW, STARTING, RUNNING, STOPPED }

  /** What the native thread queues when {@code wv_run} returns. */
  private record Stopped(int code, @Nullable RuntimeException failure) {}

  private final Supplier<? extends WebviewNative> library;
  private final Duration startTimeout;

  private volatile State state = State.NEW;
  private volatile @Nullable WebviewNative loaded;

  private final LinkedBlockingQueue<Object> inbox = new LinkedBlockingQueue<>();
  private final Map<String, CompletableFuture<Reply>> pending = new ConcurrentHashMap<>();
  private final AtomicLong inboxes = new AtomicLong();
  private final List<Listener> listeners = new CopyOnWriteArrayList<>();
  private final ExecutorService replies = Executors.newVirtualThreadPerTaskExecutor();
  private final ExecutorService events =
      Executors.newSingleThreadExecutor(Thread.ofVirtual().name("swaswa-webview-events").factory());
  private final CompletableFuture<Void> ready = new CompletableFuture<>();
  private final CompletableFuture<Integer> stopped = new CompletableFuture<>();
  private final WebviewChannel channel = new Channel();

  private record Listener(String prefix, Consumer<Event> consumer) {}

  /**
   * A runtime on the library {@code library} gives; nothing is loaded or started until {@link
   * #start}.
   *
   * @param startTimeout how long {@link #start} waits for {@code app.ready}, and {@link #close} for
   *     the loop to stop
   */
  public WebviewRuntime(Supplier<? extends WebviewNative> library, Duration startTimeout) {
    this.library = Objects.requireNonNull(library, "library");
    this.startTimeout = positive(startTimeout, "startTimeout");
  }

  /** A runtime on the native library named {@code name}, or the file at {@code path} (which wins), through FFM. */
  public static WebviewRuntime forLibrary(@Nullable String name, @Nullable Path path, Duration startTimeout) {
    return new WebviewRuntime(() -> FfmWebviewNative.load(name, path), startTimeout);
  }

  /**
   * Loads the library, starts its event loop on a new platform thread and returns once it has sent
   * {@code app.ready} with {@code Protocol: 1}. A runtime starts once.
   *
   * @throws WebviewStartException on macOS, if a loop already runs in this process, the library
   *     cannot be loaded, speaks another protocol, or is not ready within the start timeout
   */
  public synchronized void start() {
    if (state != State.NEW) throw new WebviewStartException("a webview runtime starts once; this one is " + state);
    if (!Platform.supported()) {
      state = State.STOPPED;
      stopped.complete(-1);
      shutDownExecutors();
      throw new WebviewStartException("the webview runtime does not run on macOS: its event loop needs the"
          + " process's main thread, which a JVM application does not give away");
    }
    if (!PROCESS_LOOP.compareAndSet(false, true)) {
      throw new WebviewStartException("a webview event loop already runs in this process; the native library runs one");
    }
    state = State.STARTING;
    WebviewNative lib;
    try {
      lib = nativeLibrary();
    } catch (RuntimeException e) {
      state = State.STOPPED;
      PROCESS_LOOP.set(false);
      stopped.complete(-1);
      shutDownExecutors();
      throw e instanceof WebviewStartException start ? start
          : new WebviewStartException("could not load the native webview library: " + e.getMessage(), e);
    }
    Thread.ofVirtual().name("swaswa-webview-dispatcher").start(this::dispatch);
    Thread.ofPlatform().name("swaswa-webview-event-loop").daemon(true).start(() -> runLoop(lib));
    try {
      ready.get(startTimeout.toMillis(), TimeUnit.MILLISECONDS);
      state = State.RUNNING;
      log.info("operation=webview.native.ready version={}", lib.version());
    } catch (ExecutionException e) {
      quit();
      Throwable cause = e.getCause();
      throw cause instanceof WebviewStartException start ? start
          : new WebviewStartException("the webview event loop did not start: " + cause.getMessage(), cause);
    } catch (TimeoutException e) {
      quit();
      throw new WebviewStartException("the webview event loop sent no app.ready within " + startTimeout, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      quit();
      throw new WebviewStartException("interrupted while starting the webview event loop", e);
    }
  }

  /** The native library's version ({@code wv_version}); loads the library if it is not yet. */
  public String version() {
    return nativeLibrary().version();
  }

  /** The channel to this runtime: requests fail until {@link #start} has returned. */
  public WebviewChannel channel() {
    return channel;
  }

  /** True between a successful {@link #start} and the loop stopping. */
  public boolean isRunning() {
    return state == State.RUNNING;
  }

  /**
   * Asks the loop to stop ({@code app.quit}): every window closes and the loop ends. False if no
   * loop is running to ask. {@link #whenStopped} completes once it has.
   */
  public boolean quit() {
    WebviewNative lib = loaded;
    if (lib == null || state == State.NEW || state == State.STOPPED) return false;
    try {
      return lib.send(Frame.of("app.quit").with("Reply-To", "_inbox.quit").encode()) == WebviewNative.SENT;
    } catch (RuntimeException e) {
      log.warn("operation=webview.native.quit_failed error={}", e.getClass().getName());
      return false;
    }
  }

  /** Completes with the loop's exit code once it has stopped and every waiting request has failed. */
  public CompletableFuture<Integer> whenStopped() {
    return stopped.copy();
  }

  /**
   * Quits the loop and waits (up to the start timeout) for it to stop. A runtime never started just
   * becomes stopped. Idempotent.
   */
  @Override
  public void close() {
    synchronized (this) {
      if (state == State.NEW) {
        state = State.STOPPED;
        stopped.complete(0);
        shutDownExecutors();
        return;
      }
    }
    quit();
    try {
      stopped.get(startTimeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      log.warn("operation=webview.native.close_timeout waited={}", startTimeout);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (ExecutionException e) {
      // already reported where it failed
    }
    shutDownExecutors();
  }

  private WebviewNative nativeLibrary() {
    WebviewNative lib = loaded;
    if (lib == null) {
      synchronized (this) {
        lib = loaded;
        if (lib == null) loaded = lib = Objects.requireNonNull(library.get(), "the library supplier returned null");
      }
    }
    return lib;
  }

  private void runLoop(WebviewNative lib) {
    Stopped outcome;
    try {
      int code = lib.run(inbox::add);
      log.info("operation=webview.native.stopped code={}", code);
      outcome = new Stopped(code, null);
    } catch (RuntimeException e) {
      log.error("operation=webview.native.failed error={}", e.getClass().getName());
      outcome = new Stopped(-1, e);
    }
    inbox.add(outcome);
  }

  // ---- the dispatcher: one virtual thread, frames in order ----

  /** Reads the queue in order: completes replies, publishes events. Never runs listener code itself. */
  private void dispatch() {
    while (true) {
      Object next;
      try {
        next = inbox.take();
      } catch (InterruptedException e) {
        return;
      }
      if (next instanceof Stopped outcome) {
        stop(outcome);
        return;
      }
      Frame frame;
      try {
        frame = Frame.decode((byte[]) next);
      } catch (FrameException e) {
        log.warn("operation=webview.native.bad_frame kind={}", e.kind());
        continue;
      }
      try {
        route(frame);
      } catch (RuntimeException e) {
        log.warn("operation=webview.native.unroutable subject={} error={}", frame.subject(), e.getClass().getName());
      }
    }
  }

  private void route(Frame frame) {
    String subject = frame.subject();
    if (subject.startsWith("_inbox.")) {
      CompletableFuture<Reply> waiting = pending.remove(subject);
      if (waiting != null) {
        Reply reply = new Reply(status(frame), frame.header("Content-Type"), frame.payload());
        replies.execute(() -> waiting.complete(reply));
      }
      return;
    }
    if (subject.equals("app.ready")) {
      String protocol = frame.header("Protocol");
      if (!PROTOCOL.equals(protocol)) {
        ready.completeExceptionally(new WebviewStartException("the native webview library speaks protocol "
            + protocol + ", this binding " + PROTOCOL));
        quit();
      } else {
        ready.complete(null);
      }
      return;
    }
    if (subject.equals("app.log")) logNative(frame);
    publish(new Event(subject, frame.headers(), frame.payload()));
  }

  private void publish(Event event) {
    for (Listener listener : listeners) {
      if (!event.subject().startsWith(listener.prefix())) continue;
      events.execute(() -> {
        if (!listeners.contains(listener)) return; // closed after the event was queued
        try {
          listener.consumer().accept(event);
        } catch (RuntimeException e) {
          log.warn("operation=webview.listener_failed subject={} error={}", event.subject(), e.getClass().getName());
        }
      });
    }
  }

  private static int status(Frame frame) {
    try {
      return Integer.parseInt(Objects.requireNonNullElse(frame.header("Status"), "500"));
    } catch (NumberFormatException e) {
      return 500;
    }
  }

  /** {@code app.log}: {@code {"level","target","message"}}; native log records carry no credential values. */
  private static void logNative(Frame frame) {
    JsonNode record;
    try {
      record = JSON.readTree(frame.payload());
    } catch (JacksonException e) {
      log.warn("operation=webview.native.bad_log");
      return;
    }
    Level level = switch (record.path("level").asString("info")) {
      case "error" -> Level.ERROR;
      case "warn" -> Level.WARN;
      case "debug" -> Level.DEBUG;
      case "trace" -> Level.TRACE;
      default -> Level.INFO;
    };
    nativeLog.atLevel(level).log("[{}] {}", record.path("target").asString(""), record.path("message").asString(""));
  }

  private void stop(Stopped outcome) {
    state = State.STOPPED;
    WebviewException gone = new WebviewUnavailableException("the webview event loop has stopped");
    ready.completeExceptionally(outcome.failure() != null
        ? new WebviewStartException("the webview event loop failed: " + outcome.failure().getMessage(), outcome.failure())
        : gone);
    for (String waiting : List.copyOf(pending.keySet())) {
      CompletableFuture<Reply> reply = pending.remove(waiting);
      if (reply != null) reply.completeExceptionally(gone);
    }
    PROCESS_LOOP.set(false);
    // Events already queued are still delivered; nothing new is.
    shutDownExecutors();
    if (outcome.failure() != null) stopped.completeExceptionally(outcome.failure());
    else stopped.complete(outcome.code());
  }

  private void shutDownExecutors() {
    replies.shutdown();
    events.shutdown();
  }

  private static Duration positive(Duration duration, String name) {
    Objects.requireNonNull(duration, name);
    if (duration.isNegative() || duration.isZero()) throw new IllegalArgumentException(name + " must be positive");
    return duration;
  }

  /** The channel: requests go only to a running loop. */
  private final class Channel implements WebviewChannel {

    @Override
    public CompletableFuture<Reply> request(String subject, byte[] payload, String contentType, Duration timeout) {
      return request(Frame.of(Objects.requireNonNull(subject, "subject")), payload, contentType, timeout);
    }

    @Override
    public CompletableFuture<Reply> request(Frame headers, byte[] payload, String contentType, Duration timeout) {
      String subject = Objects.requireNonNull(headers, "headers").subject();
      Objects.requireNonNull(contentType, "contentType");
      positive(timeout, "timeout");
      WebviewNative lib = loaded;
      if (state != State.RUNNING || lib == null) {
        return CompletableFuture.failedFuture(new WebviewUnavailableException(
            subject + ": the webview runtime is not running (" + state + ")"));
      }
      String replyTo = "_inbox." + inboxes.incrementAndGet();
      CompletableFuture<Reply> reply = new CompletableFuture<>();
      pending.put(replyTo, reply); // before sending: the reply may beat us back
      reply.whenComplete((r, e) -> pending.remove(replyTo));
      Frame frame = headers.with("Reply-To", replyTo);
      if (payload != null && payload.length > 0) frame = frame.withPayload(payload, contentType);
      int sent;
      try {
        sent = lib.send(frame.encode());
      } catch (RuntimeException e) {
        reply.completeExceptionally(new WebviewException(subject + ": wv_send failed", e));
        return reply;
      }
      switch (sent) {
        case WebviewNative.SENT -> CompletableFuture.delayedExecutor(timeout.toNanos(), TimeUnit.NANOSECONDS)
            .execute(() -> reply.completeExceptionally(new WebviewTimeoutException(subject, timeout)));
        case WebviewNative.NOT_RUNNING ->
            reply.completeExceptionally(new WebviewUnavailableException(subject + ": the native event loop is not running"));
        default -> reply.completeExceptionally(new WebviewFrameRejectedException(subject));
      }
      return reply;
    }

    @Override
    public void publish(Frame frame) {
      Objects.requireNonNull(frame, "frame");
      WebviewNative lib = loaded;
      if (state != State.RUNNING || lib == null) {
        throw new WebviewUnavailableException(frame.subject() + ": the webview runtime is not running (" + state + ")");
      }
      int sent = lib.send(frame.encode());
      switch (sent) {
        case WebviewNative.SENT -> { }
        case WebviewNative.NOT_RUNNING -> throw new WebviewUnavailableException(frame.subject() + ": the native event loop is not running");
        default -> throw new WebviewFrameRejectedException(frame.subject());
      }
    }

    @Override
    public Subscription subscribe(String prefix, Consumer<Event> consumer) {
      Listener listener = new Listener(Objects.requireNonNull(prefix, "prefix"), Objects.requireNonNull(consumer, "consumer"));
      listeners.add(listener);
      return () -> listeners.remove(listener);
    }
  }
}
