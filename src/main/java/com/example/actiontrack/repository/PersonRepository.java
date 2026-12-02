package com.example.actiontrack.repository;

import com.example.actiontrack.resolver.PeopleDirectory;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/** {@code person} rows, keyed by the lower-case single-spaced full name. */
public class PersonRepository {

  private final JdbcClient jdbc;

  public PersonRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long upsert(String fullName, Instant now) {
    String name = fullName.strip().replaceAll("\\s+", " ");
    String key = PeopleDirectory.key(name);
    Optional<Long> existing = findId(name);
    if (existing.isPresent()) {
      return existing.get();
    }
    String[] parts = name.split(" ");
    jdbc.sql(
            "INSERT INTO person (full_name, name_key, first_name, last_name, created_at)"
                + " VALUES (?, ?, ?, ?, ?)")
        .params(
            name, key, parts[0], parts.length > 1 ? parts[parts.length - 1] : null, now.toString())
        .update();
    return findId(name).orElseThrow();
  }

  public Optional<Long> findId(String fullName) {
    return jdbc.sql("SELECT id FROM person WHERE name_key = ?")
        .param(PeopleDirectory.key(fullName))
        .query(Long.class)
        .optional();
  }

  public Optional<String> fullName(long id) {
    return jdbc.sql("SELECT full_name FROM person WHERE id = ?")
        .param(id)
        .query(String.class)
        .optional();
  }

  /** All persons, id → full name. */
  public Map<Long, String> all() {
    Map<Long, String> result = new LinkedHashMap<>();
    jdbc.sql("SELECT id, full_name FROM person ORDER BY id")
        .query((rs, n) -> Map.entry(rs.getLong(1), rs.getString(2)))
        .list()
        .forEach(e -> result.put(e.getKey(), e.getValue()));
    return result;
  }

  public List<Long> idsByNames(List<String> fullNames) {
    return fullNames.stream().map(n -> findId(n).orElseThrow()).toList();
  }
}
