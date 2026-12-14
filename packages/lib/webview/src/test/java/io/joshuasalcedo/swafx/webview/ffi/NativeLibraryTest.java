package io.joshuasalcedo.swafx.webview.ffi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import io.joshuasalcedo.swafx.webview.exception.WebviewStartException;

/** Finding the library: an explicit path, or a jar's copy extracted once per content. */
class NativeLibraryTest {

  @TempDir Path dir;

  @Test
  void platformsAreNamedAsTheJarCarriesThem() {
    assertThat(NativeLibrary.platform("Windows 11", "amd64")).isEqualTo("windows-x64");
    assertThat(NativeLibrary.platform("Linux", "x86_64")).isEqualTo("linux-x64");
    assertThat(NativeLibrary.platform("Linux", "aarch64")).isEqualTo("linux-aarch64");
    assertThat(NativeLibrary.platform("Mac OS X", "arm64")).isEqualTo("macos-aarch64");
    assertThat(NativeLibrary.resource("acme_browser")).startsWith("natives/" + NativeLibrary.platform() + "/")
        .endsWith(System.mapLibraryName("acme_browser"));
  }

  @Test
  void anExplicitPathWinsAndMustExist() throws Exception {
    Path file = Files.writeString(dir.resolve("lib.bin"), "not really a library");
    assertThat(NativeLibrary.locate("ignored", file)).isEqualTo(file.toAbsolutePath());
    assertThatThrownBy(() -> NativeLibrary.locate(null, dir.resolve("missing.dll")))
        .isInstanceOf(WebviewStartException.class).hasMessageContaining("does not exist");
  }

  @Test
  void thereIsNoDefaultLibrary() {
    assertThatThrownBy(() -> NativeLibrary.locate(null, null))
        .isInstanceOf(WebviewStartException.class).hasMessageContaining("no native webview library configured");
    assertThatThrownBy(() -> NativeLibrary.locate("  ", null)).isInstanceOf(WebviewStartException.class);
  }

  @Test
  void aJarsCopyIsExtractedUnderItsHashAndReused() throws Exception {
    Path classes = dir.resolve("classes");
    Path resource = classes.resolve(NativeLibrary.resource("acme_browser"));
    Files.createDirectories(resource.getParent());
    Files.writeString(resource, "fake library bytes");
    Path tmp = dir.resolve("tmp");
    try (URLClassLoader loader = new URLClassLoader(new URL[] {classes.toUri().toURL()}, null)) {
      Path first = NativeLibrary.locate("acme_browser", null, loader, tmp);
      assertThat(first).hasContent("fake library bytes");
      assertThat(first.getFileName().toString()).isEqualTo(System.mapLibraryName("acme_browser"));
      assertThat(first.getParent().getParent()).isEqualTo(tmp.resolve(NativeLibrary.CACHE));
      var written = Files.getLastModifiedTime(first);

      Path second = NativeLibrary.locate("acme_browser", null, loader, tmp);
      assertThat(second).isEqualTo(first);
      assertThat(Files.getLastModifiedTime(second)).as("reused, not rewritten").isEqualTo(written);
      try (var leftovers = Files.list(first.getParent())) {
        assertThat(leftovers).containsExactly(first);
      }

      assertThatThrownBy(() -> NativeLibrary.locate("other_browser", null, loader, tmp))
          .isInstanceOf(WebviewStartException.class)
          .hasMessageContaining(NativeLibrary.resource("other_browser"))
          .hasMessageContaining("configure its path");
    }
  }

  @Test
  void aLazyLibraryLoadsNothingUntilUsed() {
    WebviewNative lazy = FfmWebviewNative.lazy(null, dir.resolve("missing.dll"));
    assertThat(lazy.toString()).contains("lazy");
    assertThatThrownBy(lazy::version).isInstanceOf(WebviewStartException.class).hasMessageContaining("does not exist");
  }
}
