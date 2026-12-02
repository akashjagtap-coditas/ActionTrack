package com.example.actiontrack.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

class SchemaMigrationTest {

  @TempDir Path tmp;

  private static final String NOW = "2026-10-15T09:00:00Z";

  @Test
  void v1AppliesToANewFileAndCreatesAllTables() {
    Path file = tmp.resolve("sub/actiontrack.db");

    try (Database db = DatabaseProvider.open(file)) {
      List<String> tables =
          db.jdbc()
              .sql(
                  "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'"
                      + " AND name NOT LIKE 'flyway_%' ORDER BY name")
              .query(String.class)
              .list();

      assertThat(tables)
          .containsExactly(
              "action_item",
              "action_item_candidate",
              "ingest_report",
              "ingest_report_entry",
              "meeting_attendee",
              "meeting_note",
              "mention",
              "person");
    }
    assertThat(file).exists();
  }

  @Test
  void secondOpenIsANoOp() {
    Path file = tmp.resolve("a.db");
    try (Database db = DatabaseProvider.open(file)) {
      insertPerson(db.jdbc(), "priya nair");
    }
    try (Database db = DatabaseProvider.open(file)) {
      assertThat(db.jdbc().sql("SELECT count(*) FROM person").query(Integer.class).single())
          .isEqualTo(1);
      assertThat(
              db.jdbc()
                  .sql("SELECT count(*) FROM flyway_schema_history WHERE success = 1")
                  .query(Integer.class)
                  .single())
          .isEqualTo(1);
    }
  }

  @Test
  void foreignKeysAreEnforced() {
    try (Database db = DatabaseProvider.open(tmp.resolve("fk.db"))) {
      assertThatThrownBy(() ->
              db.jdbc()
                  .sql(
                      "INSERT INTO mention (item_id, meeting_note_id, line_no, kind, raw_line,"
                          + " task_text, checked, first_seen_at) VALUES (999, 999, 1,"
                          + " 'CHECKBOX', 'x', 'x', 0, ?)")
                  .param(NOW)
                  .update())
          .isInstanceOf(DataAccessException.class);
    }
  }

  @Test
  void constraintsRejectInvalidItems() {
    try (Database db = DatabaseProvider.open(tmp.resolve("c.db"))) {
      JdbcClient jdbc = db.jdbc();
      long person = insertPerson(jdbc, "sam okafor");

      // status OVERDUE is never stored
      assertThatThrownBy(() -> insertItem(jdbc, "RESOLVED", person, "P:1", "t1", "OVERDUE", null))
          .isInstanceOf(DataAccessException.class);
      // RESOLVED needs a person
      assertThatThrownBy(() -> insertItem(jdbc, "RESOLVED", null, "P:1", "t2", "OPEN", null))
          .isInstanceOf(DataAccessException.class);
      // duplicate (owner_key, task_key)
      insertItem(jdbc, "RESOLVED", person, "P:1", "t3", "OPEN", null);
      assertThatThrownBy(() -> insertItem(jdbc, "RESOLVED", person, "P:1", "t3", "OPEN", null))
          .isInstanceOf(DataAccessException.class);
      // DONE needs a done_source
      assertThatThrownBy(() -> insertItem(jdbc, "NONE", null, "N", "t4", "DONE", null))
          .isInstanceOf(DataAccessException.class);
      insertItem(jdbc, "NONE", null, "N", "t5", "DONE", "NOTE");
    }
  }

  private static long insertPerson(JdbcClient jdbc, String key) {
    jdbc.sql(
            "INSERT INTO person (full_name, name_key, first_name, last_name, created_at)"
                + " VALUES (?, ?, ?, ?, ?)")
        .params(key, key, key.split(" ")[0], key.split(" ")[1], NOW)
        .update();
    return jdbc.sql("SELECT id FROM person WHERE name_key = ?")
        .param(key)
        .query(Long.class)
        .single();
  }

  private static void insertItem(
      JdbcClient jdbc,
      String state,
      Long person,
      String ownerKey,
      String taskKey,
      String status,
      String doneSource) {
    jdbc.sql(
            "INSERT INTO action_item (owner_state, owner_person_id, owner_raw, owner_key,"
                + " task_text, task_key, status, done_source, created_at, updated_at)"
                + " VALUES (?, ?, 'x', ?, 'task', ?, ?, ?, ?, ?)")
        .params(state, person, ownerKey, taskKey, status, doneSource, NOW, NOW)
        .update();
  }
}
