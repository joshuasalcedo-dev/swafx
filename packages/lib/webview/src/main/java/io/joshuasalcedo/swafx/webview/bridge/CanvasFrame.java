package io.joshuasalcedo.swafx.webview.bridge;

import java.util.Objects;

/**
 * A picture for one of a page's {@code <canvas>}es ({@link
 * io.joshuasalcedo.swafx.webview.client.WebviewClient#drawFrame}): raw RGBA pixels, 4 bytes each, row by row from
 * the top (what a renderer draws into), or an encoded PNG or JPEG (smaller to send). The bytes go to
 * the page as they are, binary: no JSON, no base64.
 */
public record CanvasFrame(int width, int height, Format format, byte[] bytes) {

  public enum Format {
    RGBA,
    PNG,
    JPEG
  }

  public CanvasFrame {
    Objects.requireNonNull(format, "format");
    Objects.requireNonNull(bytes, "bytes");
    if (format == Format.RGBA) {
      if (width <= 0 || height <= 0) throw new IllegalArgumentException("RGBA pixels have a size: " + width + " × " + height);
      if ((long) width * height * 4 != bytes.length) {
        throw new IllegalArgumentException("RGBA pixels are width × height × 4 bytes: " + width + " × " + height + " × 4 is not " + bytes.length);
      }
    }
  }

  /** {@code width × height} pixels, 4 bytes each (red, green, blue, alpha), row by row from the top. */
  public static CanvasFrame rgba(int width, int height, byte[] pixels) {
    return new CanvasFrame(width, height, Format.RGBA, pixels);
  }

  /** A PNG, drawn at its own size. */
  public static CanvasFrame png(byte[] png) {
    if (png.length < 8 || (png[0] & 0xFF) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') {
      throw new IllegalArgumentException("not a PNG");
    }
    return new CanvasFrame(0, 0, Format.PNG, png);
  }

  /** A JPEG, drawn at its own size. */
  public static CanvasFrame jpeg(byte[] jpeg) {
    if (jpeg.length < 3 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) throw new IllegalArgumentException("not a JPEG");
    return new CanvasFrame(0, 0, Format.JPEG, jpeg);
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof CanvasFrame that && width == that.width && height == that.height && format == that.format
        && java.util.Arrays.equals(bytes, that.bytes);
  }

  @Override
  public int hashCode() {
    return Objects.hash(width, height, format) * 31 + java.util.Arrays.hashCode(bytes);
  }

  @Override
  public String toString() {
    return "CanvasFrame[" + format + " " + width + "×" + height + ", " + bytes.length + " bytes]";
  }
}
