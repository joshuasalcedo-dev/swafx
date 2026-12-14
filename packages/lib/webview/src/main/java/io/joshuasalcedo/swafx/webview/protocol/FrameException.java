package io.joshuasalcedo.swafx.webview.protocol;

/** A frame that could not be decoded. The message is the error's kind, never the frame's bytes. */
public final class FrameException extends Exception {

  private final FrameError error;

  public FrameException(FrameError error) {
    super(error.kind());
    this.error = error;
  }

  public FrameError error() {
    return error;
  }

  /** The protocol's name for the error, e.g. {@code truncated}. */
  public String kind() {
    return error.kind();
  }
}
