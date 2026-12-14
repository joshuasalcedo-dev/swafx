package io.joshuasalcedo.swafx.webview.client;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.webview.event.CloseRequested;
import io.joshuasalcedo.swafx.webview.event.Closed;
import io.joshuasalcedo.swafx.webview.event.FileDrop;
import io.joshuasalcedo.swafx.webview.event.Focused;
import io.joshuasalcedo.swafx.webview.event.Moved;
import io.joshuasalcedo.swafx.webview.event.PageLoad;
import io.joshuasalcedo.swafx.webview.event.Resized;
import io.joshuasalcedo.swafx.webview.event.TitleChanged;
import io.joshuasalcedo.swafx.webview.event.WebviewEvent;
import io.joshuasalcedo.swafx.webview.event.WindowState;
import io.joshuasalcedo.swafx.webview.runtime.Subscription;
import tools.jackson.databind.JsonNode;

/**
 * One view, by id ({@link WebviewClient#view}): each call goes straight to the client with this id.
 * Stateless: it caches nothing, keeps no future of its own, and stays usable (each call then fails
 * with {@link io.joshuasalcedo.swafx.webview.exception.WebviewNotFoundException}) after its window closed. Two
 * handles on one id are equal.
 */
public final class View {

  private final WebviewClient client;
  private final String id;

  View(WebviewClient client, String id) {
    this.client = Objects.requireNonNull(client, "client");
    this.id = Objects.requireNonNull(id, "id");
  }

  public String id() {
    return id;
  }

  public WebviewClient client() {
    return client;
  }

  // ---- the page ----

  public void navigate(String url) {
    client.navigate(id, url);
  }

  public void loadHtml(String html) {
    client.loadHtml(id, html);
  }

  public JsonNode eval(String script) {
    return client.eval(id, script);
  }

  public List<WebviewCookie> cookies(String url) {
    return client.cookies(id, url);
  }

  // ---- the window ----

  public void title(String title) {
    client.title(id, title);
  }

  public void size(double width, double height) {
    client.size(id, width, height);
  }

  public void position(double x, double y) {
    client.position(id, x, y);
  }

  public void bounds(int x, int y, int width, int height) {
    client.bounds(id, x, y, width, height);
  }

  public void show() {
    client.show(id);
  }

  public void hide() {
    client.hide(id);
  }

  public void focus() {
    client.focus(id);
  }

  public void close() {
    client.close(id);
  }

  public void state(StateChange change) {
    client.state(id, change);
  }

  public void minSize(double width, double height) {
    client.minSize(id, width, height);
  }

  public Geometry geometry() {
    return client.geometry(id);
  }

  public List<Monitor> monitors() {
    return client.monitors(id);
  }

  public void theme(Theme theme) {
    client.theme(id, theme);
  }

  public NativeHandle handle() {
    return client.handle(id);
  }

  public Optional<Boolean> devtools(@Nullable Boolean open) {
    return client.devtools(id, open);
  }

  public List<WebviewCookie> allCookies() {
    return client.allCookies(id);
  }

  public void setCookie(CookieSpec cookie) {
    client.setCookie(id, cookie);
  }

  public void deleteCookie(CookieSpec cookie) {
    client.deleteCookie(id, cookie);
  }

  public void reload() {
    client.reload(id);
  }

  public void back() {
    client.back(id);
  }

  public void forward() {
    client.forward(id);
  }

  public void print() {
    client.print(id);
  }

  public void clearBrowsingData() {
    client.clearBrowsingData(id);
  }

  public void zoom(double zoom) {
    client.zoom(id, zoom);
  }

  public void window(WindowChange change) {
    client.window(id, change);
  }

  public void progress(Progress progress) {
    client.progress(id, progress);
  }

  public void place(double x, double y, double width, double height) {
    client.place(id, x, y, width, height);
  }

  public void placePhysical(int x, int y, int width, int height) {
    client.placePhysical(id, x, y, width, height);
  }

  public ClientArea clientArea() {
    return client.clientArea(id);
  }

  public void front() {
    client.front(id);
  }

  public void floating(boolean floating) {
    client.floating(id, floating);
  }

  /** Moves window view {@code other} into this view's window. */
  public void adopt(View other, double x, double y, double width, double height) {
    client.adopt(id, other.id(), x, y, width, height);
  }

  public void detach(String title, double x, double y, double width, double height) {
    client.detach(id, title, x, y, width, height);
  }

  public void emit(String topic, @Nullable Object data) {
    client.emit(id, topic, data);
  }

  public boolean drawFrame(String canvas, io.joshuasalcedo.swafx.webview.bridge.CanvasFrame frame) {
    return client.drawFrame(id, canvas, frame);
  }

  public void shortcuts(List<String> shortcuts) {
    client.shortcuts(id, shortcuts);
  }

  // ---- its events ----

  public <T extends WebviewEvent> Subscription on(Class<T> type, Consumer<? super T> listener) {
    return client.on(id, type, listener);
  }

  public Subscription onClosed(Consumer<? super Closed> listener) {
    return on(Closed.class, listener);
  }

  public Subscription onCloseRequested(Consumer<? super CloseRequested> listener) {
    return on(CloseRequested.class, listener);
  }

  public Subscription onResized(Consumer<? super Resized> listener) {
    return on(Resized.class, listener);
  }

  public Subscription onMoved(Consumer<? super Moved> listener) {
    return on(Moved.class, listener);
  }

  public Subscription onFocused(Consumer<? super Focused> listener) {
    return on(Focused.class, listener);
  }

  public Subscription onWindowState(Consumer<? super WindowState> listener) {
    return on(WindowState.class, listener);
  }

  public Subscription onFileDrop(Consumer<? super FileDrop> listener) {
    return on(FileDrop.class, listener);
  }

  public Subscription onPageLoad(Consumer<? super PageLoad> listener) {
    return on(PageLoad.class, listener);
  }

  public Subscription onReparented(Consumer<? super io.joshuasalcedo.swafx.webview.event.ViewReparented> listener) {
    return on(io.joshuasalcedo.swafx.webview.event.ViewReparented.class, listener);
  }

  public Subscription onMove(Consumer<? super io.joshuasalcedo.swafx.webview.event.WindowMove> listener) {
    return on(io.joshuasalcedo.swafx.webview.event.WindowMove.class, listener);
  }

  public Subscription onShortcut(Consumer<? super io.joshuasalcedo.swafx.webview.event.Shortcut> listener) {
    return on(io.joshuasalcedo.swafx.webview.event.Shortcut.class, listener);
  }

  public Subscription onTitleChanged(Consumer<? super TitleChanged> listener) {
    return on(TitleChanged.class, listener);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof View that && id.equals(that.id) && client == that.client;
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  @Override
  public String toString() {
    return "View[" + id + "]";
  }
}
