package com.example.actiontrack.resolver;

import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The people config (spec §10.1): persons with optional email and aliases, plus the sender. */
public final class PeopleDirectory {

  /** One configured person. */
  public record Person(String fullName, Optional<String> email, List<String> aliases) {
    public Person {
      aliases = List.copyOf(aliases);
    }

    public String first() {
      return fullName.split("\\s+")[0];
    }

    public Optional<String> last() {
      String[] parts = fullName.split("\\s+");
      return parts.length > 1 ? Optional.of(parts[parts.length - 1]) : Optional.empty();
    }
  }

  /** Result of {@link #lookup}. */
  public sealed interface Lookup {
    record Found(Person person) implements Lookup {}

    record Ambiguous(List<Person> candidates) implements Lookup {}

    /** Nothing selected; {@code candidates} are people with that first name (followup hint). */
    record NotFound(List<Person> candidates) implements Lookup {}
  }

  private final Path source;
  private final Optional<String> sender;
  private final List<Person> people;

  public PeopleDirectory(Path source, Optional<String> sender, List<Person> people) {
    this.source = source;
    this.sender = sender;
    this.people = List.copyOf(people);
  }

  public static PeopleDirectory empty(Path source) {
    return new PeopleDirectory(source, Optional.empty(), List.of());
  }

  public Path source() {
    return source;
  }

  public Optional<String> sender() {
    return sender;
  }

  public List<Person> people() {
    return people;
  }

  public boolean isEmpty() {
    return people.isEmpty();
  }

  /** Full name, then a unique alias; a first name alone never selects (spec §6.3, D-8). */
  public Lookup lookup(String text) {
    String key = key(text);
    List<Person> byName = people.stream().filter(p -> key(p.fullName()).equals(key)).toList();
    if (byName.size() == 1) {
      return new Lookup.Found(byName.get(0));
    }
    List<Person> byAlias =
        people.stream()
            .filter(p -> p.aliases().stream().anyMatch(a -> key(a).equals(key)))
            .toList();
    if (byAlias.size() == 1) {
      return new Lookup.Found(byAlias.get(0));
    }
    if (byAlias.size() > 1) {
      return new Lookup.Ambiguous(byAlias);
    }
    List<Person> byFirst = people.stream().filter(p -> key(p.first()).equals(key)).toList();
    return new Lookup.NotFound(byFirst);
  }

  /** NFC, lower-case ({@code Locale.ROOT}), single-spaced. */
  public static String key(String text) {
    return Normalizer.normalize(text.strip(), Normalizer.Form.NFC)
        .toLowerCase(Locale.ROOT)
        .replaceAll("\\s+", " ");
  }
}
