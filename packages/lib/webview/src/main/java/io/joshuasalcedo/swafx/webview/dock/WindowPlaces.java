package io.joshuasalcedo.swafx.webview.dock;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.webview.client.Geometry;
import io.joshuasalcedo.swafx.webview.client.Monitor;
import io.joshuasalcedo.swafx.webview.client.StateChange;
import io.joshuasalcedo.swafx.webview.client.WebviewClient;
import io.joshuasalcedo.swafx.webview.client.WindowOptions;
import io.joshuasalcedo.swafx.webview.event.Moved;
import io.joshuasalcedo.swafx.webview.event.Resized;
import io.joshuasalcedo.swafx.webview.event.WindowState;
import io.joshuasalcedo.swafx.webview.runtime.Subscription;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Where windows were, kept between runs, by a name the app gives each: its normal bounds (also while
 * maximized) and whether it was maximized, in one JSON file. A window opens there again ({@link
 * #apply}), and is brought back onto the main monitor when the one it was on is gone ({@link
 * #keep}). Needs features {@code window} (and its events) of the native library.
 *
 * <pre>{@code
 * WindowPlaces places = WindowPlaces.in(dataDir.resolve("windows.json"));
 * String view = client.open(places.apply("main", WindowOptions.url(url).size(1024, 768)));
 * places.keep(client, view, "main");
 * }</pre>
 */
public final class WindowPlaces {

  /** Where a window was: its normal bounds (logical pixels) and whether it was maximized. */
  public record Place(double x, double y, double width, double height, boolean maximized) {}

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final Path file;

  private WindowPlaces(Path file) {
    this.file = file;
  }

  /** The places kept in {@code file} (made when first written). */
  public static WindowPlaces in(Path file) {
    return new WindowPlaces(Objects.requireNonNull(file, "file").toAbsolutePath());
  }

  /** Where window {@code name} was; empty if never kept, or the file cannot be read. */
  public synchronized Optional<Place> read(String name) {
    JsonNode place = all().path(name);
    if (!place.isObject()) return Optional.empty();
    return Optional.of(new Place(place.path("x").asDouble(), place.path("y").asDouble(), place.path("width").asDouble(),
        place.path("height").asDouble(), place.path("maximized").asBoolean()));
  }

  /** Keeps where window {@code name} is. */
  public synchronized void write(String name, Place place) {
    ObjectNode all = all();
    all.putObject(name).put("x", place.x()).put("y", place.y()).put("width", place.width()).put("height", place.height())
        .put("maximized", place.maximized());
    save(all);
  }

  /** Forgets where window {@code name} was. */
  public synchronized void forget(String name) {
    ObjectNode all = all();
    if (all.remove(name) != null) save(all);
  }

  /** {@code options} at window {@code name}'s place, if it has one: its position, size and maximized. */
  public WindowOptions apply(String name, WindowOptions options) {
    read(name).ifPresent(p -> {
      options.position(p.x(), p.y()).size(Math.max(1, p.width()), Math.max(1, p.height()));
      if (p.maximized()) options.maximized(true);
    });
    return options;
  }

  /**
   * Keeps view {@code view}'s place under {@code name} as it moves and resizes (its normal bounds, once a burst of
   * changes settles), after bringing it onto the main monitor if it is barely on any. Close the subscription to stop.
   */
  public Subscription keep(WebviewClient client, String view, String name) {
    onScreen(client, view);
    AtomicReference<@Nullable Place> last = new AtomicReference<>(read(name).orElse(null));
    AtomicBoolean queued = new AtomicBoolean();
    Runnable changed = () -> {
      if (!queued.compareAndSet(false, true)) return;
      Thread.ofVirtual().name("swaswa-window-places").start(() -> {
        try {
          Thread.sleep(300);
        } catch (InterruptedException e) {
          return;
        } finally {
          queued.set(false);
        }
        try {
          Geometry g = client.geometry(view);
          if (g.minimized() || g.fullscreen()) return;
          Place was = last.get();
          Place next = g.maximized()
              ? was == null ? new Place(g.x(), g.y(), g.width(), g.height(), true) : new Place(was.x(), was.y(), was.width(), was.height(), true)
              : new Place(g.x(), g.y(), g.width(), g.height(), false);
          last.set(next);
          write(name, next);
        } catch (RuntimeException gone) {
          // the window closed meanwhile: its last place stays
        }
      });
    };
    List<Subscription> subscriptions = List.of(client.on(view, Moved.class, e -> changed.run()),
        client.on(view, Resized.class, e -> changed.run()), client.on(view, WindowState.class, e -> changed.run()));
    return () -> subscriptions.forEach(Subscription::close);
  }

  /** On a monitor that is gone (or barely on one), the window comes back on the main monitor, centered. */
  private static void onScreen(WebviewClient client, String view) {
    Geometry g = client.geometry(view);
    List<Monitor> monitors = client.monitors(view);
    if (monitors.isEmpty()) return;
    double best = monitors.stream().mapToDouble(m -> covers(m, g)).max().orElse(0);
    if (best >= 0.25) return;
    Monitor main = monitors.stream().filter(Monitor::primary).findFirst().orElse(monitors.getFirst());
    double w = Math.min(g.width(), main.width() * 0.9), h = Math.min(g.height(), main.height() * 0.9);
    if (g.maximized()) client.state(view, StateChange.create().maximized(false));
    client.position(view, main.x() + (main.width() - w) / 2, main.y() + (main.height() - h) / 2);
    client.size(view, w, h);
  }

  /** How much of a window's area is on a monitor: 0 to 1. */
  static double covers(Monitor m, Geometry g) {
    double w = Math.max(0, Math.min(m.x() + m.width(), g.x() + g.width()) - Math.max(m.x(), g.x()));
    double h = Math.max(0, Math.min(m.y() + m.height(), g.y() + g.height()) - Math.max(m.y(), g.y()));
    double area = g.width() * g.height();
    return area <= 0 ? 0 : (w * h) / area;
  }

  private ObjectNode all() {
    try {
      if (Files.isRegularFile(file) && JSON.readTree(Files.readString(file)) instanceof ObjectNode object) return object;
    } catch (IOException | RuntimeException unreadable) {
      // a file that cannot be read keeps no places: windows open where their options say
    }
    return JSON.createObjectNode();
  }

  private void save(ObjectNode all) {
    try {
      Files.createDirectories(file.getParent());
      Path written = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
      Files.writeString(written, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(all));
      try {
        Files.move(written, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(written, file, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("window places could not be kept", e);
    }
  }
}
