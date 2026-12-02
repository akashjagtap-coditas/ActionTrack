package com.example.actiontrack.parser;

import com.example.actiontrack.parser.OwnerPhrase.Keyword;
import com.example.actiontrack.parser.OwnerPhrase.PersonName;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits an item body into owner phrase and rest (FR-1.9, EC-4..EC-7, EC-9, spec §4.5 steps 1-3).
 * Only {@code &} splits owners [A-10].
 */
public class OwnerPhraseParser {

  private static final String NAME = "[A-Z][\\p{L}'’-]*";
  private static final String INITIAL = "[A-Z]\\.?";
  private static final String SURNAME = "[A-Z][\\p{L}'’-]+";
  private static final String PERSON = NAME + "(?:\\s+(?:" + SURNAME + "|" + INITIAL + "))?";
  private static final String KEYWORD = "(?i:Someone|TBD|Everyone|Team)";
  private static final String OWNERS =
      "(?:" + KEYWORD + "|" + PERSON + "(?:\\s*&\\s*" + PERSON + ")*)";
  private static final String HELPER = "\\s*\\(\\s*with\\s+(?<helper>[^)]+?)\\s*\\)";

  private static final Pattern TO_FORM =
      Pattern.compile("^(?<owners>" + OWNERS + ")(?:" + HELPER + ")?\\s+to\\s+(?<rest>.+)$");
  private static final Pattern CELL_FORM =
      Pattern.compile("^(?<owners>" + OWNERS + ")(?:" + HELPER + ")?$");
  private static final Pattern HANDLE =
      Pattern.compile("^@(?<handle>[A-Za-z][\\w.-]*)\\s*:\\s*(?<rest>.+)$");
  private static final Pattern ONE_PERSON =
      Pattern.compile(
          "^(?<first>" + NAME + ")(?:\\s+(?:(?<surname>" + SURNAME + ")|(?<initial>[A-Z])\\.?))?$");

  /** Result of splitting an item body. */
  public record Split(Optional<OwnerPhrase> owner, String rest) {}

  public Split parse(String body) {
    String text = body.strip();
    Matcher h = HANDLE.matcher(text);
    if (h.matches()) {
      String handle = h.group("handle");
      PersonName person = PersonName.ofFirst("@" + handle, handle.toLowerCase(Locale.ROOT));
      return new Split(
          Optional.of(
              new OwnerPhrase("@" + handle, Optional.empty(), List.of(person), Optional.empty())),
          h.group("rest"));
    }
    Matcher m = TO_FORM.matcher(text);
    if (m.matches()) {
      return new Split(
          Optional.of(owners(m.group("owners"), Optional.ofNullable(m.group("helper")))),
          m.group("rest"));
    }
    return new Split(Optional.empty(), text);
  }

  /** A table Owner cell: an owner phrase on its own, without {@code to}. */
  public Optional<OwnerPhrase> parseCell(String cell) {
    String text = cell == null ? "" : cell.strip();
    if (text.isEmpty() || text.equals("-") || text.equals("—")) {
      return Optional.empty();
    }
    Matcher h = Pattern.compile("^@(?<handle>[A-Za-z][\\w.-]*)$").matcher(text);
    if (h.matches()) {
      String handle = h.group("handle");
      return Optional.of(
          new OwnerPhrase(
              text,
              Optional.empty(),
              List.of(PersonName.ofFirst(text, handle.toLowerCase(Locale.ROOT))),
              Optional.empty()));
    }
    Matcher m = CELL_FORM.matcher(text);
    if (m.matches()) {
      return Optional.of(owners(m.group("owners"), Optional.ofNullable(m.group("helper"))));
    }
    // Not a recognisable name: keep it as a single unresolvable owner.
    return Optional.of(
        new OwnerPhrase(
            text, Optional.empty(), List.of(PersonName.ofFirst(text, text)), Optional.empty()));
  }

  private static OwnerPhrase owners(String ownersText, Optional<String> helper) {
    String raw = ownersText.strip();
    Optional<Keyword> keyword = keyword(raw);
    if (keyword.isPresent()) {
      return new OwnerPhrase(raw, keyword, List.of(), helper);
    }
    List<PersonName> persons = new ArrayList<>();
    for (String part : raw.split("\\s*&\\s*")) {
      persons.add(person(part.strip()));
    }
    return new OwnerPhrase(raw, Optional.empty(), persons, helper);
  }

  static PersonName person(String text) {
    Matcher m = ONE_PERSON.matcher(text);
    if (!m.matches()) {
      return PersonName.ofFirst(text, text);
    }
    return new PersonName(
        text,
        m.group("first"),
        Optional.ofNullable(m.group("initial")),
        Optional.ofNullable(m.group("surname")));
  }

  private static Optional<Keyword> keyword(String raw) {
    return switch (raw.toLowerCase(Locale.ROOT)) {
      case "someone" -> Optional.of(Keyword.SOMEONE);
      case "tbd" -> Optional.of(Keyword.TBD);
      case "everyone" -> Optional.of(Keyword.EVERYONE);
      case "team" -> Optional.of(Keyword.TEAM);
      default -> Optional.empty();
    };
  }
}
