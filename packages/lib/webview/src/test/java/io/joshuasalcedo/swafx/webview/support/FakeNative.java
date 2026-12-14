package io.joshuasalcedo.swafx.webview.support;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.webview.ffi.WebviewNative;
import io.joshuasalcedo.swafx.webview.protocol.Frame;
import io.joshuasalcedo.swafx.webview.protocol.FrameException;
import io.joshuasalcedo.swafx.webview.runtime.Reply;

/**
 * An in-process stand-in for the native library, below the runtime: {@link #run} is a real loop on
 * the caller's thread that sends {@code app.ready}, takes the frames {@link #send} accepted (decoded
 * as the native side would, so a malformed one is refused), answers each through a handler, and ends
 * on {@code app.quit}. Tests choose the answers, emit events, and read every frame Java sent.
 */
public final class FakeNative implements WebviewNative {

  private static final Object STOP = new Object();

  /** What {@code app.ready}'s {@code Protocol} header says; null leaves the header out. */
  public volatile @Nullable String protocol = "1";
  /** False: never send {@code app.ready}. */
  public volatile boolean sendReady = true;
  /** Thrown by {@link #run} instead of running, when set. */
  public volatile @Nullable RuntimeException failRun;

  /** Every frame Java sent, in order. */
  public final List<Frame> received = new CopyOnWriteArrayList<>();
  public final AtomicInteger runs = new AtomicInteger();

  private final Map<String, Function<Frame, @Nullable Reply>> handlers = new ConcurrentHashMap<>();
  private volatile Function<Frame, @Nullable Reply> fallback =
      frame -> error(404, "no subject '" + frame.subject() + "'");
  private final LinkedBlockingQueue<Object> in = new LinkedBlockingQueue<>();
  private volatile @Nullable Consumer<byte[]> out;
  private volatile boolean running;

  public static Reply ok(String json) {
    return new Reply(200, "application/json", json.getBytes(StandardCharsets.UTF_8));
  }

  public static Reply error(int status, String text) {
    return new Reply(status, "text/plain", text.getBytes(StandardCharsets.UTF_8));
  }

  /** Answers {@code subject} with {@code handler}; a null answer means no reply at all. */
  public FakeNative on(String subject, Function<Frame, @Nullable Reply> handler) {
    handlers.put(subject, handler);
    return this;
  }

  /** Answers every subject without its own handler. */
  public FakeNative otherwise(Function<Frame, @Nullable Reply> handler) {
    fallback = handler;
    return this;
  }

  /** Sends Java a message, as the native side does (from any thread). */
  public void emit(Frame frame) {
    Consumer<byte[]> consumer = out;
    if (consumer == null) throw new IllegalStateException("not running");
    consumer.accept(frame.encode());
  }

  public void emit(String subject, String json) {
    emit(Frame.of(subject).withPayload(json.getBytes(StandardCharsets.UTF_8), "application/json"));
  }

  public List<String> subjects() {
    return received.stream().map(Frame::subject).toList();
  }

  public boolean running() {
    return running;
  }

  @Override
  public String version() {
    return "0.0.0-fake";
  }

  @Override
  public int run(Consumer<byte[]> onMessage) {
    runs.incrementAndGet();
    RuntimeException failure = failRun;
    if (failure != null) throw failure;
    out = onMessage;
    running = true;
    try {
      if (sendReady) {
        Frame ready = Frame.of("app.ready");
        emit(protocol == null ? ready : ready.with("Protocol", protocol));
      }
      while (true) {
        Object next = in.take();
        if (next == STOP) return 0;
        Frame frame = (Frame) next;
        received.add(frame);
        String replyTo = frame.header("Reply-To");
        if (frame.subject().equals("app.quit")) {
          if (replyTo != null) emit(answer(replyTo, ok("")));
          return 0;
        }
        Reply reply = handlers.getOrDefault(frame.subject(), fallback).apply(frame);
        if (reply != null && replyTo != null) emit(answer(replyTo, reply));
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return 1;
    } finally {
      running = false;
      out = null;
    }
  }

  @Override
  public int send(byte[] bytes) {
    Frame frame;
    try {
      frame = Frame.decode(bytes);
    } catch (FrameException e) {
      return MALFORMED;
    }
    if (!running) return NOT_RUNNING;
    in.add(frame);
    return SENT;
  }

  /** Ends the loop without app.quit (as if the native side stopped on its own). */
  public void stop() {
    in.add(STOP);
  }

  private static Frame answer(String replyTo, Reply reply) {
    return Frame.of(replyTo).with("Status", Integer.toString(reply.status()))
        .withPayload(reply.payload(), reply.contentType());
  }
}
