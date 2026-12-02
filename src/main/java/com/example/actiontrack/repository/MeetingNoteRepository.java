package com.example.actiontrack.repository;

import com.example.actiontrack.parser.ParsedNote;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/** {@code meeting_note} and {@code meeting_attendee}; a note's identity is its real path [A-5]. */
public class MeetingNoteRepository {

  private final JdbcClient jdbc;

  public MeetingNoteRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public static String identity(Path path) {
    try {
      return path.toRealPath().toString();
    } catch (IOException e) {
      return path.toAbsolutePath().normalize().toString();
    }
  }

  public long upsert(ParsedNote note, Instant now) {
    String path = identity(note.path());
    Optional<Long> existing =
        jdbc.sql("SELECT id FROM meeting_note WHERE path = ?")
            .param(path)
            .query(Long.class)
            .optional();
    if (existing.isPresent()) {
      jdbc.sql(
              "UPDATE meeting_note SET file_name = ?, title = ?, meeting_date = ?, date_source = ?,"
                  + " has_attendees = ?, content_sha256 = ?, last_ingested_at = ? WHERE id = ?")
          .params(
              note.fileName(),
              note.title(),
              note.meetingDate().toString(),
              note.dateSource().name(),
              note.attendees().isEmpty() ? 0 : 1,
              note.sha256(),
              now.toString(),
              existing.get())
          .update();
      return existing.get();
    }
    jdbc.sql(
            "INSERT INTO meeting_note (path, file_name, title, meeting_date, date_source,"
                + " has_attendees, content_sha256, first_ingested_at, last_ingested_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            path,
            note.fileName(),
            note.title(),
            note.meetingDate().toString(),
            note.dateSource().name(),
            note.attendees().isEmpty() ? 0 : 1,
            note.sha256(),
            now.toString(),
            now.toString())
        .update();
    return jdbc.sql("SELECT id FROM meeting_note WHERE path = ?")
        .param(path)
        .query(Long.class)
        .single();
  }

  /** Replaces the attendee list, keeping the written order. */
  public void replaceAttendees(long noteId, List<Long> personIds) {
    jdbc.sql("DELETE FROM meeting_attendee WHERE meeting_note_id = ?").param(noteId).update();
    int position = 0;
    for (Long personId : personIds.stream().distinct().toList()) {
      jdbc.sql(
              "INSERT INTO meeting_attendee (meeting_note_id, person_id, position) VALUES (?, ?, ?)")
          .params(noteId, personId, position++)
          .update();
    }
  }

  public List<Long> attendees(long noteId) {
    return jdbc.sql(
            "SELECT person_id FROM meeting_attendee WHERE meeting_note_id = ? ORDER BY position")
        .param(noteId)
        .query(Long.class)
        .list();
  }

  public int count() {
    return jdbc.sql("SELECT count(*) FROM meeting_note").query(Integer.class).single();
  }
}
