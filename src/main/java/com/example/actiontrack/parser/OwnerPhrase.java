package com.example.actiontrack.parser;

import java.util.List;
import java.util.Optional;

/**
 * The owner part of an item (spec §4.5). A keyword ({@code Someone}, {@code TBD}, {@code Everyone},
 * {@code Team}), one or more persons ({@code A & B}), or an {@code @handle}.
 *
 * @param raw the phrase as written, e.g. {@code Priya N.}, {@code @anita}, {@code Everyone}
 * @param keyword the keyword, if the phrase is one
 * @param persons the named persons, in written order (one for a handle)
 * @param helper the {@code (with X)} helper text, if any
 */
public record OwnerPhrase(
    String raw, Optional<Keyword> keyword, List<PersonName> persons, Optional<String> helper) {

  public OwnerPhrase {
    persons = List.copyOf(persons);
  }

  /** Owner keywords: NONE for Someone/TBD, GROUP for Everyone/Team (EC-4, EC-5). */
  public enum Keyword {
    SOMEONE(false),
    TBD(false),
    EVERYONE(true),
    TEAM(true);

    private final boolean group;

    Keyword(boolean group) {
      this.group = group;
    }

    public boolean isGroup() {
      return group;
    }
  }

  /**
   * One named owner.
   *
   * @param raw as written, e.g. {@code Priya N.} or {@code @anita}
   * @param first first name (the handle for {@code @handle})
   * @param initial surname initial without the dot, if given
   * @param surname full surname, if given
   */
  public record PersonName(
      String raw, String first, Optional<String> initial, Optional<String> surname) {

    public static PersonName ofFirst(String raw, String first) {
      return new PersonName(raw, first, Optional.empty(), Optional.empty());
    }
  }

  public static OwnerPhrase ofKeyword(String raw, Keyword keyword) {
    return new OwnerPhrase(raw, Optional.of(keyword), List.of(), Optional.empty());
  }
}
