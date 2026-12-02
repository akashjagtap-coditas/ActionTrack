package com.example.actiontrack.resolver;

import java.time.LocalDate;

/** A resolved due date, or the raw text of one that could not be resolved (spec §5.3). */
public sealed interface DueResolution {

  record Resolved(LocalDate date) implements DueResolution {}

  record Unresolvable(String raw) implements DueResolution {}
}
