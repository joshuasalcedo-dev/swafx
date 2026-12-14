package io.joshuasalcedo.swafx.webview.client;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * What {@link WebviewClient#state} changes in a window ({@code view.<view>.state}, feature {@code
 * window}): only what is set; the rest stays as it is.
 *
 * <pre>{@code client.state(view, StateChange.create().maximized(true).alwaysOnTop(false));}</pre>
 */
public final class StateChange {

  private @Nullable Boolean minimized;
  private @Nullable Boolean maximized;
  private @Nullable Boolean fullscreen;
  private @Nullable Boolean alwaysOnTop;
  private @Nullable Boolean resizable;

  private StateChange() {}

  public static StateChange create() {
    return new StateChange();
  }

  public StateChange minimized(boolean on) {
    this.minimized = on;
    return this;
  }

  public StateChange maximized(boolean on) {
    this.maximized = on;
    return this;
  }

  public StateChange fullscreen(boolean on) {
    this.fullscreen = on;
    return this;
  }

  public StateChange alwaysOnTop(boolean on) {
    this.alwaysOnTop = on;
    return this;
  }

  public StateChange resizable(boolean on) {
    this.resizable = on;
    return this;
  }

  ObjectNode toJson() {
    ObjectNode json = JsonNodeFactory.instance.objectNode();
    if (minimized != null) json.put("minimized", minimized);
    if (maximized != null) json.put("maximized", maximized);
    if (fullscreen != null) json.put("fullscreen", fullscreen);
    if (alwaysOnTop != null) json.put("alwaysOnTop", alwaysOnTop);
    if (resizable != null) json.put("resizable", resizable);
    return json;
  }

  @Override
  public String toString() {
    return "StateChange" + toJson();
  }
}
