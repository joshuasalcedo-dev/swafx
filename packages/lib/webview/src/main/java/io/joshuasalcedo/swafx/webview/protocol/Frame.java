package io.joshuasalcedo.swafx.webview.protocol;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A protocol message (PROTOCOL.md §1): a subject, headers, and a payload nobody in the middle reads.
 *
 * <pre>
 * MSG &lt;subject&gt; &lt;header-length&gt; &lt;payload-length&gt;\r\n
 * &lt;header block&gt;
 * &lt;payload&gt;
 * </pre>
 *
 * <p>{@link #decode} checks a frame in the order of §1.2 and stops at the first failure, so it names
 * the same {@link FrameError} as every other implementation for the same bad frame; the conformance
 * fixtures in {@code packages/crates/webview/protocol/fixtures} are the shared cases. {@link
 * #toString()} never shows the payload: replies may carry credentials.
 */
public record Frame(String subject, List<Header> headers, byte[] payload) {

  /** §1.3: the longest subject, in bytes. */
  public static final int MAX_SUBJECT = 256;
  /** §1.3: the largest header block, in bytes. */
  public static final long MAX_HEADERS = 64 * 1024;
  /** §1.3: the largest payload, in bytes. */
  public static final long MAX_PAYLOAD = 64 * 1024 * 1024;
  /** §1.2: the first line is found within this many bytes. */
  private static final int MAX_LINE = 300;

  /** One {@code Name: value} header (§3). Names compare without regard to case. */
  public record Header(String name, String value) {
    public Header {
      Objects.requireNonNull(name, "name");
      Objects.requireNonNull(value, "value");
    }
  }

  public Frame {
    Objects.requireNonNull(subject, "subject");
    headers = List.copyOf(headers);
    Objects.requireNonNull(payload, "payload");
  }

  /** An empty message to {@code subject}. */
  public static Frame of(String subject) {
    return new Frame(subject, List.of(), new byte[0]);
  }

  /** This frame with one more header. */
  public Frame with(String name, String value) {
    List<Header> more = new ArrayList<>(headers);
    more.add(new Header(name, value));
    return new Frame(subject, more, payload);
  }

  /** This frame with {@code bytes} as its payload, described by a {@code Content-Type} header. */
  public Frame withPayload(byte[] bytes, String contentType) {
    return new Frame(subject, headers, bytes).with("Content-Type", contentType);
  }

  /** The first value of header {@code name}, compared without regard to case; null if absent. */
  public @Nullable String header(String name) {
    for (Header header : headers) {
      if (header.name().equalsIgnoreCase(name)) return header.value();
    }
    return null;
  }

  /** The frame's bytes (§1.1). */
  public byte[] encode() {
    ByteArrayOutputStream block = new ByteArrayOutputStream();
    for (Header header : headers) {
      block.writeBytes((header.name() + ": " + header.value() + "\r\n").getBytes(StandardCharsets.UTF_8));
    }
    block.writeBytes(new byte[] {'\r', '\n'});
    byte[] line = ("MSG " + subject + " " + block.size() + " " + payload.length + "\r\n")
        .getBytes(StandardCharsets.US_ASCII);
    ByteArrayOutputStream frame = new ByteArrayOutputStream(line.length + block.size() + payload.length);
    frame.writeBytes(line);
    frame.writeBytes(block.toByteArray());
    frame.writeBytes(payload);
    return frame.toByteArray();
  }

  /**
   * Decodes one frame, checking in the order of §1.2.
   *
   * @throws FrameException naming the first check that failed
   */
  public static Frame decode(byte[] frame) throws FrameException {
    // 1. the line
    int end = -1;
    for (int i = 0; i + 1 < frame.length && i <= MAX_LINE; i++) {
      if (frame[i] == '\r' && frame[i + 1] == '\n') {
        end = i;
        break;
      }
    }
    if (end < 0) throw new FrameException(FrameError.BAD_LINE);
    for (int i = 0; i < end; i++) {
      if (frame[i] < 0x20 || frame[i] > 0x7e) throw new FrameException(FrameError.BAD_LINE);
    }
    String[] parts = new String(frame, 0, end, StandardCharsets.US_ASCII).split(" ", -1);
    if (parts.length != 4 || !parts[0].equals("MSG") || parts[1].isEmpty() || parts[2].isEmpty()
        || parts[3].isEmpty()) {
      throw new FrameException(FrameError.BAD_LINE);
    }
    // 2. the subject
    String subject = parts[1];
    if (subject.length() > MAX_SUBJECT) throw new FrameException(FrameError.TOO_LARGE);
    if (!validSubject(subject)) throw new FrameException(FrameError.BAD_SUBJECT);
    // 3. the lengths
    long headerLength = length(parts[2]);
    long payloadLength = length(parts[3]);
    if (headerLength < 2) throw new FrameException(FrameError.BAD_LENGTH);
    // 4. the limits, from the line alone
    if (headerLength > MAX_HEADERS || payloadLength > MAX_PAYLOAD) throw new FrameException(FrameError.TOO_LARGE);
    // 5. exactly that many bytes follow
    long rest = frame.length - end - 2L;
    if (rest < headerLength + payloadLength) throw new FrameException(FrameError.TRUNCATED);
    if (rest > headerLength + payloadLength) throw new FrameException(FrameError.BAD_LENGTH);
    // 6. the header block
    int blockStart = end + 2;
    int payloadStart = blockStart + (int) headerLength;
    return new Frame(subject, headers(Arrays.copyOfRange(frame, blockStart, payloadStart)),
        Arrays.copyOfRange(frame, payloadStart, frame.length));
  }

  private static long length(String digits) throws FrameException {
    boolean plain = digits.chars().allMatch(c -> c >= '0' && c <= '9')
        && (digits.equals("0") || digits.charAt(0) != '0');
    if (!plain) throw new FrameException(FrameError.BAD_LENGTH);
    try {
      return Long.parseLong(digits);
    } catch (NumberFormatException tooBig) {
      throw new FrameException(FrameError.BAD_LENGTH);
    }
  }

  /**
   * A header block: {@code Name: value\r\n} lines, then an empty line (§3).
   *
   * @throws FrameException {@link FrameError#BAD_HEADER} if it is not one
   */
  public static List<Header> headers(byte[] block) throws FrameException {
    String text;
    try {
      text = StandardCharsets.UTF_8.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(block))
          .toString();
    } catch (CharacterCodingException e) {
      throw new FrameException(FrameError.BAD_HEADER);
    }
    if (!text.endsWith("\r\n")) throw new FrameException(FrameError.BAD_HEADER);
    String lines = text.substring(0, text.length() - 2);
    if (!lines.isEmpty() && !lines.endsWith("\r\n")) throw new FrameException(FrameError.BAD_HEADER);
    List<Header> headers = new ArrayList<>();
    if (lines.isEmpty()) return headers;
    for (String line : lines.substring(0, lines.length() - 2).split("\r\n", -1)) {
      if (line.indexOf('\r') >= 0 || line.indexOf('\n') >= 0) throw new FrameException(FrameError.BAD_HEADER);
      int colon = line.indexOf(':');
      if (colon <= 0) throw new FrameException(FrameError.BAD_HEADER);
      String name = line.substring(0, colon);
      for (int i = 0; i < name.length(); i++) {
        char c = name.charAt(i);
        if (!(asciiAlphanumeric(c) || c == '-')) throw new FrameException(FrameError.BAD_HEADER);
      }
      headers.add(new Header(name, trim(line.substring(colon + 1))));
    }
    return headers;
  }

  private static String trim(String value) {
    int start = 0;
    int end = value.length();
    while (start < end && (value.charAt(start) == ' ' || value.charAt(start) == '\t')) start++;
    while (end > start && (value.charAt(end - 1) == ' ' || value.charAt(end - 1) == '\t')) end--;
    return value.substring(start, end);
  }

  /** Tokens of {@code A-Z a-z 0-9 - _} separated by single dots, at most 256 bytes (§2). */
  public static boolean validSubject(String subject) {
    if (subject.getBytes(StandardCharsets.UTF_8).length > MAX_SUBJECT) return false;
    for (String token : subject.split("\\.", -1)) {
      if (!validToken(token)) return false;
    }
    return true;
  }

  /** One or more of {@code A-Z a-z 0-9 - _} (§2). */
  public static boolean validToken(String token) {
    if (token.isEmpty()) return false;
    for (int i = 0; i < token.length(); i++) {
      char c = token.charAt(i);
      if (!(asciiAlphanumeric(c) || c == '-' || c == '_')) return false;
    }
    return true;
  }

  private static boolean asciiAlphanumeric(char c) {
    return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9');
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Frame that && subject.equals(that.subject) && headers.equals(that.headers)
        && Arrays.equals(payload, that.payload);
  }

  @Override
  public int hashCode() {
    return 31 * (31 * subject.hashCode() + headers.hashCode()) + Arrays.hashCode(payload);
  }

  @Override
  public String toString() {
    return "Frame[" + subject + ", " + headers + ", " + payload.length + " bytes]";
  }
}
