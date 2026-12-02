package com.example.actiontrack.parser;

import java.util.List;

/** Result of reading one note file: its text lines, a fully parsed note, or a skip reason. */
public sealed interface NoteReadResult {

  /**
   * Decoded text. {@code lines.get(i)} is physical line {@code i + 1}; no element contains {@code
   * \r} or {@code \n}. A UTF-8 BOM is removed and does not shift numbering.
   */
  record Text(List<String> lines, String sha256) implements NoteReadResult {
    public Text {
      lines = List.copyOf(lines);
    }
  }

  /** A note that could be read and has a usable meeting date. */
  record Parsed(ParsedNote note) implements NoteReadResult {}

  /** A note skipped with a reason (EC-25). */
  record Malformed(SkipReason reason, String message) implements NoteReadResult {
    public static Malformed of(SkipReason reason, Object... args) {
      return new Malformed(reason, reason.message(args));
    }
  }
}
