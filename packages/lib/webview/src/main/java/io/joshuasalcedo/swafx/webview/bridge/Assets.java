package io.joshuasalcedo.swafx.webview.bridge;

import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The app's own files, served to its windows over the custom protocol: a window opened with {@code
 * assets("web")} loads {@code <base>app/index.html} and what it links to from the class path
 * directory {@code web}, through {@link PageBridge}. The native side asks for a file by that
 * directory (its root) and a path, and only roots served here are answered. Paths are checked here as
 * well as natively: letters, digits and {@code ._-~@+}, no empty or dot-led segments.
 */
public final class Assets {

  private static final Map<String, String> TYPES = Map.ofEntries(
      Map.entry("html", "text/html; charset=utf-8"),
      Map.entry("htm", "text/html; charset=utf-8"),
      Map.entry("js", "text/javascript; charset=utf-8"),
      Map.entry("mjs", "text/javascript; charset=utf-8"),
      Map.entry("css", "text/css; charset=utf-8"),
      Map.entry("json", "application/json"),
      Map.entry("map", "application/json"),
      Map.entry("svg", "image/svg+xml"),
      Map.entry("png", "image/png"),
      Map.entry("jpg", "image/jpeg"),
      Map.entry("jpeg", "image/jpeg"),
      Map.entry("gif", "image/gif"),
      Map.entry("webp", "image/webp"),
      Map.entry("ico", "image/x-icon"),
      Map.entry("woff", "font/woff"),
      Map.entry("woff2", "font/woff2"),
      Map.entry("ttf", "font/ttf"),
      Map.entry("otf", "font/otf"),
      Map.entry("avif", "image/avif"),
      Map.entry("bmp", "image/bmp"),
      Map.entry("wasm", "application/wasm"),
      Map.entry("txt", "text/plain; charset=utf-8"),
      Map.entry("md", "text/markdown; charset=utf-8"),
      Map.entry("csv", "text/csv; charset=utf-8"),
      Map.entry("xml", "application/xml"),
      Map.entry("pdf", "application/pdf"),
      // Sound and video: a player plays them, and seeks with range requests (the native side answers them).
      Map.entry("mp3", "audio/mpeg"),
      Map.entry("m4a", "audio/mp4"),
      Map.entry("aac", "audio/aac"),
      Map.entry("ogg", "audio/ogg"),
      Map.entry("oga", "audio/ogg"),
      Map.entry("opus", "audio/ogg"),
      Map.entry("wav", "audio/wav"),
      Map.entry("flac", "audio/flac"),
      Map.entry("weba", "audio/webm"),
      Map.entry("mp4", "video/mp4"),
      Map.entry("m4v", "video/mp4"),
      Map.entry("webm", "video/webm"),
      Map.entry("ogv", "video/ogg"),
      Map.entry("mov", "video/quicktime"),
      // Captions and subtitles for <track>.
      Map.entry("vtt", "text/vtt; charset=utf-8"));

  /** Where a root's files are: a class path directory, and the loader that reads it. */
  private record Source(String directory, ClassLoader loader) {}

  /** A file to send: its type and bytes. */
  public record File(String contentType, byte[] bytes) {}

  private final Map<String, Source> roots = new ConcurrentHashMap<>();

  Assets() {}

  /**
   * Serves the class path directory {@code directory}, read by {@code loader}, to windows opened with
   * {@code assets(directory)}.
   *
   * @throws IllegalStateException if it is served already by another loader
   */
  public Assets serve(String directory, ClassLoader loader) {
    String root = root(directory);
    Source source = new Source(root, Objects.requireNonNull(loader, "loader"));
    Source known = roots.putIfAbsent(root, source);
    if (known != null && !known.equals(source)) {
      throw new IllegalStateException("the files of '" + root + "' are already served by another class loader");
    }
    return this;
  }

  /** Serves {@code directory}, read by the calling thread's context class loader (the application's). */
  public Assets serve(String directory) {
    return serve(directory, Thread.currentThread().getContextClassLoader() != null
        ? Thread.currentThread().getContextClassLoader() : Assets.class.getClassLoader());
  }

  /**
   * The file at {@code path} under {@code root}.
   *
   * @throws HttpException 404 for a root never served or a file it lacks, 400 for a bad path
   */
  public File read(String root, String path) {
    Source source = root == null ? null : roots.get(root);
    if (source == null) throw new HttpException(404, "no files are served from '" + root + "'");
    if (path == null || !safe(path)) throw new HttpException(400, "not a file path");
    try (InputStream in = source.loader().getResourceAsStream(source.directory() + "/" + path)) {
      if (in == null) throw new HttpException(404, "no file " + path);
      return new File(type(path), in.readAllBytes());
    } catch (IOException e) {
      throw new HttpException(500, "could not read " + path);
    }
  }

  /** A class path directory as a root: its segments safe, no leading or trailing slash. */
  static String root(String directory) {
    String root = directory == null ? "" : directory.strip();
    while (root.startsWith("/")) root = root.substring(1);
    while (root.endsWith("/")) root = root.substring(0, root.length() - 1);
    if (root.isEmpty() || !safe(root)) throw new IllegalArgumentException("not a class path directory: " + directory);
    return root;
  }

  /** Whether {@code path} stays inside a root: the same rule the native side applies. */
  public static boolean safe(String path) {
    if (path.isEmpty() || path.length() > 512) return false;
    for (String segment : path.split("/", -1)) {
      if (segment.isEmpty() || segment.startsWith(".")) return false;
      for (int i = 0; i < segment.length(); i++) {
        char c = segment.charAt(i);
        boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || "._-~@+".indexOf(c) >= 0;
        if (!ok) return false;
      }
    }
    return true;
  }

  /** The content type of a file, by its extension. */
  public static String type(String path) {
    int dot = path.lastIndexOf('.');
    String extension = dot < 0 ? "" : path.substring(dot + 1).toLowerCase(Locale.ROOT);
    return TYPES.getOrDefault(extension, "application/octet-stream");
  }

  /** Where the custom protocol is reached from a page: {@code https://swaswa.localhost/} on Windows. */
  public static String baseUrl() {
    String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    return os.startsWith("windows") ? "https://swaswa.localhost/" : "swaswa://localhost/";
  }

  /** Where a window opened with {@code assets} loads its own page: {@code <base>app/index.html}. */
  public static String appUrl() {
    return baseUrl() + "app/index.html";
  }
}
