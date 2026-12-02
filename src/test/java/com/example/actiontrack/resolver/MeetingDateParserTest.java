package com.example.actiontrack.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.parser.DateSource;
import com.example.actiontrack.resolver.MeetingDateParser.MeetingDate;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MeetingDateParserTest {

  private final MeetingDateParser parser = new MeetingDateParser();

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "2026-09-01 | 2026-09-01",
        "9 September 2026 | 2026-09-09",
        "Monday, 14 September 2026 | 2026-09-14",
        "Mon 14 Sep 2026 | 2026-09-14",
        "1st October 2026 | 2026-10-01",
        "  2026-10-02  | 2026-10-02",
        "9 september 2026 | 2026-09-09",
      })
  void supportedFormsParse(String value, LocalDate expected) {
    assertThat(parser.parse(value)).contains(expected);
  }

  @Test
  void weekdayPrefixIsNotChecked() {
    // 14 September 2026 is a Monday; a wrong weekday is ignored [A-8].
    assertThat(parser.parse("Friday, 14 September 2026")).contains(LocalDate.of(2026, 9, 14));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "9 September",
        "Monday, 14 September",
        "sometime last week",
        "2026-02-30",
        "31 September 2026",
        "September 9 2026",
        "",
        "tomorrow"
      })
  void unsupportedOrInvalidValuesDoNotParse(String value) {
    assertThat(parser.parse(value)).isEmpty();
  }

  @Test
  void nullDoesNotParse() {
    assertThat(parser.parse(null)).isEmpty();
  }

  @Test
  void headerValueWinsAndKeepsItsSource() {
    Optional<MeetingDate> d =
        parser.resolve(
            Optional.of("2026-09-16"),
            Optional.of(DateSource.FRONT_MATTER),
            "2026-09-01-other-date.md");

    assertThat(d)
        .contains(new MeetingDate(LocalDate.of(2026, 9, 16), DateSource.FRONT_MATTER, false));
  }

  @Test
  void unparsableValueFallsBackToFileNameFlaggedAsFilename() {
    Optional<MeetingDate> d =
        parser.resolve(
            Optional.of("sometime last week"),
            Optional.of(DateSource.DATE_LINE),
            "2026-10-03-sales-pipeline.md");

    assertThat(d).contains(new MeetingDate(LocalDate.of(2026, 10, 3), DateSource.FILENAME, true));
  }

  @Test
  void missingValueFallsBackToFileName() {
    Optional<MeetingDate> d =
        parser.resolve(Optional.empty(), Optional.empty(), "2026-09-23-standup.md");

    assertThat(d).contains(new MeetingDate(LocalDate.of(2026, 9, 23), DateSource.FILENAME, true));
  }

  @Test
  void invalidFileNameDateIsNotAFallback() {
    assertThat(parser.resolve(Optional.empty(), Optional.empty(), "2026-02-30-notes.md")).isEmpty();
    assertThat(parser.fromFileName("2026-13-01-notes.md")).isEmpty();
  }

  @Test
  void fileNameDateMustBeAPrefix() {
    assertThat(parser.fromFileName("notes-2026-09-01.md")).isEmpty();
  }

  @Test
  void noValueAndNoFileNameDateIsNone() {
    assertThat(parser.resolve(Optional.empty(), Optional.empty(), "untitled.md")).isEmpty();
    assertThat(
            parser.resolve(
                Optional.of("sometime last week"), Optional.of(DateSource.DATE_LINE), "x.md"))
        .isEmpty();
  }
}
