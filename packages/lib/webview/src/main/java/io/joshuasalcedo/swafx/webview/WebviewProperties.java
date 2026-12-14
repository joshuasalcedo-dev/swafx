package io.joshuasalcedo.swafx.webview;

import java.nio.file.Path;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import io.joshuasalcedo.swafx.webview.exception.WebviewConfigurationException;

/**
 * Configuration under {@code swaswa.webview}.
 *
 * <p>Off unless {@code enabled}. When on, the application chooses the native library: its {@code
 * library.name}, which a jar on the class path carries at {@code natives/<os>-<arch>/}, or its
 * {@code library.path} (e.g. a fresh {@code cargo build}), which wins. There is no default library:
 * the runtime is generic, the library is a product's.
 *
 * <p>The JVM needs {@code --enable-native-access=ALL-UNNAMED} (or the jar's {@code
 * Enable-Native-Access} manifest entry, for {@code java -jar}) to call the library without warnings.
 *
 * @param enabled whether the starter configures anything at all; off by default
 * @param library which native library to load
 * @param requestTimeout how long the typed client waits for each reply
 * @param startTimeout how long starting waits for {@code app.ready}, and stopping for the loop to end
 */
@ConfigurationProperties(prefix = "swaswa.webview")
public record WebviewProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue Library library,
    @DefaultValue("30s") Duration requestTimeout,
    @DefaultValue("30s") Duration startTimeout) {

  public WebviewProperties {
    positive("request-timeout", requestTimeout);
    positive("start-timeout", startTimeout);
    if (enabled && library.name() == null && library.path() == null) {
      throw new WebviewConfigurationException("swaswa.webview.enabled is true but no native library is configured:"
          + " set swaswa.webview.library.name (bundled in a jar) or swaswa.webview.library.path (a file)");
    }
  }

  /**
   * The native library.
   *
   * @param name its name, e.g. {@code acme_browser}: a jar carries {@code natives/<os>-<arch>/<file>}
   * @param path the library file itself; wins over {@code name}
   */
  public record Library(@Nullable String name, @Nullable Path path) {
    public Library {
      if (name != null && name.isBlank()) name = null;
    }
  }

  private static void positive(String name, Duration value) {
    if (value.isNegative() || value.isZero()) {
      throw new WebviewConfigurationException("swaswa.webview." + name + " must be positive, was " + value);
    }
  }
}
