package com.example.actiontrack.parser;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Parses YAML front matter with SnakeYAML's safe loader (spec §4.3). Keys {@code title}, {@code
 * date} and {@code attendees}, case-insensitive. Invalid YAML gives an empty result, never an
 * exception.
 */
public class FrontMatterParser {

  /** Parsed front matter; {@code attendees} is empty when the key is missing. */
  public record FrontMatter(
      Optional<String> title, Optional<String> date, Optional<List<String>> attendees) {

    public static final FrontMatter EMPTY =
        new FrontMatter(Optional.empty(), Optional.empty(), Optional.empty());
  }

  public FrontMatter parse(String yaml) {
    Object loaded;
    try {
      loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
    } catch (RuntimeException e) {
      return FrontMatter.EMPTY;
    }
    if (!(loaded instanceof Map<?, ?> map)) {
      return FrontMatter.EMPTY;
    }
    Optional<String> title = Optional.empty();
    Optional<String> date = Optional.empty();
    Optional<List<String>> attendees = Optional.empty();
    for (Map.Entry<?, ?> e : map.entrySet()) {
      if (e.getKey() == null || e.getValue() == null) {
        continue;
      }
      String key = e.getKey().toString().strip().toLowerCase(Locale.ROOT);
      Object value = e.getValue();
      switch (key) {
        case "title" -> title = Optional.of(value.toString().strip()).filter(s -> !s.isEmpty());
        case "date" -> date = Optional.of(dateText(value)).filter(s -> !s.isEmpty());
        case "attendees" -> attendees = Optional.of(attendeeList(value));
        default -> {
          // other keys are ignored
        }
      }
    }
    return new FrontMatter(title, date, attendees);
  }

  private static String dateText(Object value) {
    if (value instanceof Date d) {
      return d.toInstant().atZone(ZoneOffset.UTC).toLocalDate().toString();
    }
    if (value instanceof LocalDate d) {
      return d.toString();
    }
    return value.toString().strip();
  }

  private static List<String> attendeeList(Object value) {
    List<String> names = new ArrayList<>();
    if (value instanceof List<?> list) {
      for (Object o : list) {
        if (o != null) {
          names.add(o.toString());
        }
      }
    } else {
      names.addAll(Arrays.asList(value.toString().split("[,;]")));
    }
    return names.stream().map(String::strip).filter(s -> !s.isEmpty()).toList();
  }
}
