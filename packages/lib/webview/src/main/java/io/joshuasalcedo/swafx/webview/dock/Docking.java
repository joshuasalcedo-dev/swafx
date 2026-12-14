package io.joshuasalcedo.swafx.webview.dock;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.webview.client.ClientArea;
import io.joshuasalcedo.swafx.webview.client.Geometry;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import io.joshuasalcedo.swafx.webview.client.WindowChange;
import io.joshuasalcedo.swafx.webview.client.WindowOptions;
import io.joshuasalcedo.swafx.webview.event.Closed;
import io.joshuasalcedo.swafx.webview.event.ViewReparented;
import io.joshuasalcedo.swafx.webview.event.WebviewEvent;
import io.joshuasalcedo.swafx.webview.event.WindowMove;
import io.joshuasalcedo.swafx.webview.runtime.Subscription;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Windows docked into windows by a person, as IDEs and browsers do: while a window is dragged over another, where it
 * would go shows in that one, and let go there it goes in ({@link WebviewClient#adopt}); with a key held (Ctrl unless
 * set), it stays a window of its own. How it shows is the {@link Style}:
 *
 * <ul>
 *   <li>{@link Style#TARGET_AREA} (the default, as IntelliJ and VS Code): the area it would take lights up: the half
 *       by the edge the pointer is near, or all of it in the middle;
 *   <li>{@link Style#GUIDES} (as Visual Studio): a compass of guides in the middle; it docks only let go on one;
 *   <li>{@link Style#TAB_STRIP} (as a browser's tabs): only let go over the window's strip (a band at its top) it
 *       docks, as a tab.
 * </ul>
 *
 * Each is drawn above all the window has, in a transparent view embedded in it, and gone when the drag is. The host's
 * page also hears where it would go: {@code data-dock-target} on its {@code <html>} ({@code left}, {@code center}, …,
 * or none). Which windows may be docked and which take them, the zones, the key, the colours and what docking does
 * ({@link #onDock}) are the app's to set.
 *
 * <p>Needs the native features {@code dock} (moves, {@code app.window-at}, {@code adopt}, embedding) and {@code
 * window} (transparency, geometry); Windows. A sound for a dock that worked is the app's to play in {@link #onDock}.
 *
 * <pre>{@code
 * Docking docking = Docking.on(client).style(Docking.Style.GUIDES).keepFloatingWith(Docking.Key.SHIFT).start();
 * }</pre>
 */
public final class Docking implements AutoCloseable {

  public enum Style {
    TARGET_AREA,
    GUIDES,
    TAB_STRIP
  }

  /** Where in the host a view goes: all of it, or the half by one edge. */
  public enum Zone {
    CENTER,
    LEFT,
    RIGHT,
    TOP,
    BOTTOM
  }

  /** The key that, held as the window is let go, keeps it floating. */
  public enum Key {
    CTRL,
    SHIFT,
    ALT,
    NONE
  }

  /** A view let go over a zone of a host: where it goes there, in the host's logical pixels. */
  public record Drop(String dragged, String host, Zone zone, double x, double y, double width, double height) {}

  /** A view docked at a side of its host: how far across that side it reaches (0 at the center). */
  record Panel(String view, Zone side, double size) {}

  /** The guides' size and their distance from the middle, logical pixels. */
  static final double GUIDE = 40, GUIDE_STEP = 48;

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final WebviewClient client;
  private Style style = Style.TARGET_AREA;
  private Set<Zone> zones = EnumSet.allOf(Zone.class);
  private Key key = Key.CTRL;
  private String color = "rgba(49, 87, 213, 0.28)";
  private String outline = "#3157d5";
  private double edge = 0.25;
  private double strip = 40;
  private Predicate<String> dockable = v -> true;
  private Predicate<String> host = v -> true;
  private boolean hints = true;
  private boolean hostHighlight = true;
  private boolean settle = true;
  private int[] frame = {0x31, 0x57, 0xd5};
  private boolean grow = true;
  private double share = 0.35;
  private double smallest = 160;
  private BiFunction<Zone, Boolean, @Nullable String> hintText = this::defaultHint;
  private Consumer<Drop> onDock = this::layOut;
  private final Map<String, List<Panel>> panels = new ConcurrentHashMap<>();
  private final Map<String, String> overlays = new ConcurrentHashMap<>(); // host -> its highlight's view
  private final Map<String, Boolean> windows = new ConcurrentHashMap<>();
  private volatile @Nullable String shownOn;
  private volatile @Nullable String framed;
  private @Nullable Subscription subscription;
  private @Nullable Subscription leaving;

  private Docking(WebviewClient client) {
    this.client = Objects.requireNonNull(client, "client");
  }

  public static Docking on(WebviewClient client) {
    return new Docking(client);
  }

  public Docking style(Style style) {
    this.style = Objects.requireNonNull(style);
    return this;
  }

  /** The zones a window may be docked in (all unless set); {@link Style#TAB_STRIP} has its strip only. */
  public Docking zones(Zone first, Zone... more) {
    this.zones = EnumSet.of(first, more);
    return this;
  }

  public Docking keepFloatingWith(Key key) {
    this.key = Objects.requireNonNull(key);
    return this;
  }

  /** The highlight's fill and outline: CSS colours. */
  public Docking highlight(String fill, String outline) {
    this.color = Objects.requireNonNull(fill);
    this.outline = Objects.requireNonNull(outline);
    return this;
  }

  /** How near an edge (a fraction of the host) the pointer docks at that side ({@link Style#TARGET_AREA}; 0.25 unless set). */
  public Docking edge(double fraction) {
    if (fraction <= 0 || fraction > 0.5) throw new IllegalArgumentException("an edge is a fraction above 0, at most 0.5");
    this.edge = fraction;
    return this;
  }

  /** The tab strip's height, logical pixels ({@link Style#TAB_STRIP}; 40 unless set). */
  public Docking tabStrip(double height) {
    this.strip = height;
    return this;
  }

  /** Which views may be docked (all windows unless set). */
  public Docking dockable(Predicate<String> which) {
    this.dockable = Objects.requireNonNull(which);
    return this;
  }

  /** Which views take docked windows in (all windows unless set). */
  public Docking hosts(Predicate<String> which) {
    this.host = Objects.requireNonNull(which);
    return this;
  }

  /** Whether the host's frame is outlined while a window is over it (true unless set; Windows 11 colours the border). */
  public Docking hostHighlight(boolean on) {
    this.hostHighlight = on;
    return this;
  }

  public Docking frameColor(int red, int green, int blue) {
    this.frame = new int[] {red, green, blue};
    return this;
  }

  /** Whether the area a dock took flashes once, settling (true unless set). */
  public Docking settle(boolean on) {
    this.settle = on;
    return this;
  }

  /** Whether a hint says what letting go does (true unless set). */
  public Docking hints(boolean on) {
    this.hints = on;
    return this;
  }

  /** The hint's words: for the zone it would go to (null: none there) and whether the floating key is held. */
  public Docking hintText(BiFunction<Zone, Boolean, @Nullable String> words) {
    this.hintText = Objects.requireNonNull(words);
    return this;
  }

  /** Whether the host grows by a panel docked at its side, so what was in it keeps its size (true unless set). */
  public Docking grow(boolean on) {
    this.grow = on;
    return this;
  }

  /** The most of a host a docked panel takes across its side (0.35 unless set). */
  public Docking panelShare(double fraction) {
    if (fraction <= 0 || fraction >= 1) throw new IllegalArgumentException("a share is a fraction above 0, below 1");
    this.share = fraction;
    return this;
  }

  /** The least a docked panel is across its side, logical pixels (160 unless set). */
  public Docking smallestPanel(double size) {
    this.smallest = size;
    return this;
  }

  /** What docking does: unless set, the view becomes a panel of the host (or its whole page, at the center). */
  public Docking onDock(Consumer<Drop> then) {
    this.onDock = Objects.requireNonNull(then);
    return this;
  }

  /** Starts watching drags of windows. */
  public synchronized Docking start() {
    if (subscription == null) subscription = client.on(WindowMove.class, this::moved);
    return this;
  }

  @Override
  public synchronized void close() {
    if (subscription != null) subscription.close();
    subscription = null;
    if (leaving != null) leaving.close();
    leaving = null;
    overlays.values().forEach(this::closeQuietly);
    overlays.clear();
  }

  private @Nullable String defaultHint(@Nullable Zone zone, boolean held) {
    String keyName = switch (key) {
      case CTRL -> "Ctrl";
      case SHIFT -> "Shift";
      case ALT -> "Alt";
      case NONE -> null;
    };
    if (held) return "Kept floating · let go of " + keyName + " to dock";
    String where = zone == null ? null : switch (zone) {
      case CENTER -> style == Style.TAB_STRIP ? "as a tab" : "here";
      case LEFT -> "on the left";
      case RIGHT -> "on the right";
      case TOP -> "at the top";
      case BOTTOM -> "at the bottom";
    };
    String first = where != null ? "Release to dock " + where
        : style == Style.GUIDES ? "Drop on a guide to dock" : style == Style.TAB_STRIP ? "Drop on the tab strip to dock" : null;
    if (first == null) return null;
    return keyName == null || where == null ? first : first + " · hold " + keyName + " to keep it floating";
  }

  /** Whether a view is a window (not an embedded view, whose moves are inside its window): known once, kept. */
  private boolean window(String view) {
    return windows.computeIfAbsent(view, id -> {
      try {
        client.clientArea(id);
        return true;
      } catch (RuntimeException embedded) {
        return false;
      }
    });
  }

  private boolean keyHeld(WindowMove move) {
    return switch (key) {
      case CTRL -> move.ctrl();
      case SHIFT -> move.shift();
      case ALT -> move.alt();
      case NONE -> false;
    };
  }

  void moved(WindowMove move) { // package-private: tests drive it as a drag would
    String dragged = move.view();
    if (overlays.containsValue(dragged) || !window(dragged) || !dockable.test(dragged)) return;
    Optional<String> under = client.windowAt(move.cursorX(), move.cursorY(), dragged)
        .filter(h -> !h.equals(dragged) && !overlays.containsValue(h) && host.test(h));
    Optional<Drop> drop = under.flatMap(h -> dropAt(dragged, h, move));
    if (move.phase() == WindowMove.Phase.ENDED) {
      hide();
      drop.ifPresent(d -> {
        onDock.accept(d);
        docked(d);
      });
      return;
    }
    if (under.isEmpty()) {
      hide();
      return;
    }
    show(under.get(), drop.orElse(null), keyHeld(move));
  }

  private Optional<Drop> dropAt(String dragged, String host, WindowMove move) {
    if (keyHeld(move)) return Optional.empty(); // kept floating
    ClientArea area = client.clientArea(host);
    double w = area.logicalWidth(), h = area.logicalHeight();
    double x = (move.cursorX() - area.x()) / area.scale(), y = (move.cursorY() - area.y()) / area.scale();
    return zoneAt(style, zones, w, h, x, y, edge, strip).map(zone -> {
      double[] b = zone == Zone.CENTER || style == Style.TAB_STRIP ? bounds(zone, w, h, style == Style.TAB_STRIP ? strip : 0)
          : edgeBounds(zone, w, h, panelSize(dragged, zone, w, h));
      return new Drop(dragged, host, zone, b[0], b[1], b[2], b[3]);
    });
  }

  /** The zone at ({@code x}, {@code y}) in a host {@code w} × {@code h} (logical pixels); empty where none is offered. */
  static Optional<Zone> zoneAt(Style style, Set<Zone> zones, double w, double h, double x, double y, double edge, double strip) {
    if (x < 0 || y < 0 || x >= w || y >= h) return Optional.empty();
    Zone zone = switch (style) {
      case TAB_STRIP -> y < strip ? Zone.CENTER : null;
      case GUIDES -> {
        double cx = w / 2, cy = h / 2;
        Zone hit = null;
        for (Zone z : Zone.values()) {
          double[] g = guide(z, cx, cy);
          if (x >= g[0] && x < g[0] + GUIDE && y >= g[1] && y < g[1] + GUIDE) hit = z;
        }
        yield hit;
      }
      case TARGET_AREA -> {
        double fx = x / w, fy = y / h;
        double left = fx, right = 1 - fx, top = fy, bottom = 1 - fy;
        double nearest = Math.min(Math.min(left, right), Math.min(top, bottom));
        if (nearest >= edge) yield Zone.CENTER;
        yield nearest == left ? Zone.LEFT : nearest == right ? Zone.RIGHT : nearest == top ? Zone.TOP : Zone.BOTTOM;
      }
    };
    if (zone == null) return Optional.empty();
    if (style == Style.TAB_STRIP) return Optional.of(zone);
    return zones.contains(zone) ? Optional.of(zone)
        : style == Style.TARGET_AREA && zones.contains(Zone.CENTER) ? Optional.of(Zone.CENTER) : Optional.empty();
  }

  /** A guide's top-left corner, for a compass around (cx, cy). */
  static double[] guide(Zone zone, double cx, double cy) {
    double half = GUIDE / 2;
    return switch (zone) {
      case CENTER -> new double[] {cx - half, cy - half};
      case LEFT -> new double[] {cx - half - GUIDE_STEP, cy - half};
      case RIGHT -> new double[] {cx - half + GUIDE_STEP, cy - half};
      case TOP -> new double[] {cx - half, cy - half - GUIDE_STEP};
      case BOTTOM -> new double[] {cx - half, cy - half + GUIDE_STEP};
    };
  }

  private double panelSize(String dragged, Zone side, double w, double h) {
    Geometry g = client.geometry(dragged);
    double own = side == Zone.LEFT || side == Zone.RIGHT ? g.width() : g.height();
    double across = side == Zone.LEFT || side == Zone.RIGHT ? w : h;
    return panel(own, across, share, smallest);
  }

  /** A panel's size: {@code own}, at most {@code share} of {@code across}, at least {@code smallest} (if it fits). */
  static double panel(double own, double across, double share, double smallest) {
    return Math.max(Math.min(smallest, across), Math.min(own, across * share));
  }

  /** A strip {@code size} deep along a side of a host {@code w} × {@code h}: x, y, width, height. */
  static double[] edgeBounds(Zone side, double w, double h, double size) {
    return switch (side) {
      case LEFT -> new double[] {0, 0, size, h};
      case RIGHT -> new double[] {w - size, 0, size, h};
      case TOP -> new double[] {0, 0, w, size};
      case BOTTOM -> new double[] {0, h - size, w, size};
      case CENTER -> new double[] {0, 0, w, h};
    };
  }

  /** Where a zone puts a view in a host {@code w} × {@code h}: x, y, width, height (below a tab strip, if any). */
  static double[] bounds(Zone zone, double w, double h, double strip) {
    double top = strip, height = h - strip;
    return switch (zone) {
      case CENTER -> new double[] {0, top, w, height};
      case LEFT -> new double[] {0, top, w / 2, height};
      case RIGHT -> new double[] {w / 2, top, w / 2, height};
      case TOP -> new double[] {0, top, w, height / 2};
      case BOTTOM -> new double[] {0, top + height / 2, w, height / 2};
    };
  }

  /**
   * Where each of a host's panels goes, and what is left for the host's own page, in a host {@code w} × {@code h}:
   * left and right panels the full height, each next one inward; top and bottom ones between them. The bounds of
   * each panel in order, then the room left (x, y, width, height).
   */
  static List<double[]> arrange(List<Panel> panels, double w, double h) {
    double left = 0, right = w, top = 0, bottom = h;
    List<double[]> out = new ArrayList<>();
    for (Panel p : panels) {
      if (p.side() == Zone.LEFT) {
        out.add(new double[] {left, 0, p.size(), h});
        left += p.size();
      } else if (p.side() == Zone.RIGHT) {
        out.add(new double[] {right - p.size(), 0, p.size(), h});
        right -= p.size();
      } else {
        out.add(null);
      }
    }
    for (int i = 0; i < panels.size(); i++) {
      Panel p = panels.get(i);
      if (p.side() == Zone.TOP) {
        out.set(i, new double[] {left, top, right - left, p.size()});
        top += p.size();
      } else if (p.side() == Zone.BOTTOM) {
        out.set(i, new double[] {left, bottom - p.size(), right - left, p.size()});
        bottom -= p.size();
      }
    }
    for (int i = 0; i < panels.size(); i++) {
      if (panels.get(i).side() == Zone.CENTER) out.set(i, new double[] {left, top, right - left, bottom - top});
    }
    out.add(new double[] {left, top, right - left, bottom - top});
    return out;
  }

  /** The host grown by a panel docked at a side (left and top grow outward, moving the window), or shrunk back. */
  private void resizeHost(String host, Zone side, double by) {
    if (!grow || side == Zone.CENTER) return;
    Geometry g = client.geometry(host);
    switch (side) {
      case LEFT -> {
        client.position(host, g.x() - by, g.y());
        client.size(host, g.width() + by, g.height());
      }
      case RIGHT -> client.size(host, g.width() + by, g.height());
      case TOP -> {
        client.position(host, g.x(), g.y() - by);
        client.size(host, g.width(), g.height() + by);
      }
      case BOTTOM -> client.size(host, g.width(), g.height() + by);
      default -> {}
    }
  }

  /** The default docking: the view a panel of the host at its side (the host grown for it), or its page at the center. */
  void layOut(Drop drop) {
    Zone side = drop.zone();
    double size = side == Zone.LEFT || side == Zone.RIGHT ? drop.width() : side == Zone.CENTER ? 0 : drop.height();
    List<Panel> list = panels.computeIfAbsent(drop.host(), id -> new CopyOnWriteArrayList<>());
    list.add(new Panel(drop.dragged(), side, size));
    resizeHost(drop.host(), side, size);
    watchLeaving();
    place(drop.host(), list, drop.dragged());
  }

  /** Each panel where it goes, the one just docked taken in; the host's page told its room (CSS variables). */
  private void place(String host, List<Panel> list, @Nullable String taken) {
    ClientArea area = client.clientArea(host);
    double w = area.logicalWidth(), h = area.logicalHeight();
    List<double[]> where = arrange(list, w, h);
    for (int i = 0; i < list.size(); i++) {
      double[] b = where.get(i);
      String view = list.get(i).view();
      if (view.equals(taken)) client.adopt(host, view, b[0], b[1], b[2], b[3]);
      else client.place(view, b[0], b[1], b[2], b[3]);
    }
    double[] room = where.getLast();
    client.eval(host, "(() => { const s = document.documentElement.style;"
        + " s.setProperty('--swaswa-dock-left', '" + room[0] + "px'); s.setProperty('--swaswa-dock-top', '" + room[1] + "px');"
        + " s.setProperty('--swaswa-dock-right', '" + (w - room[0] - room[2]) + "px');"
        + " s.setProperty('--swaswa-dock-bottom', '" + (h - room[1] - room[3]) + "px'); })()");
  }

  /** A panel that leaves its host (torn off, closed): the host shrinks back, the others close up. */
  private synchronized void watchLeaving() {
    if (leaving != null) return;
    leaving = client.on(WebviewEvent.class, e -> {
      if (!(e instanceof ViewReparented || e instanceof Closed)) return;
      if (e instanceof ViewReparented r && r.host() != null) return; // docked, not leaving
      for (Map.Entry<String, List<Panel>> entry : panels.entrySet()) {
        for (Panel p : entry.getValue()) {
          if (!p.view().equals(e.view())) continue;
          entry.getValue().remove(p);
          if (e instanceof Closed && e.view().equals(entry.getKey())) continue;
          try {
            resizeHost(entry.getKey(), p.side(), -p.size());
            place(entry.getKey(), entry.getValue(), null);
          } catch (RuntimeException hostGone) {
            panels.remove(entry.getKey());
          }
        }
      }
      if (e instanceof Closed) {
        panels.remove(e.view());
        overlays.remove(e.view());
        windows.remove(e.view());
      }
    });
  }

  // ---- the highlight: a transparent view embedded above all the host has ----

  static final String OVERLAY = """
      <!doctype html><meta charset=utf-8>
      <style>html, body { margin: 0; height: 100%; background: transparent; overflow: hidden; pointer-events: none }
        .area { position: absolute; box-sizing: border-box; border-radius: 6px; transition: all 90ms ease-out }
        .guide { position: absolute; width: 40px; height: 40px; box-sizing: border-box; border-radius: 6px;
          background: rgba(255, 255, 255, 0.92); box-shadow: 0 2px 10px rgba(0, 0, 0, 0.25) }
        .strip { position: absolute; left: 0; right: 0; top: 0; box-sizing: border-box }
        .settle { position: absolute; box-sizing: border-box; border-radius: 6px; animation: settle 260ms ease-out forwards }
        @keyframes settle { from { transform: scale(.96); opacity: .9 } 60% { transform: scale(1); opacity: .7 } to { transform: scale(1); opacity: 0 } }
        .host { position: absolute; inset: 0; box-sizing: border-box; border-radius: 4px; box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.55) }
        .hint { position: absolute; transform: translate(-50%, 0); padding: 5px 10px; border-radius: 6px; white-space: nowrap;
          font: 12px system-ui, sans-serif; color: #fff; background: rgba(20, 22, 28, 0.86); box-shadow: 0 2px 8px rgba(0,0,0,.3) }</style>
      <div id=root></div>
      <script>
        window.__dock = (s) => {
          const root = document.getElementById('root'); root.textContent = '';
          const add = (cls, css) => { const d = document.createElement('div'); d.className = cls; Object.assign(d.style, css); root.append(d); return d; };
          if (s.settle) add('settle', { left: s.settle[0] + 'px', top: s.settle[1] + 'px', width: s.settle[2] + 'px', height: s.settle[3] + 'px',
            background: s.fill, border: '2px solid ' + s.outline });
          if (s.host) add('host', { border: '3px solid ' + s.outline });
          if (s.area) add('area', { left: s.area[0] + 'px', top: s.area[1] + 'px', width: s.area[2] + 'px', height: s.area[3] + 'px',
            background: s.fill, border: '2px solid ' + s.outline });
          if (s.style === 'TAB_STRIP') add('strip', { height: s.strip + 'px', borderBottom: '3px solid ' + (s.zone ? s.outline : 'transparent'),
            background: s.zone ? s.fill : 'transparent' });
          if (s.hint) {
            const at = s.area ? [s.area[0] + s.area[2] / 2, s.area[1] + s.area[3] / 2 + 28]
              : s.style === 'TAB_STRIP' ? [innerWidth / 2, s.strip + 8] : [innerWidth / 2, innerHeight / 2 + 96];
            const h = add('hint', { left: at[0] + 'px', top: at[1] + 'px' }); h.textContent = s.hint;
          }
          for (const g of s.guides || []) {
            const d = add('guide', { left: g.x + 'px', top: g.y + 'px', outline: g.on ? '2px solid ' + s.outline : 'none' });
            d.innerHTML = '<div style="position:absolute;inset:8px;border-radius:3px;background:' + s.outline + ';opacity:' + (g.on ? 0.9 : 0.4) + '"></div>';
          }
        };
      </script>""";

  private String overlay(String host, double w, double h) {
    return overlays.computeIfAbsent(host, id -> {
      String made = client.open(WindowOptions.html(OVERLAY).parent(id).position(0, 0).size(Math.max(1, w), Math.max(1, h))
          .transparent(true).backgroundColor(0, 0, 0, 0).visible(false));
      for (int i = 0; i < 100; i++) { // its script, before it is drawn on
        if (client.eval(made, "typeof window.__dock === 'function'").asBoolean(false)) break;
        try {
          Thread.sleep(20);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
          break;
        }
      }
      return made;
    });
  }

  private void show(String host, @Nullable Drop drop, boolean held) {
    String previous = shownOn;
    if (previous != null && !previous.equals(host)) hide();
    ClientArea area = client.clientArea(host);
    double w = area.logicalWidth(), h = area.logicalHeight();
    String overlay = overlay(host, w, h);
    client.place(overlay, 0, 0, w, h);
    client.show(overlay);
    client.front(overlay);
    shownOn = host;
    ObjectNode said = JSON.createObjectNode().put("style", style.name()).put("fill", color).put("outline", outline)
        .put("strip", strip).put("host", hostHighlight);
    said.put("zone", drop == null ? null : drop.zone().name());
    if (hostHighlight && !host.equals(framed)) {
      unframe();
      framed = host;
      quietly(() -> client.window(host, WindowChange.create().borderColor(frame))); // Windows 11 only
    }
    String hint = hints ? hintText.apply(drop == null ? null : drop.zone(), held) : null;
    said.put("hint", hint);
    target(host, drop == null ? null : drop.zone().name().toLowerCase(Locale.ROOT));
    if (drop != null && style != Style.TAB_STRIP) said.putArray("area").add(drop.x()).add(drop.y()).add(drop.width()).add(drop.height());
    if (style == Style.GUIDES) {
      ArrayNode guides = said.putArray("guides");
      for (Zone z : zones) {
        double[] g = guide(z, w / 2, h / 2);
        guides.addObject().put("x", g[0]).put("y", g[1]).put("on", drop != null && drop.zone() == z);
      }
    }
    client.eval(overlay, "window.__dock && window.__dock(" + said + ")");
  }

  /** It worked: the settle in the area it took, above it, as set. */
  private void docked(Drop drop) {
    if (!settle) return;
    String overlay = overlays.get(drop.host());
    if (overlay == null) return;
    ObjectNode said = JSON.createObjectNode().put("fill", color).put("outline", outline);
    said.putArray("settle").add(drop.x()).add(drop.y()).add(drop.width()).add(drop.height());
    quietly(() -> {
      client.show(overlay);
      client.front(overlay); // above the view it took in
      client.eval(overlay, "window.__dock && window.__dock(" + said + ")");
    });
    Thread.ofVirtual().name("swaswa-docking-settle").start(() -> {
      try {
        Thread.sleep(320);
      } catch (InterruptedException e) {
        return;
      }
      if (shownOn == null) {
        quietly(() -> {
          client.eval(overlay, "window.__dock && window.__dock({})");
          client.hide(overlay);
        });
      }
    });
  }

  /** The host's page hears where a window would go: {@code data-dock-target} on its {@code <html>}, or none. */
  private void target(String host, @Nullable String zone) {
    String value = zone == null ? "null" : "'" + zone + "'";
    quietly(() -> client.eval(host, "(() => { const e = document.documentElement; const z = " + value + ";"
        + " if (z) e.setAttribute('data-dock-target', z); else e.removeAttribute('data-dock-target'); })()"));
  }

  private void unframe() {
    String was = framed;
    framed = null;
    if (was != null) quietly(() -> client.window(was, WindowChange.create().borderColor(null)));
  }

  private void hide() {
    String on = shownOn;
    shownOn = null;
    if (on == null) return;
    target(on, null);
    unframe();
    String overlay = overlays.get(on);
    if (overlay != null) {
      quietly(() -> {
        client.eval(overlay, "window.__dock && window.__dock({})");
        client.hide(overlay);
      });
    }
  }

  private void closeQuietly(String view) {
    quietly(() -> client.close(view));
  }

  /** What may fail without docking failing: a closed view, a system without border colours. */
  private static void quietly(Runnable action) {
    try {
      action.run();
    } catch (RuntimeException ignored) {
      // best effort
    }
  }
}
