package com.example.actiontrack.resolver;

import java.time.DayOfWeek;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Date-expression grammar of spec §5.1. Alternatives are tried in the listed order. */
public final class DateExpressionGrammar {

  public static final String MONTH =
      "(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|June?|July?|Aug(?:ust)?"
          + "|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\\.?";
  public static final String WEEKDAY =
      "(?:Mon(?:day)?|Tue(?:s(?:day)?)?|Wed(?:nesday|s)?|Thu(?:r(?:s(?:day)?)?)?"
          + "|Fri(?:day)?|Sat(?:urday)?|Sun(?:day)?)";
  public static final String DAY = "\\d{1,2}(?:st|nd|rd|th)?";

  /** Expression kinds, in match order. */
  public enum Kind {
    ISO("\\d{4}-\\d{2}-\\d{2}"),
    DMY(
        "(?:(?<wd>"
            + WEEKDAY
            + "),?\\s+)?(?<d>"
            + DAY
            + ")\\s+(?<m>"
            + MONTH
            + ")(?:\\s+(?<y>\\d{4}))?"),
    MDY(
        "(?:(?<wd>"
            + WEEKDAY
            + "),?\\s+)?(?<m>"
            + MONTH
            + ")\\s+(?<d>"
            + DAY
            + ")(?:,?\\s+(?<y>\\d{4}))?"),
    NEXT_WD("next\\s+(?<wd>" + WEEKDAY + ")"),
    EOD_TMRW("EOD\\s+tomorrow"),
    EOD("EOD"),
    TOMORROW("tomorrow"),
    END_NEXT_WK("end\\s+of\\s+next\\s+week"),
    END_MONTH("end\\s+of\\s+(?:the\\s+)?month"),
    MID_MONTH("mid-?\\s?(?<m>" + MONTH + ")"),
    WD("(?<wd>" + WEEKDAY + ")");

    final String regex;
    final Pattern whole;

    Kind(String regex) {
      this.regex = regex;
      this.whole = Pattern.compile("^(?:" + regex + ")$", Pattern.CASE_INSENSITIVE);
    }
  }

  /** {@code EXPR}: any kind, without named groups, followed by a non-letter/digit or end. */
  public static final String EXPR;

  static {
    StringBuilder sb = new StringBuilder("(?:");
    Kind[] kinds = Kind.values();
    for (int i = 0; i < kinds.length; i++) {
      sb.append(i == 0 ? "" : "|").append(kinds[i].regex.replaceAll("\\?<\\w+>", "?:"));
    }
    EXPR = sb.append(")").toString();
  }

  /** {@code by|due EXPR}, case-insensitive (spec §5.2). */
  public static final Pattern TRIGGER =
      Pattern.compile(
          "\\b(?:by|due)\\s+(?<expr>" + EXPR + ")(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE);

  /** A classified expression. Numeric fields are null when the kind has none. */
  public record DateExpression(
      Kind kind, String text, Integer year, Integer month, Integer day, DayOfWeek weekday) {}

  private DateExpressionGrammar() {}

  /** Classifies a whole expression, e.g. {@code Wed 16 Sep} → DMY. */
  public static Optional<DateExpression> classify(String text) {
    String t = text.strip();
    for (Kind kind : Kind.values()) {
      Matcher m = kind.whole.matcher(t);
      if (m.matches()) {
        return Optional.of(build(kind, t, m));
      }
    }
    return Optional.empty();
  }

  private static DateExpression build(Kind kind, String text, Matcher m) {
    return switch (kind) {
      case ISO ->
          new DateExpression(
              kind,
              text,
              Integer.parseInt(text.substring(0, 4)),
              Integer.parseInt(text.substring(5, 7)),
              Integer.parseInt(text.substring(8, 10)),
              null);
      case DMY, MDY ->
          new DateExpression(
              kind,
              text,
              m.group("y") == null ? null : Integer.parseInt(m.group("y")),
              month(m.group("m")),
              Integer.parseInt(m.group("d").replaceAll("\\D", "")),
              null);
      case NEXT_WD, WD -> new DateExpression(kind, text, null, null, null, weekday(m.group("wd")));
      case MID_MONTH -> new DateExpression(kind, text, null, month(m.group("m")), null, null);
      default -> new DateExpression(kind, text, null, null, null, null);
    };
  }

  public static int month(String name) {
    String p = name.toLowerCase(Locale.ROOT).substring(0, 3);
    List<String> months =
        List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");
    return months.indexOf(p) + 1;
  }

  public static DayOfWeek weekday(String name) {
    String p = name.toLowerCase(Locale.ROOT).substring(0, 2);
    return switch (p) {
      case "mo" -> DayOfWeek.MONDAY;
      case "tu" -> DayOfWeek.TUESDAY;
      case "we" -> DayOfWeek.WEDNESDAY;
      case "th" -> DayOfWeek.THURSDAY;
      case "fr" -> DayOfWeek.FRIDAY;
      case "sa" -> DayOfWeek.SATURDAY;
      default -> DayOfWeek.SUNDAY;
    };
  }
}
