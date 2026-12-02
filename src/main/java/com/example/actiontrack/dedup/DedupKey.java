package com.example.actiontrack.dedup;

import java.util.Collection;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/** Owner keys of spec §7.2; {@code (owner_key, task_key)} is unique per item. */
public final class DedupKey {

  public static final String GROUP = "G";
  public static final String NONE = "N";

  private DedupKey() {}

  public static String resolved(long personId) {
    return "P:" + personId;
  }

  /** {@code A:<first>[.<initial or surname>]:<sorted candidate ids>}. */
  public static String ambiguous(
      String first, Optional<String> initialOrSurname, Collection<Long> candidateIds) {
    String name =
        first.toLowerCase(Locale.ROOT)
            + initialOrSurname.map(s -> "." + s.toLowerCase(Locale.ROOT)).orElse("");
    String ids =
        candidateIds.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
    return "A:" + name + ":" + ids;
  }
}
