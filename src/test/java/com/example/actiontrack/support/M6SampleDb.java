package com.example.actiontrack.support;

import com.example.actiontrack.config.AppPaths;
import com.example.actiontrack.service.IngestReport;
import com.example.actiontrack.service.IngestService;
import com.example.actiontrack.service.Workspace;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.Optional;

/**
 * Test helper for the M6/M7 tests: ingests {@code notes/} (read in place, never written) with
 * {@code people-nine.yaml} once per JVM into a template database, and hands out copies so every
 * test starts from the same state.
 */
public final class M6SampleDb {

  public static final Path NOTES = Path.of("notes").toAbsolutePath().normalize();
  public static final Path PEOPLE_DIR =
      Path.of("src", "test", "resources", "people").toAbsolutePath().normalize();
  public static final Path PEOPLE_NINE = PEOPLE_DIR.resolve("people-nine.yaml");
  public static final Path FIXTURES =
      Path.of("src", "test", "resources", "fixtures").toAbsolutePath().normalize();
  public static final Clock CLOCK = Clock.fixed(FixedClockConfig.NOW, ZoneOffset.UTC);

  private static Path template;

  private M6SampleDb() {}

  /** Copies the ingested sample-set database to {@code dir/actiontrack.db} and returns it. */
  public static Path copyTo(Path dir) {
    try {
      Path target = dir.resolve(AppPaths.DEFAULT_DB);
      Files.createDirectories(dir);
      Files.copy(template(), target, StandardCopyOption.REPLACE_EXISTING);
      return target;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Ingests {@code folder} into {@code db} with the given people config and clock. */
  public static IngestReport ingest(Path folder, Path db, Path people, Clock clock) {
    Workspace workspace = new Workspace(new AppPaths(db.getParent().toString()));
    return new IngestService(workspace, clock)
        .ingest(new IngestService.Request(folder, Optional.of(db), Optional.ofNullable(people)));
  }

  private static synchronized Path template() throws IOException {
    if (template == null) {
      Path dir = Files.createTempDirectory("m6-sample-db");
      Path db = dir.resolve("sample.db");
      ingest(NOTES, db, PEOPLE_NINE, CLOCK);
      dir.toFile().deleteOnExit();
      db.toFile().deleteOnExit();
      template = db;
    }
    return template;
  }
}
