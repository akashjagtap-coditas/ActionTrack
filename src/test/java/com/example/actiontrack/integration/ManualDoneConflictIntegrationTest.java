package com.example.actiontrack.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.config.AppPaths;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import com.example.actiontrack.service.DoneService;
import com.example.actiontrack.service.IngestReport;
import com.example.actiontrack.service.Workspace;
import com.example.actiontrack.support.M6SampleDb;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** T-36 / AC-EC-24: a manual {@code done} stays sticky when a later note shows the item open. */
class ManualDoneConflictIntegrationTest {

  private static final Clock DAY_ONE = M6SampleDb.CLOCK;
  private static final Clock LATER =
      Clock.fixed(Instant.parse("2026-10-21T09:00:00Z"), ZoneOffset.UTC);

  @TempDir Path dir;

  private static void copyNotes(Path target) throws IOException {
    Files.createDirectories(target);
    try (Stream<Path> files = Files.list(M6SampleDb.NOTES)) {
      for (Path f : files.toList()) {
        Files.copy(f, target.resolve(f.getFileName()));
      }
    }
  }

  private static long runbookId(Path db) {
    try (Database d = DatabaseProvider.open(db)) {
      return d.jdbc()
          .sql("SELECT id FROM action_item WHERE task_text = 'write the migration runbook'")
          .query(Long.class)
          .single();
    }
  }

  private static String status(Path db, long id) {
    try (Database d = DatabaseProvider.open(db)) {
      return d.jdbc()
          .sql("SELECT status || '/' || done_source FROM action_item WHERE id = ?")
          .param(id)
          .query(String.class)
          .single();
    }
  }

  private static boolean hasConflict(IngestReport r, long id) {
    return r.warnings().stream()
        .anyMatch(e -> e.code().equals("STATUS_CONFLICT") && e.itemId().equals(Optional.of(id)));
  }

  @Test
  void manualDoneIsStickyAndTheConflictIsReportedOnEveryIngest() throws Exception {
    Path notes = dir.resolve("notes");
    copyNotes(notes);
    Path db = dir.resolve("actiontrack.db");
    Path people = M6SampleDb.PEOPLE_NINE;

    IngestReport first = M6SampleDb.ingest(notes, db, people, DAY_ONE);
    long id = runbookId(db);
    assertThat(hasConflict(first, id)).isFalse();

    new DoneService(new Workspace(new AppPaths(dir.toString())), DAY_ONE)
        .markDone(id, Optional.of(db));
    assertThat(status(db, id)).isEqualTo("DONE/MANUAL");

    Files.copy(
        M6SampleDb.FIXTURES.resolve("later-open-mention/2026-10-20-billing-followup.md"),
        notes.resolve("2026-10-20-billing-followup.md"));

    IngestReport second = M6SampleDb.ingest(notes, db, people, LATER);
    assertThat(status(db, id)).isEqualTo("DONE/MANUAL");
    assertThat(hasConflict(second, id)).isTrue();
    assertThat(second.itemsCreated()).isZero();

    IngestReport third = M6SampleDb.ingest(notes, db, people, LATER);
    assertThat(status(db, id)).isEqualTo("DONE/MANUAL");
    assertThat(hasConflict(third, id)).isTrue();
  }
}
