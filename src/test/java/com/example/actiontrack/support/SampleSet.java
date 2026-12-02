package com.example.actiontrack.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner.Result;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Helpers for the M8 integration tests over the real {@code notes/} sample set. */
public final class SampleSet {

  public static final Path NOTES = Path.of("notes").toAbsolutePath();
  private static final ObjectMapper MAPPER = new ObjectMapper();

  private SampleSet() {}

  public static Path people(String file) {
    return Path.of("src/test/resources/people", file).toAbsolutePath();
  }

  public static Path peopleNine() {
    return people("people-nine.yaml");
  }

  /** {@code ingest notes/} into {@code db} with the nine-person config; asserts exit 0. */
  public static Result ingest(CliRunner cli, Path db) {
    Result r =
        cli.run(
            "ingest", NOTES.toString(), "--db", db.toString(), "--people", peopleNine().toString());
    assertThat(r.exitCode()).as(r.err()).isZero();
    return r;
  }

  /** Runs {@code list --json} plus {@code extra} and returns the parsed items. */
  public static List<JsonNode> listJson(CliRunner cli, Path db, Path people, String... extra) {
    List<String> args = new ArrayList<>(List.of("list", "--json", "--db", db.toString()));
    if (people != null) {
      args.addAll(List.of("--people", people.toString()));
    }
    args.addAll(Arrays.asList(extra));
    Result r = cli.run(args.toArray(String[]::new));
    assertThat(r.exitCode()).as(r.err()).isZero();
    try {
      List<JsonNode> items = new ArrayList<>();
      MAPPER.readTree(r.out()).forEach(items::add);
      return items;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** All items (open and done) as JSON, with {@code --today 2026-10-15}. */
  public static List<JsonNode> all(CliRunner cli, Path db) {
    return listJson(cli, db, peopleNine(), "--all", "--today", "2026-10-15");
  }

  public static Predicate<JsonNode> task(String fragment) {
    String f = fragment.toLowerCase(Locale.ROOT);
    return n -> n.get("task").asText().toLowerCase(Locale.ROOT).contains(f);
  }

  public static Predicate<JsonNode> owner(String fullName) {
    return n -> fullName.equals(n.get("owner").get("name").asText(null));
  }

  public static List<JsonNode> matching(List<JsonNode> items, Predicate<JsonNode> p) {
    return items.stream().filter(p).toList();
  }

  /** The single item matching {@code p}; fails if there are zero or several. */
  public static JsonNode one(List<JsonNode> items, Predicate<JsonNode> p) {
    List<JsonNode> m = matching(items, p);
    assertThat(m).as("exactly one matching item").hasSize(1);
    return m.get(0);
  }

  public static String ownerState(JsonNode item) {
    return item.get("owner").get("state").asText();
  }

  public static String due(JsonNode item) {
    return item.get("due").isNull() ? null : item.get("due").asText();
  }

  public static List<String> mentionDates(JsonNode item) {
    List<String> dates = new ArrayList<>();
    item.get("mentions").forEach(m -> dates.add(m.get("meetingDate").asText()));
    return dates;
  }

  public static List<String> mentionFiles(JsonNode item) {
    List<String> files = new ArrayList<>();
    item.get("mentions").forEach(m -> files.add(m.get("file").asText()));
    return files;
  }

  public static List<String> candidates(JsonNode item) {
    List<String> c = new ArrayList<>();
    item.get("owner").get("candidates").forEach(n -> c.add(n.asText()));
    return c;
  }

  public static Stream<JsonNode> stream(List<JsonNode> items) {
    return items.stream();
  }
}
