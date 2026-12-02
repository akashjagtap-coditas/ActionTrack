package com.example.actiontrack.resolver;

import com.example.actiontrack.resolver.DateExpressionGrammar.DateExpression;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.Optional;

/** Resolves due expressions against the meeting date (FR-1.10, EC-14..EC-19, spec §5.3). */
public class DueDateResolver {

  /** Resolves a free-text due expression (already matched by the grammar). */
  public DueResolution resolve(String expression, LocalDate meeting) {
    return DateExpressionGrammar.classify(expression)
        .map(e -> resolve(e, meeting))
        .orElse(new DueResolution.Unresolvable(expression.strip()));
  }

  /** A table Due cell: empty for no due date; non-matching text is Unresolvable. */
  public Optional<DueResolution> resolveCell(String cell, LocalDate meeting) {
    String c = cell == null ? "" : cell.strip();
    String lower = c.toLowerCase(Locale.ROOT);
    if (c.isEmpty() || c.equals("-") || c.equals("—") || lower.equals("n/a")) {
      return Optional.empty();
    }
    String expr = c.replaceFirst("(?i)^(?:by|due)\\s+", "");
    return Optional.of(
        DateExpressionGrammar.classify(expr)
            .map(e -> resolve(e, meeting))
            .orElse(new DueResolution.Unresolvable(c)));
  }

  public DueResolution resolve(DateExpression e, LocalDate m) {
    try {
      LocalDate monday = m.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
      LocalDate date =
          switch (e.kind()) {
            case ISO -> LocalDate.of(e.year(), e.month(), e.day());
            case DMY, MDY ->
                e.year() != null
                    ? LocalDate.of(e.year(), e.month(), e.day())
                    : rollYear(m, e.month(), e.day());
            case WD -> m.with(TemporalAdjusters.next(e.weekday()));
            case NEXT_WD -> monday.plusDays(7 + e.weekday().getValue() - 1);
            case TOMORROW, EOD_TMRW -> m.plusDays(1);
            case EOD -> m;
            case END_NEXT_WK -> monday.plusDays(11);
            case END_MONTH -> m.with(TemporalAdjusters.lastDayOfMonth());
            case MID_MONTH ->
                LocalDate.of(
                    e.month() < m.getMonthValue() ? m.getYear() + 1 : m.getYear(), e.month(), 15);
          };
      return new DueResolution.Resolved(date);
    } catch (DateTimeException ex) {
      return new DueResolution.Unresolvable(e.text());
    }
  }

  private static LocalDate rollYear(LocalDate m, int month, int day) {
    LocalDate d = LocalDate.of(m.getYear(), month, day);
    return d.isBefore(m) ? LocalDate.of(m.getYear() + 1, month, day) : d;
  }
}
