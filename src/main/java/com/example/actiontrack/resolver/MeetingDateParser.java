package com.example.actiontrack.resolver;

import com.example.actiontrack.parser.DateSource;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Meeting dates (FR-1.3, EC-26, spec §4.3). Year required; file-name fallback [A-9]. */
public class MeetingDateParser {

  private static final Pattern ISO = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$");
  private static final Pattern DMY =
      Pattern.compile(
          "^(?:"
              + DateExpressionGrammar.WEEKDAY
              + ",?\\s+)?("
              + DateExpressionGrammar.DAY
              + ")\\s+("
              + DateExpressionGrammar.MONTH
              + ")\\s+(\\d{4})$",
          Pattern.CASE_INSENSITIVE);
  private static final Pattern FILE_PREFIX = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})");

  /** A meeting date and where it came from; {@code fallback} means a DATE_FALLBACK warning. */
  public record MeetingDate(LocalDate date, DateSource source, boolean fallback) {}

  public Optional<LocalDate> parse(String value) {
    if (value == null) {
      return Optional.empty();
    }
    String v = value.strip();
    try {
      Matcher m = ISO.matcher(v);
      if (m.matches()) {
        return Optional.of(LocalDate.of(i(m, 1), i(m, 2), i(m, 3)));
      }
      m = DMY.matcher(v);
      if (m.matches()) {
        int day = Integer.parseInt(m.group(1).replaceAll("\\D", ""));
        return Optional.of(
            LocalDate.of(
                Integer.parseInt(m.group(3)), DateExpressionGrammar.month(m.group(2)), day));
      }
    } catch (DateTimeException e) {
      return Optional.empty();
    }
    return Optional.empty();
  }

  public Optional<LocalDate> fromFileName(String fileName) {
    Matcher m = FILE_PREFIX.matcher(fileName);
    if (!m.find()) {
      return Optional.empty();
    }
    try {
      return Optional.of(LocalDate.of(i(m, 1), i(m, 2), i(m, 3)));
    } catch (DateTimeException e) {
      return Optional.empty();
    }
  }

  /** Header value first, else the file name with a warning; empty means NO_DATE. */
  public Optional<MeetingDate> resolve(
      Optional<String> value, Optional<DateSource> source, String fileName) {
    Optional<LocalDate> parsed = value.flatMap(this::parse);
    if (parsed.isPresent()) {
      return Optional.of(new MeetingDate(parsed.get(), source.orElse(DateSource.DATE_LINE), false));
    }
    return fromFileName(fileName).map(d -> new MeetingDate(d, DateSource.FILENAME, true));
  }

  private static int i(Matcher m, int group) {
    return Integer.parseInt(m.group(group));
  }
}
