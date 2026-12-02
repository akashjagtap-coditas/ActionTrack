package com.example.actiontrack.resolver;

import com.example.actiontrack.parser.OwnerPhrase;
import com.example.actiontrack.parser.OwnerPhrase.PersonName;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Resolves an owner to a person using only the note's attendees, then the people config (EC-4 ..
 * EC-11, spec §6.2, A-12).
 */
public class IdentityResolver {

  /** NONE for a missing owner or Someone/TBD; GROUP for Everyone/Team. */
  public OwnerResolution resolveKeyword(Optional<OwnerPhrase> phrase) {
    if (phrase.isEmpty()) {
      return new OwnerResolution.None();
    }
    return phrase
        .get()
        .keyword()
        .map(k ->
            k.isGroup()
                ? (OwnerResolution) new OwnerResolution.Group()
                : new OwnerResolution.None())
        .orElseThrow();
  }

  public OwnerResolution resolve(
      PersonName name, List<String> attendees, PeopleDirectory directory) {
    List<String> fromAttendees = attendees.stream().filter(a -> matches(name, a)).toList();
    if (fromAttendees.size() == 1) {
      return new OwnerResolution.Resolved(fromAttendees.get(0));
    }
    if (fromAttendees.size() > 1) {
      return new OwnerResolution.Ambiguous(fromAttendees);
    }
    Set<String> fromConfig = new LinkedHashSet<>();
    String rawKey = PeopleDirectory.key(name.raw());
    for (PeopleDirectory.Person p : directory.people()) {
      if (matches(name, p.fullName())
          || p.aliases().stream().anyMatch(a -> PeopleDirectory.key(a).equals(rawKey))) {
        fromConfig.add(p.fullName());
      }
    }
    if (fromConfig.size() == 1) {
      return new OwnerResolution.Resolved(fromConfig.iterator().next());
    }
    return new OwnerResolution.Ambiguous(List.copyOf(fromConfig));
  }

  static boolean matches(PersonName name, String fullName) {
    String[] parts = fullName.strip().split("\\s+");
    String first = PeopleDirectory.key(parts[0]);
    String last = parts.length > 1 ? PeopleDirectory.key(parts[parts.length - 1]) : "";
    if (!first.equals(PeopleDirectory.key(name.first()))) {
      return false;
    }
    if (name.initial().isPresent() && !last.startsWith(PeopleDirectory.key(name.initial().get()))) {
      return false;
    }
    return name.surname().isEmpty() || last.equals(PeopleDirectory.key(name.surname().get()));
  }
}
