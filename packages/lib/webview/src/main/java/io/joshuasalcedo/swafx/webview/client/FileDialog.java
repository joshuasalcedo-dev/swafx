package io.joshuasalcedo.swafx.webview.client;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * What a native open, save or folder dialog shows ({@code app.dialog.file}, PROTOCOL.md §5.7,
 * feature {@code dialog}). Show it with {@link WebviewClient#openFile}, {@link
 * WebviewClient#openFiles}, {@link WebviewClient#saveFile} or {@link WebviewClient#pickFolder}.
 *
 * <pre>{@code
 * Optional<Path> image = client.openFile(FileDialog.create().title("Choose a picture")
 *     .filter("Images", "png", "jpg").parent(view));
 * }</pre>
 *
 * <p>The dialog never holds the event loop up: the call returns when the user chooses or cancels,
 * and the app's other windows keep working meanwhile. On Linux it goes through the desktop's file
 * chooser portal (XDG desktop portal).
 */
public final class FileDialog {

  /** What the dialog picks. */
  enum Kind {
    OPEN("open"),
    OPEN_MANY("open-many"),
    SAVE("save"),
    FOLDER("folder");

    final String wire;

    Kind(String wire) {
      this.wire = wire;
    }
  }

  private @Nullable String title;
  private @Nullable Path directory;
  private @Nullable String fileName;
  private final List<ObjectNode> filters = new ArrayList<>();
  private @Nullable String parent;

  private FileDialog() {}

  public static FileDialog create() {
    return new FileDialog();
  }

  /** The dialog's title; the system's own unless set. */
  public FileDialog title(String title) {
    this.title = Objects.requireNonNull(title, "title");
    return this;
  }

  /** The directory it opens in. */
  public FileDialog directory(Path directory) {
    this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath();
    return this;
  }

  /** The name it suggests: for a save dialog. */
  public FileDialog fileName(String fileName) {
    this.fileName = Objects.requireNonNull(fileName, "fileName");
    return this;
  }

  /**
   * Only files with these extensions, under a name such as {@code "Images"}. Call it again for each
   * choice the dialog offers; the first is chosen to begin with.
   *
   * @throws IllegalArgumentException without extensions
   */
  public FileDialog filter(String name, String... extensions) {
    Objects.requireNonNull(name, "name");
    if (extensions.length == 0) throw new IllegalArgumentException("a filter needs at least one extension");
    ObjectNode filter = JsonNodeFactory.instance.objectNode().put("name", name);
    ArrayNode list = filter.putArray("extensions");
    for (String extension : extensions) {
      String e = Objects.requireNonNull(extension, "extension").startsWith(".") ? extension.substring(1) : extension;
      if (e.isEmpty()) throw new IllegalArgumentException("an extension is not empty");
      list.add(e);
    }
    filters.add(filter);
    return this;
  }

  /** The view whose window it belongs to: it opens over it, modal to it. */
  public FileDialog parent(String view) {
    this.parent = Objects.requireNonNull(view, "view");
    return this;
  }

  ObjectNode toJson(Kind kind) {
    ObjectNode json = JsonNodeFactory.instance.objectNode().put("kind", kind.wire);
    if (title != null) json.put("title", title);
    if (directory != null) json.put("directory", directory.toString());
    if (fileName != null) json.put("fileName", fileName);
    if (!filters.isEmpty()) json.putArray("filters").addAll(filters);
    if (parent != null) json.put("view", parent);
    return json;
  }

  @Override
  public String toString() {
    return "FileDialog[" + (title != null ? title : "") + (parent != null ? ", parent=" + parent : "") + "]";
  }
}
