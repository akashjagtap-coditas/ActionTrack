package com.example.actiontrack.mail;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The short, neutral follow-up template (FR-4.2, FR-4.3, spec §9.2, A-16). */
public class DraftComposer {

  /** One open item for the draft. */
  public record DraftItem(
      long id, String task, Optional<LocalDate> due, String meetingTitle, LocalDate meetingDate) {}

  private static final Comparator<DraftItem> ORDER =
      Comparator.comparing((DraftItem i) -> i.due().isEmpty())
          .thenComparing(i -> i.due().orElse(LocalDate.MAX))
          .thenComparingLong(DraftItem::id);

  public Draft compose(
      String fullName,
      String email,
      Optional<String> sender,
      List<DraftItem> items,
      LocalDate today) {
    List<DraftItem> overdue = new ArrayList<>();
    List<DraftItem> open = new ArrayList<>();
    for (DraftItem i : items) {
      (i.due().isPresent() && i.due().get().isBefore(today) ? overdue : open).add(i);
    }
    overdue.sort(ORDER);
    open.sort(ORDER);

    StringBuilder b = new StringBuilder();
    b.append("Hi ").append(fullName.strip().split("\\s+")[0]).append(",\n\n");
    b.append("These action items are still open as of ").append(today).append(".\n\n");
    if (!overdue.isEmpty()) {
      b.append("Overdue\n");
      overdue.forEach(i -> b.append(line(i)));
      b.append("\n");
    }
    if (!open.isEmpty()) {
      b.append("Open\n");
      open.forEach(i -> b.append(line(i)));
      b.append("\n");
    }
    b.append("Thanks,");
    sender.ifPresent(s -> b.append("\n").append(s));

    String subject = "Open action items – " + fullName + " – " + today;
    return new Draft(email, subject, b.toString(), OwnerSlug.of(fullName), today);
  }

  private static String line(DraftItem i) {
    String due = i.due().map(d -> "due " + d).orElse("no due date");
    return "- " + i.task() + " — " + due + " — " + i.meetingTitle() + ", " + i.meetingDate() + "\n";
  }
}
