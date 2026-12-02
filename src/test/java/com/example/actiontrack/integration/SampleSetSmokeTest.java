package com.example.actiontrack.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine.IFactory;

/** T-30: {@code ingest notes/} with the nine-person config into a temp database. */
@SpringBootTest
@Import(FixedClockConfig.class)
class SampleSetSmokeTest {

  private static final Path NOTES = Path.of("notes").toAbsolutePath();
  private static final Path PEOPLE_NINE =
      Path.of("src", "test", "resources", "people", "people-nine.yaml").toAbsolutePath();

  @Autowired IFactory factory;

  @TempDir Path tmp;

  @Test
  void sampleSetIngestsWithThreeSkipsAndOneIgnoredFile() {
    Path db = tmp.resolve("smoke.db");

    Result r =
        new CliRunner(factory)
            .run(
                "ingest",
                NOTES.toString(),
                "--db",
                db.toString(),
                "--people",
                PEOPLE_NINE.toString());

    assertThat(r.exitCode()).isZero();
    assertThat(r.out())
        .contains("  .md files read: 35 (32 ingested, 3 skipped)\n")
        .contains("\nSkipped (3):\n")
        .contains("\nIgnored (1):\n  2026-09-19-offsite-draft.txt\n");

    try (Database d = DatabaseProvider.open(db)) {
      List<Map<String, Object>> entries =
          d.jdbc()
              .sql(
                  "SELECT kind, code, file_name, message FROM ingest_report_entry"
                      + " WHERE kind IN ('SKIPPED','IGNORED') ORDER BY seq")
              .query()
              .listOfRows();
      assertThat(entries)
          .extracting(e -> e.get("kind"), e -> e.get("code"), e -> e.get("file_name"))
          .containsExactly(
              tuple("SKIPPED", "EMPTY", "2026-09-09-notes-final-v2.md"),
              tuple("SKIPPED", "NOT_TEXT", "scratch.md"),
              tuple("SKIPPED", "NO_DATE", "untitled.md"),
              tuple("IGNORED", "NOT_MARKDOWN", "2026-09-19-offsite-draft.txt"));
      assertThat(r.out())
          .contains("2026-09-09-notes-final-v2.md   empty file")
          .contains("not readable text (binary or non-UTF-8 content)")
          .contains("no usable meeting date (no parsable Date line and no date in the file name)");

      Map<String, Object> report = d.jdbc().sql("SELECT * FROM ingest_report").query().singleRow();
      assertThat(report)
          .containsEntry("md_files_read", 35)
          .containsEntry("notes_ingested", 32)
          .containsEntry("notes_skipped", 3)
          .containsEntry("files_ignored", 1);

      int notes = d.jdbc().sql("SELECT count(*) FROM meeting_note").query(Integer.class).single();
      int items = d.jdbc().sql("SELECT count(*) FROM action_item").query(Integer.class).single();
      int txtMentions =
          d.jdbc()
              .sql(
                  "SELECT count(*) FROM mention m JOIN meeting_note n ON n.id = m.meeting_note_id"
                      + " WHERE lower(n.file_name) NOT LIKE '%.md'")
              .query(Integer.class)
              .single();
      assertThat(notes).isEqualTo(32);
      assertThat(items).isPositive().isEqualTo(report.get("items_created"));
      assertThat(txtMentions).isZero();
    }
  }
}
