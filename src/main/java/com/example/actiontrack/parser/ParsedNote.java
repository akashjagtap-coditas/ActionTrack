package com.example.actiontrack.parser;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * A fully parsed note (spec §4). Pure data: owners are not resolved and due phrases are not
 * resolved to dates.
 *
 * @param dateFallback true when the meeting date came from the file name (DATE_FALLBACK warning)
 * @param rawDateValue the unparsable date value, if the fallback was used because of it
 * @param dateLineNo the Date line, for the warning location
 */
public record ParsedNote(
    Path path,
    String fileName,
    String sha256,
    String title,
    LocalDate meetingDate,
    DateSource dateSource,
    boolean dateFallback,
    Optional<String> rawDateValue,
    Optional<Integer> dateLineNo,
    List<String> attendees,
    List<Item> items) {

  public ParsedNote {
    attendees = List.copyOf(attendees);
    items = List.copyOf(items);
  }

  /**
   * One item after splitting (FR-1.9).
   *
   * @param owner owner phrase, empty when none (EC-4)
   * @param task cleaned task text, helper appended
   * @param due due expression from free text, or the table Due cell
   * @param dueFromCell true when {@code due} is a table cell (resolved with cell rules)
   */
  public record Item(
      int lineNo,
      ItemKind kind,
      String rawLine,
      boolean checked,
      Optional<OwnerPhrase> owner,
      String task,
      Optional<String> due,
      boolean dueFromCell) {}
}
