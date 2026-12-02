package com.example.actiontrack.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.resolver.DateExpressionGrammar.DateExpression;
import com.example.actiontrack.resolver.DateExpressionGrammar.Kind;
import java.time.DayOfWeek;
import java.util.Optional;
import java.util.regex.Matcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class DateExpressionGrammarTest {

  private static DateExpression classify(String text) {
    Optional<DateExpression> e = DateExpressionGrammar.classify(text);
    assertThat(e).as("classify(%s)", text).isPresent();
    return e.get();
  }

  /** The expression matched by {@code by|due EXPR} in {@code text}, or null. */
  private static String triggerExpr(String text) {
    Matcher m = DateExpressionGrammar.TRIGGER.matcher(text);
    return m.find() ? m.group("expr") : null;
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "2026-09-08 | ISO",
        "10 Sep | DMY",
        "16 September 2026 | DMY",
        "3rd Oct | DMY",
        "Wed 16 Sep | DMY",
        "Monday, 14 September 2026 | DMY",
        "15 October | DMY",
        "1st Jan. | DMY",
        "Oct 3rd | MDY",
        "Oct 3 | MDY",
        "October 3rd, 2026 | MDY",
        "Sept 22 2026 | MDY",
        "next Tuesday | NEXT_WD",
        "next fri | NEXT_WD",
        "EOD tomorrow | EOD_TMRW",
        "EOD | EOD",
        "eod | EOD",
        "tomorrow | TOMORROW",
        "Tomorrow | TOMORROW",
        "end of next week | END_NEXT_WK",
        "end of month | END_MONTH",
        "end of the month | END_MONTH",
        "mid-October | MID_MONTH",
        "mid October | MID_MONTH",
        "midOct | MID_MONTH",
        "Friday | WD",
        "Mon | WD",
        "Weds | WD",
        "Thurs | WD",
        "Tues | WD",
        "sunday | WD",
      })
  void everyKindIsRecognisedAndClassified(String text, Kind kind) {
    assertThat(classify(text).kind()).isEqualTo(kind);
  }

  @Test
  void isoFields() {
    DateExpression e = classify("2026-09-08");
    assertThat(e.year()).isEqualTo(2026);
    assertThat(e.month()).isEqualTo(9);
    assertThat(e.day()).isEqualTo(8);
  }

  @Test
  void dmyFieldsWithOrdinalAndOptionalYear() {
    DateExpression noYear = classify("3rd Oct");
    assertThat(noYear.year()).isNull();
    assertThat(noYear.month()).isEqualTo(10);
    assertThat(noYear.day()).isEqualTo(3);

    DateExpression withYear = classify("16 September 2026");
    assertThat(withYear.year()).isEqualTo(2026);
    assertThat(withYear.month()).isEqualTo(9);
    assertThat(withYear.day()).isEqualTo(16);
  }

  @Test
  void mdyFieldsWithOrdinalAndOptionalYear() {
    DateExpression noYear = classify("Oct 3rd");
    assertThat(noYear.year()).isNull();
    assertThat(noYear.month()).isEqualTo(10);
    assertThat(noYear.day()).isEqualTo(3);

    DateExpression withYear = classify("October 22nd, 2027");
    assertThat(withYear.year()).isEqualTo(2027);
    assertThat(withYear.month()).isEqualTo(10);
    assertThat(withYear.day()).isEqualTo(22);
  }

  @Test
  void weekdayFields() {
    assertThat(classify("Friday").weekday()).isEqualTo(DayOfWeek.FRIDAY);
    assertThat(classify("next Tuesday").weekday()).isEqualTo(DayOfWeek.TUESDAY);
    assertThat(classify("Thu").weekday()).isEqualTo(DayOfWeek.THURSDAY);
  }

  @Test
  void midMonthField() {
    assertThat(classify("mid-October").month()).isEqualTo(10);
  }

  @Test
  void orderEodTomorrowIsNotEod() {
    assertThat(classify("EOD tomorrow").kind()).isEqualTo(Kind.EOD_TMRW);
    assertThat(triggerExpr("ship it by EOD tomorrow")).isEqualTo("EOD tomorrow");
  }

  @Test
  void orderNextTuesdayIsNotTuesday() {
    assertThat(classify("next Tuesday").kind()).isEqualTo(Kind.NEXT_WD);
    assertThat(triggerExpr("ship it by next Tuesday")).isEqualTo("next Tuesday");
  }

  @Test
  void orderWeekdayPrefixedDateIsDmy() {
    DateExpression e = classify("Wed 16 Sep");
    assertThat(e.kind()).isEqualTo(Kind.DMY);
    assertThat(e.day()).isEqualTo(16);
    assertThat(e.month()).isEqualTo(9);
    assertThat(triggerExpr("ship it by Wed 16 Sep")).isEqualTo("Wed 16 Sep");
  }

  @ParameterizedTest
  @ValueSource(strings = {"Fridays", "10%", "next sprint", "the next review", "<date>"})
  void nonExpressionsAreNotClassified(String text) {
    assertThat(DateExpressionGrammar.classify(text)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"meet by Fridays", "cut costs by 10%", "due 2026-09-081", "by Mondays"})
  void boundaryRejectsLetterOrDigitAfterExpression(String text) {
    assertThat(triggerExpr(text)).isNull();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "send it by Friday. | Friday",
        "send it by Friday, then rest | Friday",
        "send it by Friday | Friday",
        "send it (by Friday) | Friday",
        "results due 15 October | 15 October",
        "send it BY FRIDAY | FRIDAY",
      })
  void boundaryAcceptsPunctuationOrEnd(String text, String expr) {
    assertThat(triggerExpr(text)).isEqualTo(expr);
  }
}
