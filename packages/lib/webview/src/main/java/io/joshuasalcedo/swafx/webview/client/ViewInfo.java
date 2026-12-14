package io.joshuasalcedo.swafx.webview.client;

import java.nio.file.Path;
import org.jspecify.annotations.Nullable;

/**
 * One open view, as {@code app.list} reports it (PROTOCOL.md §5.2). {@link #toString()} does not
 * show the data directory, which is a profile path.
 *
 * @param view the view id, e.g. {@code wv-1}
 * @param dataDirectory the profile the webview keeps; null for the default one
 */
public record ViewInfo(String view, String title, String url, @Nullable Path dataDirectory) {

  @Override
  public String toString() {
    return "ViewInfo[" + view + ", title=" + title + ", dataDirectory=" + (dataDirectory == null ? "default" : "<set>") + "]";
  }
}
