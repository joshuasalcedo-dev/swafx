package io.joshuasalcedo.swafx.webview.client;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * An open window's settings to change ({@link WebviewClient#window}, {@code view.<view>.window},
 * feature {@code navigation}): only what is set changes. The native side checks the whole change
 * before it makes any of it.
 */
public final class WindowChange {

  /** How the taskbar button asks for attention until the app has the focus. */
  public enum Attention {
    CRITICAL,
    INFORMATIONAL,
    NONE
  }

  private final ObjectNode json = JsonNodeFactory.instance.objectNode();

  private WindowChange() {}

  public static WindowChange create() {
    return new WindowChange();
  }

  public WindowChange decorations(boolean on) {
    json.put("decorations", on);
    return this;
  }

  /** The frame's border colour (Windows 11); null for the system's own again. */
  public WindowChange borderColor(int @Nullable [] rgb) {
    if (rgb != null && rgb.length != 3) throw new IllegalArgumentException("a border colour is {r, g, b}");
    var array = json.putArray("borderColor");
    if (rgb != null) for (int c : rgb) array.add(byteValue(c));
    return this;
  }

  /** The largest inner size, logical pixels; 0 by 0 takes the limit off. */
  public WindowChange maxSize(double width, double height) {
    json.put("maxWidth", width).put("maxHeight", height);
    return this;
  }

  public WindowChange minimizable(boolean on) {
    json.put("minimizable", on);
    return this;
  }

  public WindowChange maximizable(boolean on) {
    json.put("maximizable", on);
    return this;
  }

  public WindowChange closable(boolean on) {
    json.put("closable", on);
    return this;
  }

  /** No taskbar button (Windows, Linux). */
  public WindowChange skipTaskbar(boolean on) {
    json.put("skipTaskbar", on);
    return this;
  }

  public WindowChange allWorkspaces(boolean on) {
    json.put("allWorkspaces", on);
    return this;
  }

  /** Kept out of screenshots and screen sharing. */
  public WindowChange contentProtection(boolean on) {
    json.put("contentProtection", on);
    return this;
  }

  public WindowChange focusable(boolean on) {
    json.put("focusable", on);
    return this;
  }

  /** The drop shadow of a window without decorations (Windows). */
  public WindowChange shadow(boolean on) {
    json.put("shadow", on);
    return this;
  }

  public WindowChange backgroundColor(int r, int g, int b, int a) {
    json.putArray("backgroundColor").add(byteValue(r)).add(byteValue(g)).add(byteValue(b)).add(byteValue(a));
    return this;
  }

  public WindowChange attention(Attention attention) {
    json.put("attention", attention.name().toLowerCase(java.util.Locale.ROOT));
    return this;
  }

  private static int byteValue(int c) {
    if (c < 0 || c > 255) throw new IllegalArgumentException("a colour component is 0 to 255");
    return c;
  }

  ObjectNode toJson() {
    return json.deepCopy();
  }

  @Override
  public String toString() {
    return "WindowChange" + json;
  }
}
