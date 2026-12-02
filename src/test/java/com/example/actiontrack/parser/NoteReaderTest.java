package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NoteReaderTest {

  private final NoteReader reader = new NoteReader();

  private static SkipReason reason(NoteReadResult r) {
    assertThat(r).isInstanceOf(NoteReadResult.Malformed.class);
    return ((NoteReadResult.Malformed) r).reason();
  }

  private static NoteReadResult.Text text(NoteReadResult r) {
    assertThat(r).isInstanceOf(NoteReadResult.Text.class);
    return (NoteReadResult.Text) r;
  }

  @Test
  void zeroBytesAndWhitespaceOnlyAreEmpty() {
    assertThat(reason(NoteReader.decode(new byte[0]))).isEqualTo(SkipReason.EMPTY);
    assertThat(reason(NoteReader.decode(" \t\r\n\n ".getBytes(StandardCharsets.UTF_8))))
        .isEqualTo(SkipReason.EMPTY);
  }

  @Test
  void bomOnlyIsEmpty() {
    byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, '\n'};
    assertThat(reason(NoteReader.decode(bom))).isEqualTo(SkipReason.EMPTY);
  }

  @Test
  void sampleEmptyNote() {
    assertThat(reason(reader.readText(Path.of("notes", "2026-09-09-notes-final-v2.md"))))
        .isEqualTo(SkipReason.EMPTY);
  }

  @Test
  void sampleBinaryNote() {
    assertThat(reason(reader.readText(Path.of("notes", "scratch.md"))))
        .isEqualTo(SkipReason.NOT_TEXT);
  }

  @Test
  void invalidUtf8IsNotText() {
    byte[] latin1 = "Café notes".getBytes(StandardCharsets.ISO_8859_1);
    assertThat(reason(NoteReader.decode(latin1))).isEqualTo(SkipReason.NOT_TEXT);
  }

  @Test
  void nulCharacterIsNotText() {
    assertThat(reason(NoteReader.decode("# A\u0000B\n".getBytes(StandardCharsets.UTF_8))))
        .isEqualTo(SkipReason.NOT_TEXT);
  }

  @Test
  void moreThanTenPercentControlCharactersIsNotText() {
    String s = "abcdefgh\u0001\u0002"; // 2 of 10 characters
    assertThat(reason(NoteReader.decode(s.getBytes(StandardCharsets.UTF_8))))
        .isEqualTo(SkipReason.NOT_TEXT);
    String ok = "abcdefghijklmnopqrst\u0001"; // 1 of 21
    assertThat(NoteReader.decode(ok.getBytes(StandardCharsets.UTF_8)))
        .isInstanceOf(NoteReadResult.Text.class);
  }

  @Test
  void unreadableFileIsUnreadable(@TempDir Path tmp) {
    NoteReadResult r = reader.readText(tmp.resolve("missing.md"));
    assertThat(reason(r)).isEqualTo(SkipReason.UNREADABLE);
    assertThat(((NoteReadResult.Malformed) r).message()).startsWith("could not be read: ");
  }

  @Test
  void allLineTerminatorsGiveTheSameLinesWithoutCarriageReturns() {
    var crlf = text(NoteReader.decode("a\r\nb\r\n\r\nc".getBytes(StandardCharsets.UTF_8)));
    var cr = text(NoteReader.decode("a\rb\r\rc\r".getBytes(StandardCharsets.UTF_8)));
    var lf = text(NoteReader.decode("a\nb\n\nc\n".getBytes(StandardCharsets.UTF_8)));

    assertThat(crlf.lines()).containsExactly("a", "b", "", "c");
    assertThat(cr.lines()).isEqualTo(crlf.lines());
    assertThat(lf.lines()).isEqualTo(crlf.lines());
    assertThat(crlf.lines()).noneMatch(l -> l.contains("\r"));
  }

  @Test
  void bomDoesNotShiftLineNumbers() {
    byte[] withBom = "﻿# Title\nDate: 2026-09-01\n".getBytes(StandardCharsets.UTF_8);
    assertThat(text(NoteReader.decode(withBom)).lines())
        .containsExactly("# Title", "Date: 2026-09-01");
  }

  @Test
  void sampleCrlfNoteHasNoCarriageReturns() throws Exception {
    Path file = Path.of("notes", "2026-10-02-finance-sync.md");
    assertThat(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).contains("\r\n");

    var lines = text(reader.readText(file)).lines();

    assertThat(lines.get(0)).isEqualTo("# Meeting: Finance sync");
    assertThat(lines).noneMatch(l -> l.contains("\r"));
  }
}
