package io.joshuasalcedo.swafx.webview.client;

import java.nio.file.Path;
import java.util.Base64;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * The options of a new window ({@code app.open}, PROTOCOL.md §5.1). Unset options take the native
 * side's defaults: title {@code "WebView"}, 1024×768 logical pixels, resizable and decorated, no
 * devtools, visible. {@code capture} is not offered: this port of the runtime ignores it.
 *
 * <p>Options marked with a Cargo feature ({@code window}, {@code navigation}) need a library built
 * with it ({@code swaswa_webview} has them all); one built without refuses them with {@link
 * io.joshuasalcedo.swafx.webview.exception.WebviewBadRequestException}. Only what was set is sent.
 *
 * <p>{@link #toString()} never shows the page, the data directory (a profile path), the script or
 * the icon.
 */
public final class WindowOptions {

  /** §5.1: an icon is a PNG of at most this many bytes. */
  public static final int MAX_ICON_BYTES = 1024 * 1024;

  private @Nullable String url;
  private @Nullable String html;
  private @Nullable String title;
  private @Nullable Double width;
  private @Nullable Double height;
  private @Nullable Boolean resizable;
  private @Nullable Boolean decorations;
  private @Nullable Boolean devtools;
  private @Nullable Boolean visible;
  private @Nullable String initializationScript;
  private @Nullable Path dataDirectory;
  private @Nullable Long ownerWindow;
  private byte @Nullable [] icon;
  private @Nullable Double minWidth;
  private @Nullable Double minHeight;
  private @Nullable Boolean maximized;
  private @Nullable Boolean fullscreen;
  private @Nullable Boolean alwaysOnTop;
  private @Nullable Boolean confirmClose;
  private @Nullable Theme theme;
  private @Nullable Boolean fileDrop;
  private @Nullable Double x;
  private @Nullable Double y;
  private @Nullable String userAgent;
  private @Nullable NewWindows newWindows;
  private @Nullable Boolean downloads;
  private @Nullable Boolean transparent;
  private int @Nullable [] backgroundColor;
  private @Nullable String parent;
  private @Nullable String owner;
  private @Nullable Long parentWindow;
  private java.util.@Nullable List<String> origins;
  private @Nullable String assets;
  private java.util.@Nullable List<String> navigation;
  private java.util.@Nullable List<String> shortcuts;

  /** What a link to a new window ({@code target=_blank}, {@code window.open}) does (feature {@code navigation}). */
  public enum NewWindows {
    /** The system's browser opens it (http, https and mailto links only); the page stays. */
    BROWSER,
    /** Nothing opens. */
    DENY,
    /** Nothing opens; Java hears {@link io.joshuasalcedo.swafx.webview.event.NewWindowRequested} and decides. */
    JAVA
  }

  private WindowOptions() {}

  public static WindowOptions create() {
    return new WindowOptions();
  }

  /** A window showing {@code url}. */
  public static WindowOptions url(String url) {
    return create().withUrl(url);
  }

  /** A window showing {@code html} (used when there is no URL). */
  public static WindowOptions html(String html) {
    return create().withHtml(html);
  }

  public WindowOptions withUrl(String url) {
    this.url = url;
    return this;
  }

  public WindowOptions withHtml(String html) {
    this.html = html;
    return this;
  }

  public WindowOptions title(String title) {
    this.title = title;
    return this;
  }

  /** The inner size in logical pixels. */
  public WindowOptions size(double width, double height) {
    if (!(width > 0) || !(height > 0)) throw new IllegalArgumentException("a window's size must be positive");
    this.width = width;
    this.height = height;
    return this;
  }

  public WindowOptions resizable(boolean resizable) {
    this.resizable = resizable;
    return this;
  }

  /** False removes the title bar and borders. */
  public WindowOptions decorations(boolean decorations) {
    this.decorations = decorations;
    return this;
  }

  public WindowOptions devtools(boolean devtools) {
    this.devtools = devtools;
    return this;
  }

  /** False opens a hidden window: it exists, loads its page, but is not shown (§5.1 {@code headless}). */
  public WindowOptions visible(boolean visible) {
    this.visible = visible;
    return this;
  }

  /** A script run in every page of the window, before the page's own. */
  public WindowOptions initializationScript(String script) {
    this.initializationScript = script;
    return this;
  }

  /** The profile (cookies, storage) the webview keeps; an absolute directory, created if missing. */
  public WindowOptions dataDirectory(Path directory) {
    if (!directory.isAbsolute()) throw new IllegalArgumentException("dataDirectory must be absolute");
    this.dataDirectory = directory;
    return this;
  }

  /** The native handle (HWND, Windows) of the window that owns this one. */
  public WindowOptions ownerWindow(long handle) {
    this.ownerWindow = handle;
    return this;
  }

  /** The window's icon, a PNG of at most {@link #MAX_ICON_BYTES}; one that is not a PNG is ignored by the native side. */
  public WindowOptions icon(byte[] png) {
    if (png.length > MAX_ICON_BYTES) throw new IllegalArgumentException("an icon is at most " + MAX_ICON_BYTES + " bytes");
    this.icon = png.clone();
    return this;
  }

  /** The smallest inner size the user can resize it to, logical pixels (feature {@code window}). */
  public WindowOptions minSize(double width, double height) {
    if (!(width > 0) || !(height > 0)) throw new IllegalArgumentException("a window's min size must be positive");
    this.minWidth = width;
    this.minHeight = height;
    return this;
  }

  /** Opens maximized (feature {@code window}). */
  public WindowOptions maximized(boolean maximized) {
    this.maximized = maximized;
    return this;
  }

  /** Opens fullscreen, borderless on its monitor (feature {@code window}). */
  public WindowOptions fullscreen(boolean fullscreen) {
    this.fullscreen = fullscreen;
    return this;
  }

  /** Stays above other windows (feature {@code window}). */
  public WindowOptions alwaysOnTop(boolean alwaysOnTop) {
    this.alwaysOnTop = alwaysOnTop;
    return this;
  }

  /**
   * True: the close button asks instead of closing ({@link io.joshuasalcedo.swafx.webview.event.CloseRequested});
   * Java closes the window (feature {@code window}).
   */
  public WindowOptions confirmClose(boolean confirmClose) {
    this.confirmClose = confirmClose;
    return this;
  }

  /** The frame's and the page's theme; {@link Theme#SYSTEM} unless set (feature {@code window}). */
  public WindowOptions theme(Theme theme) {
    this.theme = java.util.Objects.requireNonNull(theme, "theme");
    return this;
  }

  /**
   * True: files dropped on the window are reported ({@link io.joshuasalcedo.swafx.webview.event.FileDrop}), not
   * opened by the page (feature {@code window}).
   */
  public WindowOptions fileDrop(boolean fileDrop) {
    this.fileDrop = fileDrop;
    return this;
  }

  /** The outer position, logical pixels; the system places it unless set (feature {@code window}). */
  public WindowOptions position(double x, double y) {
    this.x = x;
    this.y = y;
    return this;
  }

  /** The user agent the page sees and sends; the engine's own unless set (feature {@code navigation}). */
  public WindowOptions userAgent(String userAgent) {
    this.userAgent = java.util.Objects.requireNonNull(userAgent, "userAgent");
    return this;
  }

  /** What a link to a new window does; the engine's own behaviour unless set (feature {@code navigation}). */
  public WindowOptions newWindows(NewWindows newWindows) {
    this.newWindows = java.util.Objects.requireNonNull(newWindows, "newWindows");
    return this;
  }

  /**
   * True: downloads go ahead and are reported ({@link io.joshuasalcedo.swafx.webview.event.Download}); false: they
   * are refused. Unless set, the engine's own behaviour: they go ahead, unreported (feature {@code navigation}).
   */
  public WindowOptions downloads(boolean downloads) {
    this.downloads = downloads;
    return this;
  }

  /** See-through where the page is, with a background alpha of 0 (feature {@code window}). */
  public WindowOptions transparent(boolean transparent) {
    this.transparent = transparent;
    return this;
  }

  /** What shows before the page draws, and where it is transparent; 0 to 255 each (feature {@code window}). */
  public WindowOptions backgroundColor(int red, int green, int blue, int alpha) {
    for (int c : new int[] {red, green, blue, alpha}) {
      if (c < 0 || c > 255) throw new IllegalArgumentException("a colour component is 0 to 255");
    }
    this.backgroundColor = new int[] {red, green, blue, alpha};
    return this;
  }

  /**
   * Embeds the webview in view {@code view}'s window instead of opening one, at {@link #position}
   * (default 0, 0) and {@link #size}; move it with {@code place} (feature {@code dock}; Windows and macOS).
   */
  public WindowOptions parent(String view) {
    this.parent = java.util.Objects.requireNonNull(view, "view");
    return this;
  }

  /** View {@code view}'s window owns this one: above it, minimized with it, closed first (feature {@code dock}; Windows). */
  public WindowOptions owner(String view) {
    this.owner = java.util.Objects.requireNonNull(view, "view");
    return this;
  }

  /**
   * Embeds the webview in another toolkit's window by its native handle (an HWND, e.g. a JavaFX
   * stage's), at {@link #position} in its client area (logical pixels, its scale) and {@link #size}.
   * It is made hidden unless {@code visible(true)} is kept, never takes the focus, and closes ({@code
   * closed}) when that window is destroyed. Nothing waits on the window's own thread (feature {@code
   * dock}; Windows).
   */
  public WindowOptions parentWindow(long handle) {
    if (handle == 0) throw new IllegalArgumentException("parentWindow is a window handle, not 0");
    this.parentWindow = handle;
    return this;
  }

  /**
   * The origins whose pages may use the bridge ({@code invoke}, {@code request}, {@code listen}), e.g.
   * {@code https://app.example}; {@code "null"} for HTML the window was given. Unless set: the
   * origin of the window's URL, or {@code null} for its HTML (feature {@code bridge}).
   */
  public WindowOptions origins(String... origins) {
    this.origins = java.util.List.of(origins);
    return this;
  }

  /**
   * The app's own files: the class path directory {@code directory}, served by {@link
   * io.joshuasalcedo.swafx.webview.bridge.PageBridge#assets()} at {@code <base>app/}. Open the window at {@link
   * io.joshuasalcedo.swafx.webview.bridge.Assets#appUrl()} (feature {@code bridge}).
   */
  public WindowOptions assets(String directory) {
    this.assets = java.util.Objects.requireNonNull(directory, "directory");
    return this;
  }

  /**
   * Origins the window's pages may also go to; a link anywhere else opens in the system's browser.
   * {@code "*"} lets it go to any website. Unless set, links go where they go (feature {@code bridge}).
   */
  public WindowOptions navigation(String... origins) {
    this.navigation = java.util.List.of(origins);
    return this;
  }

  /**
   * Keys the window answers itself ({@code "Mod+S"}: Ctrl, or Cmd on macOS): pressed in the page,
   * they do nothing there and Java hears {@link io.joshuasalcedo.swafx.webview.event.Shortcut} (feature {@code bridge}).
   */
  public WindowOptions shortcuts(String... shortcuts) {
    this.shortcuts = java.util.List.of(shortcuts);
    return this;
  }

  /** The {@code app.open} payload: only what was set, so the native side's defaults apply to the rest. */
  ObjectNode toJson() {
    ObjectNode json = JsonNodeFactory.instance.objectNode();
    if (url != null) json.put("url", url);
    if (html != null) json.put("html", html);
    if (title != null) json.put("title", title);
    if (width != null) json.put("width", width);
    if (height != null) json.put("height", height);
    if (resizable != null) json.put("resizable", resizable);
    if (decorations != null) json.put("decorations", decorations);
    if (devtools != null) json.put("devtools", devtools);
    if (visible != null) json.put("headless", !visible);
    if (initializationScript != null) json.put("initializationScript", initializationScript);
    if (dataDirectory != null) json.put("dataDirectory", dataDirectory.toString());
    if (ownerWindow != null) json.put("ownerWindow", ownerWindow);
    if (icon != null) json.put("icon", Base64.getEncoder().encodeToString(icon));
    if (minWidth != null) json.put("minWidth", minWidth).put("minHeight", minHeight);
    if (maximized != null) json.put("maximized", maximized);
    if (fullscreen != null) json.put("fullscreen", fullscreen);
    if (alwaysOnTop != null) json.put("alwaysOnTop", alwaysOnTop);
    if (confirmClose != null) json.put("confirmClose", confirmClose);
    if (theme != null) json.put("theme", theme.wire());
    if (fileDrop != null) json.put("fileDrop", fileDrop);
    if (x != null) json.put("x", x).put("y", y);
    if (userAgent != null) json.put("userAgent", userAgent);
    if (newWindows != null) json.put("newWindows", newWindows.name().toLowerCase(java.util.Locale.ROOT));
    if (downloads != null) json.put("downloads", downloads);
    if (transparent != null) json.put("transparent", transparent);
    if (backgroundColor != null) {
      var color = json.putArray("backgroundColor");
      for (int c : backgroundColor) color.add(c);
    }
    if (parent != null) json.put("parent", parent);
    if (owner != null) json.put("owner", owner);
    if (parentWindow != null) json.put("parentWindow", parentWindow);
    if (origins != null) origins.forEach(json.putArray("origins")::add);
    if (assets != null) json.put("assets", assets);
    if (navigation != null) navigation.forEach(json.putArray("navigation")::add);
    if (shortcuts != null) shortcuts.forEach(json.putArray("shortcuts")::add);
    return json;
  }

  @Override
  public String toString() {
    return "WindowOptions[" + (url != null ? "url" : html != null ? "html" : "blank")
        + (title != null ? ", title=" + title : "") + (visible == Boolean.FALSE ? ", hidden" : "")
        + (dataDirectory != null ? ", dataDirectory=<set>" : "") + "]";
  }
}
