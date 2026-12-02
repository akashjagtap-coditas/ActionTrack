package com.example.actiontrack.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.parser.DuePhraseExtractor;
import com.example.actiontrack.resolver.DueResolution.Resolved;
import com.example.actiontrack.resolver.DueResolution.Unresolvable;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DueDateResolverTest {

  private final DueDateResolver resolver = new DueDateResolver();
  private final DuePhraseExtractor extractor = new DuePhraseExtractor();

  /** Extracts the due phrase from a free-text task (spec §5.2) and resolves it (spec §5.3). */
  private Optional<DueResolution> resolveFreeText(String phrase, LocalDate meeting) {
    return extractor
        .extract("do the thing " + phrase, Optional.empty())
        .due()
        .map(expr -> resolver.resolve(expr, meeting));
  }

  /** Every resolving free-text row of spec §5.4. */
  @ParameterizedTest(name = "{0} on {1} -> {2}")
  @CsvSource(
      delimiter = '|',
      value = {
        "by 2026-09-08 | 2026-09-01 | 2026-09-08",
        "by 10 Sep | 2026-09-03 | 2026-09-10",
        "by 5 Jan | 2026-12-20 | 2027-01-05",
        "by 18 Sep | 2026-09-14 | 2026-09-18",
        "by Wed 16 Sep | 2026-09-14 | 2026-09-16",
        "by Oct 3rd | 2026-09-30 | 2026-10-03",
        "due 15 October | 2026-09-30 | 2026-10-15",
        "by 16 September 2026 | 2026-12-01 | 2026-09-16",
        "by 16 September 2026 | 2026-01-01 | 2026-09-16",
        "by Friday | 2026-09-01 | 2026-09-04",
        "by Mon | 2026-09-18 | 2026-09-21",
        "by Friday | 2026-10-09 | 2026-10-16",
        "by Friday | 2026-10-03 | 2026-10-09",
        "by next Tuesday | 2026-10-05 | 2026-10-13",
        "tomorrow | 2026-09-30 | 2026-10-01",
        "by tomorrow | 2026-09-02 | 2026-09-03",
        "by EOD | 2026-10-08 | 2026-10-08",
        "by EOD tomorrow | 2026-09-21 | 2026-09-22",
        "by end of next week | 2026-09-03 | 2026-09-11",
        "by end of month | 2026-09-14 | 2026-09-30",
        "by mid-October | 2026-09-30 | 2026-10-15",
      })
  void supportedPhrasesTable(String phrase, LocalDate meeting, LocalDate expected) {
    assertThat(resolveFreeText(phrase, meeting)).contains(new Resolved(expected));
  }

  @Test
  void tableDueIsoCell() {
    assertThat(resolver.resolveCell("2026-10-09", LocalDate.of(2026, 9, 30)))
        .contains(new Resolved(LocalDate.of(2026, 10, 9)));
  }

  @Test
  void tableDueCellAllowsLeadingTrigger() {
    assertThat(resolver.resolveCell("by Friday", LocalDate.of(2026, 9, 1)))
        .contains(new Resolved(LocalDate.of(2026, 9, 4)));
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {"by 31 Sep | 31 Sep", "by 2026-02-30 | 2026-02-30"})
  void invalidCalendarDatesAreUnresolvableWithRaw(String phrase, String raw) {
    assertThat(resolveFreeText(phrase, LocalDate.of(2026, 9, 14))).contains(new Unresolvable(raw));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"on 2026-10-14", "from 9 Oct", "for November", "before the next review", "by 10%"})
  void nonTriggersGiveNoDue(String phrase) {
    assertThat(resolveFreeText(phrase, LocalDate.of(2026, 9, 30))).isEmpty();
  }

  @Test
  void midMonthBeforeMeetingMonthRollsToNextYear() {
    assertThat(resolver.resolve("mid-March", LocalDate.of(2026, 9, 30)))
        .isEqualTo(new Resolved(LocalDate.of(2027, 3, 15)));
  }

  @Test
  void midMonthOfTheMeetingMonthDoesNotRoll() {
    // A-11: rolls by month, not by day.
    assertThat(resolver.resolve("mid-September", LocalDate.of(2026, 9, 20)))
        .isEqualTo(new Resolved(LocalDate.of(2026, 9, 15)));
  }

  @Test
  void leapDayInLeapYearResolves() {
    assertThat(resolver.resolve("29 Feb", LocalDate.of(2028, 1, 10)))
        .isEqualTo(new Resolved(LocalDate.of(2028, 2, 29)));
  }

  @Test
  void leapDayRolledIntoNonLeapYearIsRevalidatedAndUnresolvable() {
    // 2028-02-29 is before the meeting, so it rolls to 2029, where 29 Feb does not exist.
    assertThat(resolver.resolve("29 Feb", LocalDate.of(2028, 3, 1)))
        .isEqualTo(new Unresolvable("29 Feb"));
  }

  @Test
  void leapDayInNonLeapMeetingYearIsUnresolvable() {
    assertThat(resolver.resolve("29 Feb", LocalDate.of(2027, 1, 10)))
        .isEqualTo(new Unresolvable("29 Feb"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"-", "—", "n/a", "N/A", "", "   "})
  void emptyOrPlaceholderTableCellsMeanNoDue(String cell) {
    assertThat(resolver.resolveCell(cell, LocalDate.of(2026, 9, 30))).isEmpty();
  }

  @Test
  void nullTableCellMeansNoDue() {
    assertThat(resolver.resolveCell(null, LocalDate.of(2026, 9, 30))).isEmpty();
  }

  @Test
  void nonMatchingTableCellIsUnresolvable() {
    assertThat(resolver.resolveCell("next sprint", LocalDate.of(2026, 9, 30)))
        .contains(new Unresolvable("next sprint"));
  }

  @Test
  void nonMatchingExpressionIsUnresolvable() {
    assertThat(resolver.resolve("next sprint", LocalDate.of(2026, 9, 30)))
        .isEqualTo(new Unresolvable("next sprint"));
  }
}
