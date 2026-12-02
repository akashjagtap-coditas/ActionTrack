package com.example.actiontrack.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/** {@code action_item} and {@code action_item_candidate}. Ids are never reused (FR-1.12). */
public class ActionItemRepository {

  /** One stored item. */
  public record ItemRow(
      long id,
      String ownerState,
      Optional<Long> ownerPersonId,
      Optional<String> ownerRaw,
      String ownerKey,
      String taskText,
      String taskKey,
      Optional<LocalDate> dueDate,
      Optional<String> dueRaw,
      String status,
      Optional<String> doneSource,
      Optional<Instant> manualDoneAt,
      Optional<LocalDate> lastFollowupOn) {

    public boolean isDone() {
      return "DONE".equals(status);
    }
  }

  /** Fields written on insert and by re-projection. */
  public record Fields(
      String taskText,
      Optional<String> ownerRaw,
      Optional<LocalDate> dueDate,
      Optional<String> dueRaw,
      String status,
      Optional<String> doneSource) {}

  private final JdbcClient jdbc;

  public ActionItemRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  private static final String COLUMNS =
      "id, owner_state, owner_person_id, owner_raw, owner_key, task_text, task_key, due_date,"
          + " due_raw, status, done_source, manual_done_at, last_followup_on";

  public Optional<ItemRow> find(String ownerKey, String taskKey) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM action_item WHERE owner_key = ? AND task_key = ?")
        .params(ownerKey, taskKey)
        .query(ActionItemRepository::map)
        .optional();
  }

  public Optional<ItemRow> findById(long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM action_item WHERE id = ?")
        .param(id)
        .query(ActionItemRepository::map)
        .optional();
  }

  public List<ItemRow> all() {
    return jdbc.sql("SELECT " + COLUMNS + " FROM action_item ORDER BY id")
        .query(ActionItemRepository::map)
        .list();
  }

  public long insert(
      String ownerState,
      Optional<Long> ownerPersonId,
      String ownerKey,
      String taskKey,
      Fields f,
      Instant now) {
    jdbc.sql(
            "INSERT INTO action_item (owner_state, owner_person_id, owner_raw, owner_key,"
                + " task_text, task_key, due_date, due_raw, status, done_source, created_at,"
                + " updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            ownerState,
            ownerPersonId.orElse(null),
            f.ownerRaw().orElse(null),
            ownerKey,
            f.taskText(),
            taskKey,
            f.dueDate().map(LocalDate::toString).orElse(null),
            f.dueRaw().orElse(null),
            f.status(),
            f.doneSource().orElse(null),
            now.toString(),
            now.toString())
        .update();
    return jdbc.sql("SELECT id FROM action_item WHERE owner_key = ? AND task_key = ?")
        .params(ownerKey, taskKey)
        .query(Long.class)
        .single();
  }

  /** Writes projected fields; returns true when something changed. */
  public boolean updateFields(long id, Fields f, Instant now) {
    return jdbc.sql(
                "UPDATE action_item SET task_text = ?, owner_raw = ?, due_date = ?, due_raw = ?,"
                    + " status = ?, done_source = ?, updated_at = ? WHERE id = ? AND NOT ("
                    + " task_text IS ? AND owner_raw IS ? AND due_date IS ? AND due_raw IS ?"
                    + " AND status IS ? AND done_source IS ?)")
            .params(
                f.taskText(),
                f.ownerRaw().orElse(null),
                f.dueDate().map(LocalDate::toString).orElse(null),
                f.dueRaw().orElse(null),
                f.status(),
                f.doneSource().orElse(null),
                now.toString(),
                id,
                f.taskText(),
                f.ownerRaw().orElse(null),
                f.dueDate().map(LocalDate::toString).orElse(null),
                f.dueRaw().orElse(null),
                f.status(),
                f.doneSource().orElse(null))
            .update()
        > 0;
  }

  public void replaceCandidates(long itemId, List<Long> personIds) {
    jdbc.sql("DELETE FROM action_item_candidate WHERE item_id = ?").param(itemId).update();
    for (Long p : personIds.stream().distinct().toList()) {
      jdbc.sql("INSERT INTO action_item_candidate (item_id, person_id) VALUES (?, ?)")
          .params(itemId, p)
          .update();
    }
  }

  public List<Long> candidates(long itemId) {
    return jdbc.sql(
            "SELECT person_id FROM action_item_candidate WHERE item_id = ? ORDER BY person_id")
        .param(itemId)
        .query(Long.class)
        .list();
  }

  public void markManualDone(long id, Instant now) {
    jdbc.sql(
            "UPDATE action_item SET status = 'DONE', done_source = 'MANUAL', manual_done_at = ?,"
                + " updated_at = ? WHERE id = ?")
        .params(now.toString(), now.toString(), id)
        .update();
  }

  public void setLastFollowup(List<Long> ids, LocalDate day) {
    for (Long id : ids) {
      jdbc.sql("UPDATE action_item SET last_followup_on = ? WHERE id = ?")
          .params(day.toString(), id)
          .update();
    }
  }

  public int count() {
    return jdbc.sql("SELECT count(*) FROM action_item").query(Integer.class).single();
  }

  private static ItemRow map(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
    long person = rs.getLong("owner_person_id");
    boolean hasPerson = !rs.wasNull();
    return new ItemRow(
        rs.getLong("id"),
        rs.getString("owner_state"),
        hasPerson ? Optional.of(person) : Optional.empty(),
        Optional.ofNullable(rs.getString("owner_raw")),
        rs.getString("owner_key"),
        rs.getString("task_text"),
        rs.getString("task_key"),
        Optional.ofNullable(rs.getString("due_date")).map(LocalDate::parse),
        Optional.ofNullable(rs.getString("due_raw")),
        rs.getString("status"),
        Optional.ofNullable(rs.getString("done_source")),
        Optional.ofNullable(rs.getString("manual_done_at")).map(Instant::parse),
        Optional.ofNullable(rs.getString("last_followup_on")).map(LocalDate::parse));
  }
}
