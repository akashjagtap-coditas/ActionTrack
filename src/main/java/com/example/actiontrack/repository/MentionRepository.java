package com.example.actiontrack.repository;

import com.example.actiontrack.dedup.MentionView;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/** {@code mention}: upserted on (note, line, item), never deleted (spec §7.5, D-7). */
public class MentionRepository {

  /** What an upsert did. */
  public enum Change {
    INSERTED,
    CHANGED,
    UNCHANGED
  }

  /** Values of one mention. */
  public record MentionData(
      long itemId,
      long noteId,
      int lineNo,
      String kind,
      String rawLine,
      String taskText,
      boolean checked,
      Optional<LocalDate> dueDate,
      Optional<String> dueRaw) {}

  private final JdbcClient jdbc;

  public MentionRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Change upsert(MentionData m, Instant now) {
    String due = m.dueDate().map(LocalDate::toString).orElse(null);
    String raw = m.dueRaw().orElse(null);
    Optional<Long> id =
        jdbc.sql("SELECT id FROM mention WHERE meeting_note_id = ? AND line_no = ? AND item_id = ?")
            .params(m.noteId(), m.lineNo(), m.itemId())
            .query(Long.class)
            .optional();
    if (id.isEmpty()) {
      jdbc.sql(
              "INSERT INTO mention (item_id, meeting_note_id, line_no, kind, raw_line, task_text,"
                  + " checked, due_date, due_raw, first_seen_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              m.itemId(),
              m.noteId(),
              m.lineNo(),
              m.kind(),
              m.rawLine(),
              m.taskText(),
              m.checked() ? 1 : 0,
              due,
              raw,
              now.toString())
          .update();
      return Change.INSERTED;
    }
    int updated =
        jdbc.sql(
                "UPDATE mention SET kind = ?, raw_line = ?, task_text = ?, checked = ?, due_date = ?,"
                    + " due_raw = ? WHERE id = ? AND NOT (raw_line IS ? AND task_text IS ? AND"
                    + " checked IS ? AND due_date IS ? AND due_raw IS ?)")
            .params(
                m.kind(),
                m.rawLine(),
                m.taskText(),
                m.checked() ? 1 : 0,
                due,
                raw,
                id.get(),
                m.rawLine(),
                m.taskText(),
                m.checked() ? 1 : 0,
                due,
                raw)
            .update();
    return updated > 0 ? Change.CHANGED : Change.UNCHANGED;
  }

  /** All mentions of an item with their note's date and file name. */
  public List<MentionView> forItem(long itemId) {
    return jdbc
        .sql(
            "SELECT n.meeting_date, n.file_name, m.line_no, m.checked, m.task_text, i.owner_raw,"
                + " m.due_date, m.due_raw, m.first_seen_at FROM mention m"
                + " JOIN meeting_note n ON n.id = m.meeting_note_id"
                + " JOIN action_item i ON i.id = m.item_id WHERE m.item_id = ?")
        .param(itemId)
        .query((rs, n) ->
            new MentionView(
                LocalDate.parse(rs.getString(1)),
                rs.getString(2),
                rs.getInt(3),
                rs.getInt(4) == 1,
                rs.getString(5),
                Optional.ofNullable(rs.getString(6)),
                Optional.ofNullable(rs.getString(7)).map(LocalDate::parse),
                Optional.ofNullable(rs.getString(8)),
                Instant.parse(rs.getString(9))))
        .list()
        .stream()
        .sorted(MentionView.ORDER)
        .toList();
  }

  public int count() {
    return jdbc.sql("SELECT count(*) FROM mention").query(Integer.class).single();
  }
}
