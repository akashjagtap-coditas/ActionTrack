package com.example.actiontrack.dedup;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * An item's fields derived from its mentions (spec §7.4).
 *
 * @param doneSource {@code NOTE} or {@code MANUAL} when done
 * @param manualConflicts unchecked mentions seen after a manual done (EC-24)
 * @param reopenedBy the latest mention that reopened a ticked item (D-2)
 */
public record Projection(
    String taskText,
    Optional<String> ownerRaw,
    Optional<LocalDate> dueDate,
    Optional<String> dueRaw,
    boolean done,
    Optional<String> doneSource,
    String sourceFile,
    List<MentionView> manualConflicts,
    Optional<MentionView> reopenedBy) {}
