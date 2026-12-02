package com.example.actiontrack.resolver;

import java.util.List;

/** The four owner states (spec §6.2). Persons are identified by full name. */
public sealed interface OwnerResolution {

  record Resolved(String fullName) implements OwnerResolution {}

  /** Zero candidates means "unknown owner" [D-3]. */
  record Ambiguous(List<String> candidates) implements OwnerResolution {
    public Ambiguous {
      candidates = List.copyOf(candidates);
    }
  }

  record Group() implements OwnerResolution {}

  record None() implements OwnerResolution {}
}
