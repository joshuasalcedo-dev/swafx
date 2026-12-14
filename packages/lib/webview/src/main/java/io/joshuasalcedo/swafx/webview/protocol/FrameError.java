package io.joshuasalcedo.swafx.webview.protocol;

/** Why a frame was refused (PROTOCOL.md §1.2, §7). {@link #kind()} is the name the fixtures use. */
public enum FrameError {
  BAD_LINE("bad-line"),
  BAD_SUBJECT("bad-subject"),
  BAD_LENGTH("bad-length"),
  TOO_LARGE("too-large"),
  TRUNCATED("truncated"),
  BAD_HEADER("bad-header");

  private final String kind;

  FrameError(String kind) {
    this.kind = kind;
  }

  /** The protocol's name for this error, e.g. {@code bad-line}. */
  public String kind() {
    return kind;
  }
}
