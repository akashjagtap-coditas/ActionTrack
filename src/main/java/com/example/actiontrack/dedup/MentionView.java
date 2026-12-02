package com.example.actiontrack.dedup;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Optional;

/** One mention of an item, as the projector sees it (spec §7.4). */
public record MentionView(
    LocalDate meetingDate,
    String fileName,
    int lineNo,
    boolean checked,
    String taskText,
    Optional<String> ownerRaw,
    Optional<LocalDate> dueDate,
    Optional<String> dueRaw,
    Instant firstSeenAt) {

  public static final Comparator<MentionView> ORDER =
      Comparator.comparing(MentionView::meetingDate)
          .thenComparing(MentionView::fileName)
          .thenComparingInt(MentionView::lineNo);

  public boolean hasDue() {
    return dueDate.isPresent() || dueRaw.isPresent();
  }

  public String location() {
    return fileName + ":" + lineNo;
  }
}
