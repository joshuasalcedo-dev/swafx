package io.joshuasalcedo.swafx.webview.bridge;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.joshuasalcedo.swafx.webview.protocol.Frame;
import io.joshuasalcedo.swafx.webview.runtime.Event;
import io.joshuasalcedo.swafx.webview.runtime.Subscription;
import io.joshuasalcedo.swafx.webview.runtime.WebviewChannel;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The Java end of the pages' bridge (PROTOCOL.md §2.3–2.4), on a running runtime's channel:
 *
 * <ul>
 *   <li>commands: {@link #handle} answers {@code invoke("users.find", {id: 42})} from pages;
 *   <li>routes: {@link #onRequest} answers {@code request('GET', '/users/42')} (the controllers'
 *       generated client), as a server would;
 *   <li>the app's files: {@link #assets} serves class path directories to windows opened with
 *       {@code assets(...)}.
 * </ul>
 *
 * Each call runs on a virtual thread of its own, so a handler may block; its answer goes back to the
 * page that called, whatever it now shows (the native side settles it only while the page is one the
 * window allows). Pushing to pages is {@link io.joshuasalcedo.swafx.webview.client.WebviewClient#emit}.
 *
 * <pre>{@code
 * PageBridge bridge = PageBridge.on(runtime.channel());
 * bridge.handle("users.find", call -> users.find(call.number("id")));
 * bridge.assets().serve("web");
 * client.open(WindowOptions.url(Assets.appUrl()).assets("web"));
 * }</pre>
 *
 * <p>Nothing here logs what a page sent or what Java answered: either may be personal data.
 */
public final class PageBridge implements AutoCloseable {

  private static final Logger LOG = LoggerFactory.getLogger(PageBridge.class);

  /** Reads JSON the way the controllers' generated code expects: whole numbers as {@code Long}. */
  static final JsonMapper JSON = JsonMapper.builder().enable(DeserializationFeature.USE_LONG_FOR_INTS).build();

  private final WebviewChannel channel;
  private final Map<String, CommandHandler> commands = new ConcurrentHashMap<>();
  private final List<Consumer<PageCall>> watchers = new CopyOnWriteArrayList<>();
  private final Assets assets = new Assets();
  private final ExecutorService calls = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("swaswa-page-call-", 0).factory());
  private final Subscription subscription;
  private volatile @Nullable PageRequestHandler requests;

  private PageBridge(WebviewChannel channel) {
    this.channel = Objects.requireNonNull(channel, "channel");
    this.subscription = channel.subscribe("view.", this::received);
  }

  /** The bridge on {@code channel}: it hears the pages' calls from now on, until {@link #close()}. */
  public static PageBridge on(WebviewChannel channel) {
    return new PageBridge(channel);
  }

  /**
   * Lets every page whose window allows it call {@code command}. A name is dot-separated words of
   * letters, digits, {@code -} and {@code _}. Pages can call only commands registered here; closing
   * the returned registration removes the command.
   *
   * @throws IllegalStateException if the command already has a handler
   */
  public Subscription handle(String command, CommandHandler handler) {
    Objects.requireNonNull(command, "command");
    Objects.requireNonNull(handler, "handler");
    if (!Frame.validSubject(command)) {
      throw new IllegalArgumentException("'" + command + "' is not a command name: dot-separated words of letters, digits, - and _");
    }
    if (commands.putIfAbsent(command, handler) != null) throw new IllegalStateException("'" + command + "' already has a handler");
    return () -> commands.remove(command, handler);
  }

  /** What answers the pages' requests to routes, in place of the one before; null for none (each is then a 404). */
  public PageBridge onRequest(@Nullable PageRequestHandler handler) {
    this.requests = handler;
    return this;
  }

  /** The app's files this bridge serves. */
  public Assets assets() {
    return assets;
  }

  /** Each call Java answered, once answered: for watching an app as it is developed. */
  public Subscription onCall(Consumer<PageCall> watcher) {
    watchers.add(Objects.requireNonNull(watcher, "watcher"));
    return () -> watchers.remove(watcher);
  }

  @Override
  public void close() {
    subscription.close();
    calls.shutdown();
  }

  private void received(Event event) {
    String[] tokens = event.subject().split("\\.", 4);
    if (tokens.length < 3) return;
    String view = tokens[1];
    String replyTo = event.header("Reply-To");
    if (replyTo == null) return;
    switch (tokens[2]) {
      case "invoke" -> {
        if (tokens.length == 4) calls.execute(() -> invoke(view, tokens[3], event, replyTo));
      }
      case "request" -> {
        if (tokens.length == 3) calls.execute(() -> request(view, event, replyTo));
      }
      case "asset" -> {
        if (tokens.length == 3) calls.execute(() -> asset(event, replyTo));
      }
      default -> { }
    }
  }

  private void invoke(String view, String command, Event call, String replyTo) {
    long received = System.nanoTime();
    CommandHandler handler = commands.get(command);
    JsonNode args;
    try {
      args = call.payload().length == 0 ? null : JSON.readTree(call.payload());
    } catch (JacksonException e) {
      answer(replyTo, 400, "text/plain", "the arguments are not JSON");
      return;
    }
    if (handler == null) {
      answer(replyTo, 404, "text/plain", "no command '" + command + "'");
      called(view, command, args, null, "no command", received);
      return;
    }
    Object result;
    try {
      result = handler.handle(new Invocation(view, command, args, JSON));
    } catch (Exception e) {
      fail(replyTo, view, command, args, e, received);
      return;
    }
    if (result instanceof CompletionStage<?> stage) {
      stage.whenComplete((value, error) -> {
        if (error != null) fail(replyTo, view, command, args, unwrap(error), received);
        else succeed(replyTo, view, command, args, value, false, received);
      });
    } else {
      succeed(replyTo, view, command, args, result, false, received);
    }
  }

  private void request(String view, Event message, String replyTo) {
    long received = System.nanoTime();
    HttpMethod method;
    try {
      method = HttpMethod.valueOf(String.valueOf(message.header("Method")));
    } catch (IllegalArgumentException e) {
      answer(replyTo, 405, "text/plain", "not a route method");
      return;
    }
    String path = String.valueOf(message.header("Path"));
    String query = message.header("Query");
    PageRequest request = new PageRequest(view, method, path, query == null ? "" : query, message.text());
    String name = method + " " + path;
    PageRequestHandler handler = requests;
    if (handler == null) {
      answer(replyTo, 404, "text/plain", "nothing answers " + name);
      return;
    }
    Object result;
    try {
      result = handler.handle(request);
    } catch (Exception e) {
      fail(replyTo, view, name, request.body(), e, received);
      return;
    }
    if (result instanceof CompletionStage<?> stage) {
      stage.whenComplete((value, error) -> {
        if (error != null) fail(replyTo, view, name, request.body(), unwrap(error), received);
        else succeed(replyTo, view, name, request.body(), value, true, received);
      });
    } else {
      succeed(replyTo, view, name, request.body(), result, true, received);
    }
  }

  private void asset(Event message, String replyTo) {
    try {
      Assets.File file = assets.read(message.header("Root"), message.header("Path"));
      publish(Frame.of(replyTo).with("Status", "200").withPayload(file.bytes(), file.contentType()));
    } catch (HttpException e) {
      answer(replyTo, e.status(), "text/plain", e.getMessage());
    } catch (RuntimeException e) {
      LOG.warn("operation=webview.asset outcome=failed error={}", e.getClass().getSimpleName());
      answer(replyTo, 500, "text/plain", "could not serve the file");
    }
  }

  /** A value answered: JSON with 200; for a route, null is 204. */
  private void succeed(String replyTo, String view, String name, @Nullable Object args, @Nullable Object value, boolean route,
      long received) {
    if (route && value == null) {
      answer(replyTo, 204, "application/json", "");
      called(view, name, args, null, null, received);
      return;
    }
    byte[] json;
    try {
      json = JSON.writeValueAsBytes(value);
    } catch (JacksonException notJson) {
      fail(replyTo, view, name, args, new IllegalStateException(name + " answered something that is not JSON"), received);
      return;
    }
    publish(Frame.of(replyTo).with("Status", "200").withPayload(json, "application/json"));
    called(view, name, args, value, null, received);
  }

  private void fail(String replyTo, String view, String name, @Nullable Object args, Throwable error, long received) {
    int status = switch (error) {
      case HttpException http -> http.status();
      case IllegalArgumentException bad -> 400;
      default -> 500;
    };
    if (status >= 500) LOG.warn("operation=webview.page_call name={} outcome=failed error={}", name, error.getClass().getSimpleName());
    String message = error.getMessage() != null ? error.getMessage() : error.getClass().getSimpleName();
    answer(replyTo, status, "text/plain", message);
    called(view, name, args, null, message, received);
  }

  private void answer(String replyTo, int status, String contentType, String body) {
    publish(Frame.of(replyTo).with("Status", Integer.toString(status)).withPayload(body.getBytes(StandardCharsets.UTF_8), contentType));
  }

  private void publish(Frame frame) {
    try {
      channel.publish(frame);
    } catch (RuntimeException e) {
      // The loop stopped or the view closed: the page is gone, nobody waits.
      LOG.debug("operation=webview.page_answer outcome=dropped error={}", e.getClass().getSimpleName());
    }
  }

  private void called(String view, String name, @Nullable Object args, @Nullable Object result, @Nullable String error, long received) {
    if (watchers.isEmpty()) return;
    PageCall call = new PageCall(view, name, args, result, error, (System.nanoTime() - received) / 1e6);
    for (Consumer<PageCall> watcher : watchers) {
      try {
        watcher.accept(call);
      } catch (RuntimeException e) {
        LOG.warn("operation=webview.page_call_watcher outcome=failed error={}", e.getClass().getSimpleName());
      }
    }
  }

  private static Throwable unwrap(Throwable error) {
    return error instanceof CompletionException c && c.getCause() != null ? c.getCause() : error;
  }
}
