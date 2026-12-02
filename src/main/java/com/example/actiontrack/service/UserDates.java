package com.example.actiontrack.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/** Parses dates typed on the command line ({@code --today}, {@code --due-before}). */
public final class UserDates {

  private UserDates() {}

  public static Optional<LocalDate> parseOptional(String value) {
    if (value == null) {
      return Optional.empty();
    }
    return Optional.of(parse(value));
  }

  public static LocalDate parse(String value) {
    if (value.matches("\\d{4}-\\d{2}-\\d{2}")) {
      try {
        return LocalDate.parse(value);
      } catch (DateTimeParseException e) {
        // fall through to the usage error
      }
    }
    throw new UsageException("'" + value + "' is not a date; use YYYY-MM-DD.");
  }
}
