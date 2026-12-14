package io.joshuasalcedo.swafx.webview.ffi;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import org.jspecify.annotations.Nullable;
import io.joshuasalcedo.swafx.webview.exception.WebviewStartException;

/**
 * Finds the native library file. Either an explicit path (e.g. a fresh {@code cargo build}), or a
 * library NAME carried by a jar at {@code natives/<os>-<arch>/<file>}, where {@code <file>} is the
 * platform's name for it ({@link System#mapLibraryName}: {@code name.dll}, {@code libname.so},
 * {@code libname.dylib}). A jar's copy is written to {@code <tmp>/swaswa-webview/<content hash>/}, so
 * versions never overwrite each other and a copy already there is reused.
 *
 * <p>There is no default name: which product library to load is the
 * application's choice.
 */
public final class NativeLibrary {

  /** The directory under the temporary directory that copies go to. */
  public static final String CACHE = "swaswa-webview";

  private NativeLibrary() {}

  /**
   * The library file to load: {@code path} when given (it must exist), otherwise {@code name}'s copy
   * from the class path.
   *
   * @throws WebviewStartException if neither is given, the path does not exist, or no jar carries
   *     the library for this platform
   */
  public static Path locate(@Nullable String name, @Nullable Path path) {
    return locate(name, path, NativeLibrary.class.getClassLoader(), Path.of(System.getProperty("java.io.tmpdir")));
  }

  static Path locate(@Nullable String name, @Nullable Path path, ClassLoader classLoader, Path tmp) {
    if (path != null) {
      if (!Files.isRegularFile(path)) {
        throw new WebviewStartException("the native webview library does not exist at the configured path " + path);
      }
      return path.toAbsolutePath();
    }
    if (name == null || name.isBlank()) {
      throw new WebviewStartException("no native webview library configured: give its name or its path");
    }
    return extract(name.strip(), classLoader, tmp);
  }

  /** This machine as the jar names it, e.g. {@code windows-x64}, {@code linux-aarch64}, {@code macos-aarch64}. */
  public static String platform() {
    return platform(System.getProperty("os.name"), System.getProperty("os.arch"));
  }

  static String platform(String osName, String osArch) {
    String name = osName.toLowerCase(Locale.ROOT);
    String os = name.startsWith("windows") ? "windows" : name.startsWith("mac") ? "macos" : "linux";
    String arch = switch (osArch) {
      case "amd64", "x86_64" -> "x64";
      case "aarch64", "arm64" -> "aarch64";
      default -> osArch;
    };
    return os + "-" + arch;
  }

  /** The class path resource that carries library {@code name} for this platform. */
  public static String resource(String name) {
    return "natives/" + platform() + "/" + System.mapLibraryName(name);
  }

  private static Path extract(String name, ClassLoader classLoader, Path tmp) {
    String fileName = System.mapLibraryName(name);
    String resource = resource(name);
    byte[] bytes;
    try (InputStream in = classLoader.getResourceAsStream(resource)) {
      if (in == null) {
        throw new WebviewStartException("no native webview library '" + name + "' for " + platform()
            + " on the class path (" + resource + "); bundle it or configure its path");
      }
      bytes = in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException("could not read " + resource, e);
    }
    Path dir = tmp.resolve(CACHE).resolve(hash(bytes));
    Path file = dir.resolve(fileName);
    try {
      if (!Files.exists(file) || Files.size(file) != bytes.length) {
        Files.createDirectories(dir);
        // Written aside then moved, so another process never loads a half-written file.
        Path partial = Files.createTempFile(dir, fileName, ".partial");
        Files.write(partial, bytes);
        try {
          Files.move(partial, file, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
          Files.deleteIfExists(partial);
          if (!Files.exists(file)) throw e; // another process won the race: use its copy
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException("could not copy the native webview library to " + CACHE, e);
    }
    return file;
  }

  private static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)).substring(0, 16);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
