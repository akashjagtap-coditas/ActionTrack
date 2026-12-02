package com.example.actiontrack.repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;

/** {@code ingest_report} and its entries (FR-1.14, spec §11.3). */
public class IngestReportRepository {

  public static final Map<String, Set<String>> CODES =
      Map.of(
          "SKIPPED", Set.of("UNREADABLE", "EMPTY", "NOT_TEXT", "NO_DATE", "PARSE_ERROR"),
          "WARNING",
              Set.of(
                  "AMBIGUOUS_OWNER",
                  "UNKNOWN_OWNER",
                  "MISSING_ATTENDEES",
                  "DATE_FALLBACK",
                  "STATUS_CONFLICT",
                  "UNRESOLVED_DUE"),
          "IGNORED", Set.of("NOT_MARKDOWN", "DIRECTORY"));

  /** Counts of one run. */
  public record Counts(
      int mdFilesRead,
      int notesIngested,
      int notesSkipped,
      int filesIgnored,
      int itemsCreated,
      int itemsUpdated,
      int itemsMarkedDone) {}

  /** One printed line of the summary. */
  public record Entry(
      String kind,
      String code,
      String fileName,
      Optional<Integer> lineNo,
      Optional<Long> itemId,
      String message) {}

  private final JdbcClient jdbc;

  public IngestReportRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public long save(
      Instant started, Instant finished, String folder, Counts c, List<Entry> entries) {
    for (Entry e : entries) {
      Set<String> allowed = CODES.get(e.kind());
      if (allowed == null || !allowed.contains(e.code())) {
        throw new IllegalArgumentException("unknown report entry " + e.kind() + "/" + e.code());
      }
    }
    jdbc.sql(
            "INSERT INTO ingest_report (started_at, finished_at, folder, md_files_read,"
                + " notes_ingested, notes_skipped, files_ignored, items_created, items_updated,"
                + " items_marked_done) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")
        .params(
            started.toString(),
            finished.toString(),
            folder,
            c.mdFilesRead(),
            c.notesIngested(),
            c.notesSkipped(),
            c.filesIgnored(),
            c.itemsCreated(),
            c.itemsUpdated(),
            c.itemsMarkedDone())
        .update();
    long id = jdbc.sql("SELECT max(id) FROM ingest_report").query(Long.class).single();
    int seq = 0;
    for (Entry e : entries) {
      jdbc.sql(
              "INSERT INTO ingest_report_entry (report_id, seq, kind, code, file_name, line_no,"
                  + " item_id, message) VALUES (?, ?, ?, ?, ?, ?, ?, ?)")
          .params(
              id,
              seq++,
              e.kind(),
              e.code(),
              e.fileName(),
              e.lineNo().orElse(null),
              e.itemId().orElse(null),
              e.message())
          .update();
    }
    return id;
  }

  public List<Entry> entries(long reportId) {
    return jdbc.sql(
            "SELECT kind, code, file_name, line_no, item_id, message FROM ingest_report_entry"
                + " WHERE report_id = ? ORDER BY seq")
        .param(reportId)
        .query((rs, n) -> {
          int line = rs.getInt(4);
          Optional<Integer> lineNo = rs.wasNull() ? Optional.empty() : Optional.of(line);
          long item = rs.getLong(5);
          Optional<Long> itemId = rs.wasNull() ? Optional.empty() : Optional.of(item);
          return new Entry(
              rs.getString(1), rs.getString(2), rs.getString(3), lineNo, itemId, rs.getString(6));
        })
        .list();
  }
}
