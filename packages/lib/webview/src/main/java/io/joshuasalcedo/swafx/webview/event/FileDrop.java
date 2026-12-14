package io.joshuasalcedo.swafx.webview.event;

import java.nio.file.Path;
import java.util.List;

/**
 * Files dragged onto a view's window opened with {@code fileDrop} ({@code view.<view>.file-drop},
 * feature {@code window}): {@link Kind#ENTER} as they come over it, then {@link Kind#DROP} or {@link
 * Kind#LEAVE}. The position is in physical pixels from the page's top left. The page does not open
 * them.
 */
public record FileDrop(String view, Kind kind, List<Path> paths, int x, int y) implements WebviewEvent {

  public enum Kind {
    ENTER,
    DROP,
    LEAVE
  }

  public FileDrop {
    paths = List.copyOf(paths);
  }

  @Override
  public String toString() {
    return "FileDrop[" + view + ", " + kind + ", " + paths.size() + " files, " + x + "," + y + "]";
  }
}
