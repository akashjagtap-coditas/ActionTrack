package com.example.actiontrack.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * One item as {@code list} and {@code followup} show it. {@code status} is {@code open}, {@code
 * overdue} or {@code done}; overdue is computed for the given today and never stored (spec §8).
 */
public record ItemView(
    long id,
    String status,
    String ownerState,
    Optional<String> ownerName,
    Optional<String> ownerRaw,
    List<String> candidates,
    Optional<LocalDate> due,
    Optional<String> dueRaw,
    String task,
    String source,
    String sourceTitle,
    LocalDate sourceDate,
    boolean closedManually,
    Optional<LocalDate> lastFollowup,
    List<Mention> mentions) {

  /** One mention, in (meeting date, file, line) order. */
  public record Mention(String file, LocalDate meetingDate, int line, boolean checked) {}
}
