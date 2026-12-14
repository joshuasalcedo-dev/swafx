package io.joshuasalcedo.swafx.webview.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

/**
 * A page's call of a command: {@code invoke("users.find", {id: 42})} in the page. Its arguments are
 * read typed: a field at a time ({@link #text}, {@link #number}, {@link #flag}…), all at once as a
 * record of the app's own ({@link #as}: {@code record Find(long id) {}}, {@code
 * call.as(Find.class).id()}), or as JSON ({@link #args}). A wrong argument is an {@code
 * IllegalArgumentException}: the page's promise is rejected with 400 and the reason.
 */
public final class Invocation {

  private final String view;
  private final String command;
  private final JsonNode args;
  private final JsonMapper json;

  Invocation(String view, String command, JsonNode args, JsonMapper json) {
    this.view = Objects.requireNonNull(view, "view");
    this.command = Objects.requireNonNull(command, "command");
    this.args = args == null ? NullNode.getInstance() : args;
    this.json = json;
  }

  /** The view whose page called. */
  public String view() {
    return view;
  }

  /** The command it called. */
  public String command() {
    return command;
  }

  /** Its arguments as the page passed them (null when it passed none). */
  public JsonNode args() {
    return args;
  }

  private JsonNode field(String name) {
    return args.path(name);
  }

  /** A text field. */
  public String text(String name) {
    JsonNode value = field(name);
    if (!value.isString()) throw fail(name, "text");
    return value.asString();
  }

  /** A text field, or {@code otherwise} if the page did not pass it (or passed null). */
  public String text(String name, String otherwise) {
    JsonNode value = field(name);
    return value.isString() ? value.asString() : otherwise;
  }

  /** A whole-number field. */
  public long number(String name) {
    JsonNode value = field(name);
    if (!value.isIntegralNumber() || !value.canConvertToLong()) throw fail(name, "a whole number");
    return value.asLong();
  }

  /** Any numeric field. */
  public double decimal(String name) {
    JsonNode value = field(name);
    if (!value.isNumber()) throw fail(name, "a number");
    return value.asDouble();
  }

  public boolean flag(String name) {
    JsonNode value = field(name);
    if (!value.isBoolean()) throw fail(name, "true or false");
    return value.asBoolean();
  }

  /** A list of texts. */
  public List<String> texts(String name) {
    JsonNode value = field(name);
    if (!value.isArray()) throw fail(name, "a list of texts");
    List<String> out = new ArrayList<>();
    for (JsonNode item : value) {
      if (!item.isString()) throw fail(name, "a list of texts");
      out.add(item.asString());
    }
    return List.copyOf(out);
  }

  /** True when the page passed the field, even as null. */
  public boolean has(String name) {
    return args.isObject() && args.has(name);
  }

  /**
   * All its arguments as a value of the app's own type (a record, usually), by its components' names.
   *
   * @throws IllegalArgumentException if what the page passed does not fit
   */
  public <T> T as(Class<T> type) {
    try {
      return json.treeToValue(args, type);
    } catch (JacksonException e) {
      throw new IllegalArgumentException(command + ": the arguments are not a " + type.getSimpleName() + ": " + e.getOriginalMessage());
    }
  }

  private IllegalArgumentException fail(String name, String expected) {
    return new IllegalArgumentException(command + ": argument '" + name + "' must be " + expected);
  }

  @Override
  public String toString() {
    return "Invocation[" + command + " from " + view + "]";
  }
}
