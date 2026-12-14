package io.joshuasalcedo.swafx.webview.client;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import io.joshuasalcedo.swafx.webview.event.WebviewEvent;
import io.joshuasalcedo.swafx.webview.event.WebviewEvents;
import io.joshuasalcedo.swafx.webview.exception.WebviewException;
import io.joshuasalcedo.swafx.webview.exception.WebviewReplyException;
import io.joshuasalcedo.swafx.webview.protocol.Frame;
import io.joshuasalcedo.swafx.webview.runtime.Reply;
import io.joshuasalcedo.swafx.webview.runtime.Subscription;
import io.joshuasalcedo.swafx.webview.runtime.WebviewChannel;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * The subjects the native runtime implements (PROTOCOL.md §2.1), typed: windows ({@code app.*}),
 * views ({@code view.<view>.*}) and their events. Subjects this port leaves out ({@code app.play},
 * capture, websockets, pushes, page calls) are not offered; an extension's subjects (e.g. {@code
 * acme.*}) go through {@link WebviewChannel} and their own clients.
 *
 * <p>Every call blocks (a virtual thread is a good place for it) until the reply comes, at most the
 * request timeout. It returns the result, or throws: {@link WebviewReplyException} (by status:
 * {@link io.joshuasalcedo.swafx.webview.exception.WebviewBadRequestException 400}, {@link
 * io.joshuasalcedo.swafx.webview.exception.WebviewNotFoundException 404}, {@link
 * io.joshuasalcedo.swafx.webview.exception.WebviewNotImplementedException 404 not implemented}, …), {@link
 * io.joshuasalcedo.swafx.webview.exception.WebviewTimeoutException}, {@link
 * io.joshuasalcedo.swafx.webview.exception.WebviewUnavailableException}.
 *
 * <p>Methods marked with a Cargo feature ({@code window}, {@code devtools}, {@code cookie-store},
 * {@code dialog}, {@code navigation}, {@code dock}, {@code bridge}) need a native library built with it: {@code swaswa_webview}
 * has them all. Without it they throw {@link
 * io.joshuasalcedo.swafx.webview.exception.WebviewNotImplementedException}; on a window an extension opened, {@link
 * io.joshuasalcedo.swafx.webview.exception.WebviewForbiddenException}.
 *
 * <p>{@link #view(String)} gives a {@link View}: the same calls for one view.
 */
public final class WebviewClient {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  /** How long a dialog may stay open: it answers when the user does. */
  static final Duration DIALOG_TIMEOUT = Duration.ofHours(24);

  private final WebviewChannel channel;
  private final Duration timeout;

  /** A client over {@code channel}, waiting at most {@code timeout} for each reply. */
  public WebviewClient(WebviewChannel channel, Duration timeout) {
    this.channel = Objects.requireNonNull(channel, "channel");
    this.timeout = Objects.requireNonNull(timeout, "timeout");
    if (timeout.isNegative() || timeout.isZero()) throw new IllegalArgumentException("timeout must be positive");
  }

  // ---- app.* ----

  /** Opens a window and its webview ({@code app.open}); its view id, e.g. {@code wv-1}. */
  public String open(WindowOptions options) {
    JsonNode reply = json(call("app.open", bytes(options.toJson()), "application/json"));
    return reply.path("view").asString();
  }

  /** Every open view ({@code app.list}). */
  public List<ViewInfo> list() {
    List<ViewInfo> views = new ArrayList<>();
    for (JsonNode view : json(call("app.list", new byte[0], "application/json"))) {
      JsonNode dir = view.path("dataDirectory");
      views.add(new ViewInfo(view.path("view").asString(), view.path("title").asString(""),
          view.path("url").asString(""), dir.isString() ? Path.of(dir.asString()) : null));
    }
    return views;
  }

  /**
   * Starts the browser engine before the first window, so that window opens faster ({@code
   * app.warm}, feature {@code window}): 50 ms later, unless a window opens first. {@code
   * dataDirectory}, when not null, is the profile the first window will use.
   */
  public void warm(@org.jspecify.annotations.Nullable Path dataDirectory) {
    ObjectNode body = JsonNodeFactory.instance.objectNode();
    if (dataDirectory != null) {
      if (!dataDirectory.isAbsolute()) throw new IllegalArgumentException("dataDirectory must be absolute");
      body.put("dataDirectory", dataDirectory.toString());
    }
    call("app.warm", bytes(body), "application/json");
  }

  /** One file the user picks; empty when they cancel (feature {@code dialog}). Blocks until they answer. */
  public Optional<Path> openFile(FileDialog dialog) {
    return fileDialog(dialog, FileDialog.Kind.OPEN).stream().findFirst();
  }

  /** The files the user picks; empty when they cancel (feature {@code dialog}). */
  public List<Path> openFiles(FileDialog dialog) {
    return fileDialog(dialog, FileDialog.Kind.OPEN_MANY);
  }

  /** Where the user saves; empty when they cancel (feature {@code dialog}). */
  public Optional<Path> saveFile(FileDialog dialog) {
    return fileDialog(dialog, FileDialog.Kind.SAVE).stream().findFirst();
  }

  /** The folder the user picks; empty when they cancel (feature {@code dialog}). */
  public Optional<Path> pickFolder(FileDialog dialog) {
    return fileDialog(dialog, FileDialog.Kind.FOLDER).stream().findFirst();
  }

  private List<Path> fileDialog(FileDialog dialog, FileDialog.Kind kind) {
    List<Path> paths = new ArrayList<>();
    for (JsonNode path : json(call("app.dialog.file", bytes(dialog.toJson(kind)), "application/json", DIALOG_TIMEOUT)).path("paths")) {
      paths.add(Path.of(path.asString()));
    }
    return paths;
  }

  /** Shows a message box and returns the user's answer (feature {@code dialog}). Blocks until they answer. */
  public MessageDialog.Answer message(MessageDialog dialog) {
    JsonNode reply = json(call("app.dialog.message", bytes(dialog.toJson()), "application/json", DIALOG_TIMEOUT));
    return MessageDialog.answer(reply.path("answer").asString("cancel"));
  }

  /** Closes every window and ends the loop ({@code app.quit}); returns once the native side agreed. */
  public void quit() {
    call("app.quit", new byte[0], "application/json");
  }

  // ---- view.<view>.* ----

  /** Loads {@code url} in the view. */
  public void navigate(String view, String url) {
    call(subject(view, "navigate"), text(url), "text/plain");
  }

  /** Shows {@code html} in the view. */
  public void loadHtml(String view, String html) {
    call(subject(view, "load-html"), text(html), "text/html");
  }

  /** Runs {@code script} in the view's page; its value as JSON ({@code null} when undefined). */
  public JsonNode eval(String view, String script) {
    return json(call(subject(view, "eval"), text(script), "text/javascript"));
  }

  /** The cookies the view's page would send to {@code url}, HttpOnly ones included. Values are credentials. */
  public List<WebviewCookie> cookies(String view, String url) {
    return cookieList(call(subject(view, "cookies"), text(url), "text/plain"));
  }

  private static List<WebviewCookie> cookieList(Reply reply) {
    List<WebviewCookie> cookies = new ArrayList<>();
    for (JsonNode cookie : json(reply)) {
      cookies.add(new WebviewCookie(cookie.path("name").asString(""), cookie.path("value").asString(""),
          cookie.path("domain").asString(""), cookie.path("path").asString(""),
          cookie.path("httpOnly").asBoolean(false), cookie.path("secure").asBoolean(false)));
    }
    return cookies;
  }

  public void title(String view, String title) {
    call(subject(view, "title"), text(title), "text/plain");
  }

  /** The inner size, in logical pixels. */
  public void size(String view, double width, double height) {
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("width", width).put("height", height);
    call(subject(view, "size"), bytes(body), "application/json");
  }

  /** The outer position, in logical pixels. */
  public void position(String view, double x, double y) {
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("x", x).put("y", y);
    call(subject(view, "position"), bytes(body), "application/json");
  }

  /** The outer edge, exactly, in physical screen pixels. */
  public void bounds(String view, int x, int y, int width, int height) {
    if (width < 0 || height < 0) throw new IllegalArgumentException("width and height must not be negative");
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("x", x).put("y", y).put("width", width).put("height", height);
    call(subject(view, "bounds"), bytes(body), "application/json");
  }

  public void show(String view) {
    call(subject(view, "show"), new byte[0], "application/json");
  }

  public void hide(String view) {
    call(subject(view, "hide"), new byte[0], "application/json");
  }

  public void focus(String view) {
    call(subject(view, "focus"), new byte[0], "application/json");
  }

  /** Closes the window; {@code view.<view>.closed} follows. */
  public void close(String view) {
    call(subject(view, "close"), new byte[0], "application/json");
  }

  /** A handle on one view: the same calls, for it. Holds nothing but the id and this client. */
  public View view(String view) {
    subject(view, "view");
    return new View(this, view);
  }

  // ---- feature window ----

  /** Minimizes, maximizes, fullscreens, pins or locks the size of the window: what {@code change} sets (feature {@code window}). */
  public void state(String view, StateChange change) {
    call(subject(view, "state"), bytes(change.toJson()), "application/json");
  }

  /** The smallest inner size the user can resize it to, logical pixels; 0 by 0 takes it off (feature {@code window}). */
  public void minSize(String view, double width, double height) {
    if (width < 0 || height < 0) throw new IllegalArgumentException("width and height must not be negative");
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("width", width).put("height", height);
    call(subject(view, "min-size"), bytes(body), "application/json");
  }

  /** Where the window is and how it is shown (feature {@code window}). */
  public Geometry geometry(String view) {
    JsonNode g = json(call(subject(view, "geometry"), new byte[0], "application/json"));
    return new Geometry(g.path("x").asDouble(), g.path("y").asDouble(), g.path("width").asDouble(),
        g.path("height").asDouble(), g.path("scaleFactor").asDouble(1), g.path("minimized").asBoolean(),
        g.path("maximized").asBoolean(), g.path("fullscreen").asBoolean(), g.path("focused").asBoolean(),
        g.path("visible").asBoolean());
  }

  /** The monitors, in the window's logical pixels (feature {@code window}). */
  public List<Monitor> monitors(String view) {
    List<Monitor> monitors = new ArrayList<>();
    for (JsonNode m : json(call(subject(view, "monitors"), new byte[0], "application/json"))) {
      monitors.add(new Monitor(m.path("name").asString(""), m.path("x").asDouble(), m.path("y").asDouble(),
          m.path("width").asDouble(), m.path("height").asDouble(), m.path("scaleFactor").asDouble(1),
          m.path("primary").asBoolean(), m.path("current").asBoolean()));
    }
    return monitors;
  }

  /** The window's frame and the page's {@code prefers-color-scheme} (feature {@code window}). */
  public void theme(String view, Theme theme) {
    call(subject(view, "theme"), text(theme.wire()), "text/plain");
  }

  /**
   * The window's native handle: an HWND on Windows, an NSWindow pointer on macOS (feature {@code
   * window}); {@link io.joshuasalcedo.swafx.webview.exception.WebviewNotSupportedException} elsewhere.
   */
  public NativeHandle handle(String view) {
    JsonNode h = json(call(subject(view, "handle"), new byte[0], "application/json"));
    return new NativeHandle(h.path("kind").asString(""), h.path("handle").asLong());
  }

  // ---- feature dock ----

  /**
   * Where an embedded view sits in its window ({@code parent}, {@code parentWindow} or adopted):
   * logical pixels of that window's scale, from the top left of its client area (feature {@code dock}).
   */
  public void place(String view, double x, double y, double width, double height) {
    place(view, x, y, width, height, false);
  }

  /** {@link #place} in physical pixels, as a toolkit that knows its window's pixels gives them. */
  public void placePhysical(String view, int x, int y, int width, int height) {
    place(view, x, y, width, height, true);
  }

  private void place(String view, double x, double y, double width, double height, boolean physical) {
    if (width < 0 || height < 0) throw new IllegalArgumentException("width and height must not be negative");
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("x", x).put("y", y).put("width", width).put("height", height);
    if (physical) body.put("physical", true);
    call(subject(view, "place"), bytes(body), "application/json");
  }

  /** An embedded view above the others in its window (feature {@code dock}). */
  public void front(String view) {
    call(subject(view, "front"), new byte[0], "application/json");
  }

  /** An embedded view a person moves and sizes inside its window, as an MDI child; its moves are reported (feature {@code dock}). */
  public void floating(String view, boolean floating) {
    call(subject(view, "floating"), text(Boolean.toString(floating)), "text/plain");
  }

  /**
   * Moves window view {@code other} into {@code host}'s window at the bounds given (logical pixels),
   * its page running on; its own window goes without a {@code closed}, and {@link
   * io.joshuasalcedo.swafx.webview.event.ViewReparented} follows (feature {@code dock}; Windows).
   */
  public void adopt(String host, String other, double x, double y, double width, double height) {
    if (!Frame.validToken(other)) throw new IllegalArgumentException("not a view id: " + other);
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("view", other).put("x", x).put("y", y).put("width", width)
        .put("height", height);
    call(subject(host, "adopt"), bytes(body), "application/json");
  }

  /** Takes an embedded (or adopted) view out into a window of its own, {@code width} × {@code height} at x, y (feature {@code dock}; Windows). */
  public void detach(String view, String title, double x, double y, double width, double height) {
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("title", title).put("x", x).put("y", y).put("width", width)
        .put("height", height);
    call(subject(view, "detach"), bytes(body), "application/json");
  }

  /** {@link #detach} into a window that follows the mouse until it is let go, as a tab torn off (feature {@code dock}; Windows). */
  public void detachFollowingCursor(String view, String title, double width, double height) {
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("title", title).put("width", width).put("height", height)
        .put("followCursor", true);
    call(subject(view, "detach"), bytes(body), "application/json");
  }

  /**
   * Re-owns an open owned window (opened with {@link WindowOptions#ownerWindow}) to a new owner, its
   * native handle (HWND), keeping its page: a host moves it between its windows (a detached MDI frame,
   * say) without the view being recreated. Place it again after with {@link #bounds} (feature {@code
   * dock}; Windows). {@code 400} for a view that is embedded and has no window of its own.
   */
  public void setOwner(String view, long ownerWindow) {
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("ownerWindow", ownerWindow);
    call(subject(view, "set-owner"), bytes(body), "application/json");
  }

  /** Where a window's client area is on the screen, physical pixels, and its scale (feature {@code dock}). */
  public ClientArea clientArea(String view) {
    JsonNode c = json(call(subject(view, "client"), new byte[0], "application/json"));
    return new ClientArea(c.path("x").asInt(), c.path("y").asInt(), c.path("width").asInt(), c.path("height").asInt(),
        c.path("scale").asDouble(1));
  }

  /** Where the pointer is (feature {@code dock}). */
  public Cursor cursor() {
    JsonNode c = json(call("app.cursor", new byte[0], "application/json"));
    return new Cursor(c.path("x").asDouble(), c.path("y").asDouble(), c.path("physicalX").asDouble(),
        c.path("physicalY").asDouble(), c.path("scale").asDouble(1));
  }

  /**
   * Which of the app's windows (views of their own) is at a screen point, in physical pixels, as the
   * system stacks them; with {@code except} (the window being dragged), the first below it. Empty
   * when none of the app's is there (feature {@code dock}; Windows).
   */
  public Optional<String> windowAt(double physicalX, double physicalY, @org.jspecify.annotations.Nullable String except) {
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("x", physicalX).put("y", physicalY);
    if (except != null) body.put("except", except);
    JsonNode view = json(call("app.window-at", bytes(body), "application/json")).path("view");
    return view.isString() ? Optional.of(view.asString()) : Optional.empty();
  }

  // ---- feature bridge ----

  /**
   * Pushes {@code data} (written as JSON) to the page's listeners of {@code topic} ({@code
   * listen('orders.updated', handler)}): small pushes are delivered by script, large ones over the
   * custom protocol, all in the order sent. Returns once the native side has it; a page that is not
   * listening drops it (feature {@code bridge}).
   */
  public void emit(String view, String topic, @org.jspecify.annotations.Nullable Object data) {
    if (!Frame.validSubject(topic)) throw new IllegalArgumentException("not a topic: dot-separated words of letters, digits, - and _");
    byte[] json = data instanceof JsonNode node ? bytes(node) : JSON.writeValueAsBytes(data);
    call(subject(view, "emit." + topic), json, "application/json");
  }

  /** The keys the window answers itself from now on (see {@link WindowOptions#shortcuts}; feature {@code bridge}). */
  public void shortcuts(String view, List<String> shortcuts) {
    var list = JsonNodeFactory.instance.arrayNode();
    shortcuts.forEach(list::add);
    call(subject(view, "shortcuts"), bytes(list), "application/json");
  }

  /**
   * Draws {@code frame} on the page's {@code <canvas id="canvas">} (a 2d one), and returns once it,
   * or a later picture, is on it: true, or false when a later one took its place first (feature {@code bridge}).
   *
   * @throws io.joshuasalcedo.swafx.webview.exception.WebviewNotFoundException if the page has no such canvas
   */
  public boolean drawFrame(String view, String canvas, io.joshuasalcedo.swafx.webview.bridge.CanvasFrame frame) {
    if (!canvas.matches("[A-Za-z0-9_-]{1,64}")) throw new IllegalArgumentException("not a canvas id (letters, digits, - and _): " + canvas);
    String subject = subject(view, "frame." + canvas);
    Frame message = Frame.of(subject)
        .with("Format", frame.format().name().toLowerCase(java.util.Locale.ROOT))
        .with("Width", Integer.toString(frame.width()))
        .with("Height", Integer.toString(frame.height()));
    return json(callFrame(subject, message, frame.bytes())).path("drawn").asBoolean(false);
  }

  private Reply callFrame(String subject, Frame headers, byte[] payload) {
    try {
      return channel.request(headers, payload, "application/octet-stream", timeout).get().orThrow(subject);
    } catch (ExecutionException | CompletionException e) {
      Throwable cause = e.getCause();
      if (cause instanceof WebviewException webview) throw webview;
      throw new WebviewException(subject + " failed: " + (cause == null ? e : cause).getClass().getName(), cause);
    } catch (CancellationException e) {
      throw new WebviewException(subject + " was cancelled", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new WebviewException(subject + " was interrupted", e);
    }
  }

  // ---- feature devtools ----

  /**
   * Opens ({@code true}) or closes ({@code false}) the developer tools of a window opened with
   * {@code devtools(true)}, or with null only asks. Whether they are open; empty on Windows, which
   * cannot tell (feature {@code devtools}).
   */
  public Optional<Boolean> devtools(String view, @org.jspecify.annotations.Nullable Boolean open) {
    byte[] body = open == null ? new byte[0] : bytes(JsonNodeFactory.instance.objectNode().put("open", open));
    JsonNode reply = json(call(subject(view, "devtools"), body, "application/json")).path("open");
    return reply.isBoolean() ? Optional.of(reply.asBoolean()) : Optional.empty();
  }

  // ---- feature cookie-store ----

  /** Every cookie of the view's browser profile, whatever site. Values are credentials (feature {@code cookie-store}). */
  public List<WebviewCookie> allCookies(String view) {
    return cookieList(call(subject(view, "cookies.all"), new byte[0], "application/json"));
  }

  /** Sets a cookie in the view's profile; its domain is the page's unless given (feature {@code cookie-store}). */
  public void setCookie(String view, CookieSpec cookie) {
    call(subject(view, "cookies.set"), bytes(cookie.toJson()), "application/json");
  }

  /** Deletes the cookie with the spec's name, domain and path (feature {@code cookie-store}). */
  public void deleteCookie(String view, CookieSpec cookie) {
    call(subject(view, "cookies.delete"), bytes(cookie.toJson()), "application/json");
  }

  // ---- feature navigation ----

  public void reload(String view) {
    call(subject(view, "reload"), new byte[0], "application/json");
  }

  public void back(String view) {
    call(subject(view, "back"), new byte[0], "application/json");
  }

  public void forward(String view) {
    call(subject(view, "forward"), new byte[0], "application/json");
  }

  /** Opens the system's print dialog for the page (feature {@code navigation}). */
  public void print(String view) {
    call(subject(view, "print"), new byte[0], "application/json");
  }

  /** Clears the profile's cookies, storage and cache (feature {@code navigation}). */
  public void clearBrowsingData(String view) {
    call(subject(view, "clear-browsing-data"), new byte[0], "application/json");
  }

  /** The page's zoom: 1 is 100% (feature {@code navigation}). */
  public void zoom(String view, double zoom) {
    if (!(zoom > 0) || Double.isInfinite(zoom)) throw new IllegalArgumentException("a zoom is a number above 0");
    call(subject(view, "zoom"), text(Double.toString(zoom)), "text/plain");
  }

  /** Changes an open window's settings: what {@code change} sets (feature {@code navigation}). */
  public void window(String view, WindowChange change) {
    call(subject(view, "window"), bytes(change.toJson()), "application/json");
  }

  /** The taskbar button's progress (feature {@code navigation}). */
  public void progress(String view, Progress progress) {
    ObjectNode body = JsonNodeFactory.instance.objectNode().put("state", progress.state().name().toLowerCase(java.util.Locale.ROOT));
    if (progress.value() != null) body.put("value", progress.value());
    call(subject(view, "progress"), bytes(body), "application/json");
  }

  // ---- events ----

  /** Each view that closes ({@code view.<view>.closed}), by the user or {@link #close}: its id. */
  public Subscription onViewClosed(Consumer<String> listener) {
    Objects.requireNonNull(listener, "listener");
    return channel.subscribe("view.", event -> {
      String[] tokens = event.subject().split("\\.");
      if (tokens.length == 3 && tokens[2].equals("closed")) listener.accept(tokens[1]);
    });
  }

  /**
   * Every view event of kind {@code type} ({@link io.joshuasalcedo.swafx.webview.event.Resized}, {@link
   * io.joshuasalcedo.swafx.webview.event.Closed}, …; {@code WebviewEvent.class} for all), in the order the native
   * side sent them, on the runtime's event thread.
   */
  public <T extends WebviewEvent> Subscription on(Class<T> type, Consumer<? super T> listener) {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(listener, "listener");
    return channel.subscribe("view.", event -> WebviewEvents.decode(event).filter(type::isInstance).map(type::cast)
        .ifPresent(listener));
  }

  /** {@link #on} for one view's events. */
  public <T extends WebviewEvent> Subscription on(String view, Class<T> type, Consumer<? super T> listener) {
    subject(view, "on");
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(listener, "listener");
    return channel.subscribe("view." + view + ".", event -> WebviewEvents.decode(event)
        .filter(e -> e.view().equals(view)).filter(type::isInstance).map(type::cast).ifPresent(listener));
  }

  /** The native side's log records ({@code app.log}), which the runtime also logs through slf4j. */
  public Subscription onLog(Consumer<NativeLogRecord> listener) {
    Objects.requireNonNull(listener, "listener");
    return channel.subscribe("app.log", event -> {
      if (!event.subject().equals("app.log")) return;
      JsonNode record = JSON.readTree(event.payload());
      listener.accept(new NativeLogRecord(record.path("level").asString("info"),
          record.path("target").asString(""), record.path("message").asString("")));
    });
  }

  // ---- plumbing ----

  private static String subject(String view, String action) {
    if (!Frame.validToken(view)) throw new IllegalArgumentException("not a view id: a view id is one subject token, e.g. wv-1");
    return "view." + view + "." + action;
  }

  private Reply call(String subject, byte[] payload, String contentType) {
    return call(subject, payload, contentType, timeout);
  }

  private Reply call(String subject, byte[] payload, String contentType, Duration timeout) {
    try {
      return channel.request(subject, payload, contentType, timeout).get().orThrow(subject);
    } catch (ExecutionException | CompletionException e) {
      Throwable cause = e.getCause();
      if (cause instanceof WebviewException webview) throw webview;
      throw new WebviewException(subject + " failed: " + (cause == null ? e : cause).getClass().getName(), cause);
    } catch (CancellationException e) {
      throw new WebviewException(subject + " was cancelled", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new WebviewException(subject + " was interrupted", e);
    }
  }

  private static JsonNode json(Reply reply) {
    if (reply.payload().length == 0) return JsonNodeFactory.instance.nullNode();
    try {
      return JSON.readTree(reply.payload());
    } catch (JacksonException e) {
      // Never the body: it may carry credentials.
      throw new WebviewException("the native side answered with a body that is not JSON");
    }
  }

  private static byte[] text(String value) {
    return Objects.requireNonNull(value).getBytes(StandardCharsets.UTF_8);
  }

  private static byte[] bytes(JsonNode json) {
    return JSON.writeValueAsBytes(json);
  }
}
