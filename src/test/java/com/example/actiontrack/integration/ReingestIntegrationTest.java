package com.example.actiontrack.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine.IFactory;

/** T-31: re-ingest is idempotent; an edited note adds an item and keeps the old one (EC-23). */
@SpringBootTest
@Import(FixedClockConfig.class)
class ReingestIntegrationTest {

  private static final Path NOTES = Path.of("notes").toAbsolutePath();
  private static final Path PEOPLE_NINE =
      Path.of("src", "test", "resources", "people", "people-nine.yaml").toAbsolutePath();
  private static final Path EDITED =
      Path.of("src", "test", "resources", "fixtures", "edited", "2026-09-02-standup.md");

  @Autowired IFactory factory;

  @TempDir Path tmp;

  @Test
  void secondIngestOfTheSampleSetChangesNothing() {
    Path db = tmp.resolve("twice.db");

    Result first = ingest(NOTES, db);
    Map<String, Long> idsBefore = ids(db);
    Result second = ingest(NOTES, db);

    assertThat(first.exitCode()).isZero();
    assertThat(second.exitCode()).isZero();
    assertThat(second.out()).contains("  Items:          0 created, 0 updated, 0 marked done\n");
    assertThat(idsBefore).isNotEmpty();
    assertThat(ids(db)).containsExactlyEntriesOf(idsBefore);
  }

  @Test
  void editedNoteAddsOneItemAndKeepsTheOriginalWithItsMention() throws IOException {
    Path copy = Files.createDirectories(tmp.resolve("notes"));
    try (Stream<Path> s = Files.list(NOTES)) {
      for (Path p : s.filter(Files::isRegularFile).toList()) {
        Files.copy(p, copy.resolve(p.getFileName().toString()));
      }
    }
    Path db = tmp.resolve("edited.db");
    assertThat(ingest(copy, db).exitCode()).isZero();
    Map<String, Long> idsBefore = ids(db);
    long original = itemId(db, "share the VPN guide");

    Files.copy(EDITED, copy.resolve("2026-09-02-standup.md"), StandardCopyOption.REPLACE_EXISTING);
    Result r = ingest(copy, db);

    assertThat(r.exitCode()).isZero();
    assertThat(r.out()).contains("  Items:          1 created, 0 updated, 0 marked done\n");
    Map<String, Long> idsAfter = ids(db);
    assertThat(idsAfter).hasSize(idsBefore.size() + 1).containsAllEntriesOf(idsBefore);

    long added = itemId(db, "order new laptops for the interns");
    assertThat(added).isGreaterThan(original);
    assertThat(mentions(db, original))
        .containsExactly(tuple("2026-09-02-standup.md", 10, "- [ ] Sam to share the VPN guide"));
    assertThat(mentions(db, added))
        .containsExactly(
            tuple("2026-09-02-standup.md", 10, "- [ ] Sam to order new laptops for the interns"));
  }

  private Result ingest(Path folder, Path db) {
    return new CliRunner(factory)
        .run(
            "ingest", folder.toString(), "--db", db.toString(), "--people", PEOPLE_NINE.toString());
  }

  /** (owner_key, task_key) → id. */
  private static Map<String, Long> ids(Path db) {
    try (Database d = DatabaseProvider.open(db)) {
      Map<String, Long> result = new LinkedHashMap<>();
      d.jdbc()
          .sql("SELECT owner_key, task_key, id FROM action_item ORDER BY id")
          .query((rs, n) -> Map.entry(rs.getString(1) + "|" + rs.getString(2), rs.getLong(3)))
          .list()
          .forEach(e -> result.put(e.getKey(), e.getValue()));
      return result;
    }
  }

  private static long itemId(Path db, String taskText) {
    try (Database d = DatabaseProvider.open(db)) {
      return d.jdbc()
          .sql("SELECT id FROM action_item WHERE task_text = ?")
          .param(taskText)
          .query(Long.class)
          .single();
    }
  }

  private static List<org.assertj.core.groups.Tuple> mentions(Path db, long itemId) {
    try (Database d = DatabaseProvider.open(db)) {
      return d.jdbc()
          .sql(
              "SELECT n.file_name, m.line_no, m.raw_line FROM mention m"
                  + " JOIN meeting_note n ON n.id = m.meeting_note_id WHERE m.item_id = ?"
                  + " ORDER BY n.meeting_date, n.file_name, m.line_no")
          .param(itemId)
          .query((rs, n) -> tuple(rs.getString(1), rs.getInt(2), rs.getString(3)))
          .list();
    }
  }
}
