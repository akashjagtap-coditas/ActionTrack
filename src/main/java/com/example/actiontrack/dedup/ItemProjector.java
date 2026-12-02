package com.example.actiontrack.dedup;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Derives an item's fields from all its mentions; independent of input order (spec §7.4, EC-20,
 * EC-21, EC-22, EC-24, EC-35, D-2).
 */
public class ItemProjector {

  public Projection project(List<MentionView> mentions, Optional<Instant> manualDoneAt) {
    if (mentions.isEmpty()) {
      throw new IllegalArgumentException("an item has at least one mention");
    }
    List<MentionView> ordered = new ArrayList<>(mentions);
    ordered.sort(MentionView.ORDER);
    MentionView earliest = ordered.get(0);
    MentionView latest = ordered.get(ordered.size() - 1);

    Optional<MentionView> latestWithDue =
        ordered.reversed().stream().filter(MentionView::hasDue).findFirst();

    boolean done;
    Optional<String> doneSource;
    List<MentionView> conflicts = new ArrayList<>();
    Optional<MentionView> reopenedBy = Optional.empty();
    if (manualDoneAt.isPresent()) {
      done = true;
      doneSource = Optional.of("MANUAL");
      for (MentionView m : ordered) {
        if (!m.checked() && m.firstSeenAt().isAfter(manualDoneAt.get())) {
          conflicts.add(m);
        }
      }
    } else if (latest.checked()) {
      done = true;
      doneSource = Optional.of("NOTE");
    } else {
      done = false;
      doneSource = Optional.empty();
      if (ordered.stream().anyMatch(MentionView::checked)) {
        reopenedBy = Optional.of(latest);
      }
    }

    return new Projection(
        earliest.taskText(),
        earliest.ownerRaw(),
        latestWithDue.flatMap(MentionView::dueDate),
        latestWithDue.flatMap(m -> m.dueDate().isPresent() ? Optional.empty() : m.dueRaw()),
        done,
        doneSource,
        latest.fileName(),
        conflicts,
        reopenedBy);
  }
}
