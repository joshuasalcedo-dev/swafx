package io.joshuasalcedo.swafx.webview.event;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import io.joshuasalcedo.swafx.webview.client.Theme;
import io.joshuasalcedo.swafx.webview.runtime.Event;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns the native side's {@code view.<view>.*} events (PROTOCOL.md §2.2) into {@link WebviewEvent}
 * records. Anything else (replies, {@code app.log}, an extension's events, a kind this version does
 * not know, a payload that is not what the protocol says) is empty: never an exception.
 */
public final class WebviewEvents {

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private WebviewEvents() {}

  /** The record for {@code event}; empty when it is not a view event this version knows. */
  public static Optional<WebviewEvent> decode(Event event) {
    String[] tokens = event.subject().split("\\.");
    if (tokens.length != 3 || !tokens[0].equals("view")) return Optional.empty();
    String view = tokens[1];
    try {
      JsonNode body = event.payload().length == 0 ? JSON.createObjectNode() : JSON.readTree(event.payload());
      return Optional.ofNullable(switch (tokens[2]) {
        case "closed" -> new Closed(view);
        case "close-requested" -> new CloseRequested(view);
        case "resized" -> new Resized(view, number(body, "width"), number(body, "height"));
        case "moved" -> new Moved(view, number(body, "x"), number(body, "y"));
        case "focused" -> new Focused(view, flag(body, "focused"));
        case "scale" -> new ScaleChanged(view, number(body, "scale"));
        case "system-theme" -> new SystemThemeChanged(view, Theme.ofWire(text(body, "theme")));
        case "window-state" -> new WindowState(view, flag(body, "minimized"), flag(body, "maximized"), flag(body, "fullscreen"));
        case "file-drop" -> new FileDrop(view, FileDrop.Kind.valueOf(upper(text(body, "kind"))), paths(body.path("paths")),
            (int) number(body, "x"), (int) number(body, "y"));
        case "page-load" -> new PageLoad(view, PageLoad.State.valueOf(upper(text(body, "state"))), text(body, "url"));
        case "title-changed" -> new TitleChanged(view, text(body, "title"));
        case "new-window" -> new NewWindowRequested(view, text(body, "url"));
        case "download" -> new Download(view, Download.State.valueOf(upper(text(body, "state"))), text(body, "url"),
            body.path("path").isString() ? Path.of(body.path("path").asString()) : null);
        case "reparented" -> new ViewReparented(view, body.path("host").isString() ? body.path("host").asString() : null);
        case "move" -> new WindowMove(view, WindowMove.Phase.valueOf(upper(text(body, "phase"))), (int) number(body, "x"),
            (int) number(body, "y"), (int) number(body, "width"), (int) number(body, "height"), (int) number(body, "cursorX"),
            (int) number(body, "cursorY"), flag(body, "ctrl"), flag(body, "shift"), flag(body, "alt"));
        case "shortcut" -> new Shortcut(view, text(body, "shortcut"));
        default -> null;
      });
    } catch (JacksonException | IllegalArgumentException | MissingField e) {
      // Never the payload: it may carry URLs and paths.
      return Optional.empty();
    }
  }

  /** The origin of {@code url} ({@code https://example.com}), for printing; {@code <url>} when it has none. */
  static String origin(String url) {
    try {
      URI uri = URI.create(url);
      if (uri.getScheme() == null || uri.getRawAuthority() == null) return "<url>";
      return uri.getScheme() + "://" + uri.getRawAuthority();
    } catch (IllegalArgumentException e) {
      return "<url>";
    }
  }

  private static final class MissingField extends RuntimeException {
    MissingField() {
      super(null, null, false, false);
    }
  }

  private static double number(JsonNode body, String field) {
    JsonNode value = body.path(field);
    if (!value.isNumber()) throw new MissingField();
    return value.asDouble();
  }

  private static boolean flag(JsonNode body, String field) {
    JsonNode value = body.path(field);
    if (!value.isBoolean()) throw new MissingField();
    return value.asBoolean();
  }

  private static String text(JsonNode body, String field) {
    JsonNode value = body.path(field);
    if (!value.isString()) throw new MissingField();
    return value.asString();
  }

  private static String upper(String wire) {
    return wire.toUpperCase(java.util.Locale.ROOT);
  }

  private static List<Path> paths(JsonNode list) {
    if (!list.isArray()) throw new MissingField();
    List<Path> paths = new ArrayList<>();
    for (JsonNode path : list) paths.add(Path.of(path.asString()));
    return paths;
  }
}
