package io.joshuasalcedo.swafx.webview.client;

import java.util.Locale;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A native message box ({@code app.dialog.message}, PROTOCOL.md §5.7, feature {@code dialog}): a
 * title, a text, an icon for its {@link Level} and a set of {@link Buttons}. Show it with {@link
 * WebviewClient#message}, which returns the user's {@link Answer}. Closing it without a button is
 * {@link Answer#CANCEL} ({@link Answer#NO} for {@link Buttons#YES_NO}).
 */
public final class MessageDialog {

  public enum Level {
    INFO,
    WARNING,
    ERROR
  }

  public enum Buttons {
    OK,
    OK_CANCEL,
    YES_NO,
    YES_NO_CANCEL
  }

  public enum Answer {
    OK,
    CANCEL,
    YES,
    NO
  }

  private final String title;
  private final String text;
  private Level level = Level.INFO;
  private Buttons buttons = Buttons.OK;
  private @Nullable String parent;

  private MessageDialog(String title, String text) {
    this.title = Objects.requireNonNull(title, "title");
    this.text = Objects.requireNonNull(text, "text");
  }

  public static MessageDialog of(String title, String text) {
    return new MessageDialog(title, text);
  }

  public MessageDialog level(Level level) {
    this.level = Objects.requireNonNull(level, "level");
    return this;
  }

  public MessageDialog buttons(Buttons buttons) {
    this.buttons = Objects.requireNonNull(buttons, "buttons");
    return this;
  }

  /** The view whose window it belongs to: it opens over it, modal to it. */
  public MessageDialog parent(String view) {
    this.parent = Objects.requireNonNull(view, "view");
    return this;
  }

  ObjectNode toJson() {
    ObjectNode json = JsonNodeFactory.instance.objectNode().put("text", text);
    if (!title.isEmpty()) json.put("title", title);
    if (level != Level.INFO) json.put("level", wire(level));
    if (buttons != Buttons.OK) json.put("buttons", wire(buttons));
    if (parent != null) json.put("view", parent);
    return json;
  }

  static Answer answer(String wire) {
    return switch (wire) {
      case "ok" -> Answer.OK;
      case "yes" -> Answer.YES;
      case "no" -> Answer.NO;
      default -> Answer.CANCEL;
    };
  }

  private static String wire(Enum<?> value) {
    return value.name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  @Override
  public String toString() {
    return "MessageDialog[" + title + ", " + level + ", " + buttons + "]";
  }
}
