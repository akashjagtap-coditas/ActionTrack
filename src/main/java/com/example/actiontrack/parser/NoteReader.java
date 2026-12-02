package com.example.actiontrack.parser;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Reads a note file and classifies it (spec §4.1). Rules, first match wins: {@code UNREADABLE},
 * {@code EMPTY}, {@code NOT_TEXT}, then (in {@link #read}) {@code NO_DATE}. Pure: no database, no
 * clock, no people config.
 */
public class NoteReader {

  private static final byte[] BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

  private final NoteParser parser;

  public NoteReader() {
    this(new NoteParser());
  }

  public NoteReader(NoteParser parser) {
    this.parser = parser;
  }

  /**
   * Reads and fully parses a note: {@link NoteReadResult.Parsed} or {@link
   * NoteReadResult.Malformed}.
   */
  public NoteReadResult read(Path file) {
    NoteReadResult text = readText(file);
    if (text instanceof NoteReadResult.Text t) {
      return parser.parse(file, t);
    }
    return text;
  }

  /** Rules 1-3: {@link NoteReadResult.Text} or {@link NoteReadResult.Malformed}. */
  public NoteReadResult readText(Path file) {
    byte[] bytes;
    try {
      bytes = Files.readAllBytes(file);
    } catch (IOException e) {
      String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
      return NoteReadResult.Malformed.of(SkipReason.UNREADABLE, reason);
    }
    return decode(bytes);
  }

  /** Rules 2-3 on raw bytes. */
  public static NoteReadResult decode(byte[] bytes) {
    int start = startsWithBom(bytes) ? BOM.length : 0;
    if (isBlank(bytes, start)) {
      return NoteReadResult.Malformed.of(SkipReason.EMPTY);
    }
    String text;
    try {
      CharsetDecoder decoder =
          StandardCharsets.UTF_8
              .newDecoder()
              .onMalformedInput(CodingErrorAction.REPORT)
              .onUnmappableCharacter(CodingErrorAction.REPORT);
      text = decoder.decode(ByteBuffer.wrap(bytes, start, bytes.length - start)).toString();
    } catch (CharacterCodingException e) {
      return NoteReadResult.Malformed.of(SkipReason.NOT_TEXT);
    }
    if (text.indexOf('\u0000') >= 0 || tooManyControlChars(text)) {
      return NoteReadResult.Malformed.of(SkipReason.NOT_TEXT);
    }
    return new NoteReadResult.Text(splitLines(text), sha256(bytes));
  }

  /** Splits on {@code \r\n}, {@code \r} or {@code \n}; a final terminator adds no empty line. */
  public static List<String> splitLines(String text) {
    List<String> lines = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '\r' || c == '\n') {
        lines.add(current.toString());
        current.setLength(0);
        if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
          i++;
        }
      } else {
        current.append(c);
      }
    }
    if (current.length() > 0) {
      lines.add(current.toString());
    }
    return lines;
  }

  private static boolean startsWithBom(byte[] bytes) {
    return bytes.length >= 3 && bytes[0] == BOM[0] && bytes[1] == BOM[1] && bytes[2] == BOM[2];
  }

  private static boolean isBlank(byte[] bytes, int start) {
    for (int i = start; i < bytes.length; i++) {
      byte b = bytes[i];
      if (b != ' ' && b != '\t' && b != '\r' && b != '\n' && b != '\f' && b != 0x0B) {
        return false;
      }
    }
    return true;
  }

  private static boolean tooManyControlChars(String text) {
    long control =
        text.chars()
            .filter(c -> c != '\t' && c != '\r' && c != '\n')
            .filter(c -> c < 0x20 || (c >= 0x7F && c <= 0x9F))
            .count();
    return control * 10 > text.length();
  }

  static String sha256(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
