package com.example.actiontrack.resolver;

import com.example.actiontrack.resolver.PeopleDirectory.Person;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Loads {@code people.yaml} (spec §10.1, FR-1.16, A-17). */
public class PeopleConfigLoader {

  /** The config exists but is not valid YAML or has the wrong shape. */
  public static class InvalidPeopleConfigException extends RuntimeException {
    public InvalidPeopleConfigException(String message) {
      super(message);
    }
  }

  /** Empty when the file does not exist; throws when it exists but is invalid or unreadable. */
  public Optional<PeopleDirectory> load(Path file) {
    if (!Files.exists(file)) {
      return Optional.empty();
    }
    String yaml;
    try {
      yaml = Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new InvalidPeopleConfigException("people config at " + file + " could not be read.");
    }
    return Optional.of(parse(file, yaml));
  }

  public PeopleDirectory parse(Path source, String yaml) {
    Object loaded;
    try {
      loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
    } catch (RuntimeException e) {
      throw invalid(source, "it is not valid YAML");
    }
    if (loaded == null) {
      return PeopleDirectory.empty(source);
    }
    if (!(loaded instanceof Map<?, ?> root)) {
      throw invalid(source, "expected a mapping with a 'people' list");
    }
    Optional<String> sender =
        Optional.ofNullable(root.get("sender"))
            .map(Object::toString)
            .map(String::strip)
            .filter(s -> !s.isEmpty());
    Object list = root.get("people");
    List<Person> people = new ArrayList<>();
    if (list != null) {
      if (!(list instanceof List<?> entries)) {
        throw invalid(source, "'people' must be a list");
      }
      for (Object entry : entries) {
        if (!(entry instanceof Map<?, ?> p) || p.get("name") == null) {
          throw invalid(source, "every person needs a 'name'");
        }
        String name = p.get("name").toString().strip().replaceAll("\\s+", " ");
        Optional<String> email =
            Optional.ofNullable(p.get("email"))
                .map(Object::toString)
                .map(String::strip)
                .filter(s -> !s.isEmpty());
        List<String> aliases = new ArrayList<>();
        Object a = p.get("aliases");
        if (a instanceof List<?> al) {
          al.forEach(x -> aliases.add(x.toString().strip()));
        } else if (a != null) {
          aliases.add(a.toString().strip());
        }
        people.add(new Person(name, email, aliases));
      }
    }
    return new PeopleDirectory(source, sender, people);
  }

  private static InvalidPeopleConfigException invalid(Path source, String why) {
    return new InvalidPeopleConfigException(
        "people config at " + source + " is invalid: " + why + ".");
  }
}
