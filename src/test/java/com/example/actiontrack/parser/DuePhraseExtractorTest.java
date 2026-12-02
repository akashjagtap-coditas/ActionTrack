package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.parser.DuePhraseExtractor.Extraction;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DuePhraseExtractorTest {

  private final DuePhraseExtractor extractor = new DuePhraseExtractor();

  private Extraction extract(String rest) {
    return extractor.extract(rest, Optional.empty());
  }

  /**
   * Due phrase and task columns of the spec §4.5 example table (AC-FR-1.9). Input is the text after
   * the owner phrase; the helper column is the {@code (with X)} helper, if any.
   */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "send the revised quote to Acme by Friday | | Friday | send the revised quote to Acme",
        "send revised quote to Acme — by Friday | | Friday | send revised quote to Acme",
        "audit colour contrast on the dashboard by Mon | | Mon | audit colour contrast on the dashboard",
        "agree on the component API by Wednesday | | Wednesday | agree on the component API",
        "collect user feedback on the prototype by 2026-09-25 | Priya | 2026-09-25 | collect user feedback on the prototype (with Priya)",
        "cut cloud costs by 10% — proposal by 2026-10-09 | | 2026-10-09 | cut cloud costs by 10% — proposal",
        "run the customer survey, results due 15 October | | 15 October | run the customer survey, results",
        "circulate the offsite summary tomorrow | | tomorrow | circulate the offsite summary",
        "demo the portal to Acme on 2026-10-14 | | | demo the portal to Acme on 2026-10-14",
        "Book the venue | | | Book the venue",
      })
  void specExampleTable(String rest, String helper, String due, String task) {
    Extraction ex = extractor.extract(rest, Optional.ofNullable(helper));

    assertThat(ex.due()).isEqualTo(Optional.ofNullable(due));
    assertThat(ex.task()).isEqualTo(task);
  }

  @Test
  void rightmostTriggerWins() {
    Extraction ex = extract("cut cloud costs by 10% — proposal by 2026-10-09");

    assertThat(ex.due()).contains("2026-10-09");
    assertThat(ex.task()).isEqualTo("cut cloud costs by 10% — proposal");
  }

  @Test
  void rightmostOfTwoDateTriggersWins() {
    Extraction ex = extract("draft by Friday and send due 2026-10-09");

    assertThat(ex.due()).contains("2026-10-09");
    assertThat(ex.task()).isEqualTo("draft by Friday and send");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "circulate the summary tomorrow | circulate the summary",
        "circulate the summary tomorrow. | circulate the summary",
        "circulate the summary tomorrow! | circulate the summary",
        "circulate the summary Tomorrow   | circulate the summary",
        "circulate the summary by tomorrow | circulate the summary",
      })
  void trailingTomorrow(String rest, String task) {
    Extraction ex = extract(rest);

    assertThat(ex.due()).hasValueSatisfying(d -> assertThat(d).isEqualToIgnoringCase("tomorrow"));
    assertThat(ex.task()).isEqualTo(task);
  }

  @Test
  void tomorrowNotAtTheEndIsNotADue() {
    Extraction ex = extract("plan tomorrow's demo");

    assertThat(ex.due()).isEmpty();
    assertThat(ex.task()).isEqualTo("plan tomorrow's demo");
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "demo the portal to Acme on 2026-10-14",
        "start the rollout from 9 Oct",
        "book the venue for November",
        "fix it before the next review",
        "cut cloud costs by 10%",
        "meet by Fridays",
        "finish by the next sprint",
      })
  void nonTriggersKeepTextAndGiveNoDue(String rest) {
    Extraction ex = extract(rest);

    assertThat(ex.due()).isEmpty();
    assertThat(ex.task()).isEqualTo(rest);
  }

  @Test
  void helperIsAppended() {
    Extraction ex = extractor.extract("collect feedback by Friday", Optional.of("Priya"));

    assertThat(ex.task()).isEqualTo("collect feedback (with Priya)");
    assertThat(ex.due()).contains("Friday");
  }

  @Test
  void helperIsAppendedWithoutDue() {
    Extraction ex = extractor.extract("collect feedback", Optional.of("Priya"));

    assertThat(ex.task()).isEqualTo("collect feedback (with Priya)");
    assertThat(ex.due()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "'send the quote —' | send the quote",
        "'send the quote,' | send the quote",
        "'send the quote.' | send the quote",
        "'send the quote ;:' | send the quote",
        "'send the quote — by Friday.' | send the quote",
        "'send the quote, by Friday' | send the quote",
        "'  send   the    quote  ' | send the quote",
      })
  void trailingPunctuationIsStrippedAndWhitespaceCollapsed(String rest, String task) {
    assertThat(extract(rest).task()).isEqualTo(task);
  }

  @Test
  void onlyOneTrailingDotIsStripped() {
    assertThat(extract("wait for it...").task()).isEqualTo("wait for it..");
  }

  @Test
  void noDuePhraseGivesNone() {
    Extraction ex = extract("Sam to chase the vendor");

    assertThat(ex.due()).isEmpty();
    assertThat(ex.task()).isEqualTo("Sam to chase the vendor");
  }
}
