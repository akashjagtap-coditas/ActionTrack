package com.example.actiontrack.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.FileSystemUtils;
import picocli.CommandLine.IFactory;

/** T-29: {@code ingest} through the real command line, working dir in a temp folder. */
@SpringBootTest
@Import(FixedClockConfig.class)
class IngestCommandTest {

  private static final Path WORKING_DIR;

  static {
    try {
      WORKING_DIR = Files.createTempDirectory("m5-ingest-cmd").toRealPath();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static final Path FIXTURES = Path.of("src", "test", "resources", "fixtures");
  private static final Path PEOPLE_NINE =
      Path.of("src", "test", "resources", "people", "people-nine.yaml");
  private static final Path NOTES = Path.of("notes");

  @DynamicPropertySource
  static void workingDir(DynamicPropertyRegistry registry) {
    registry.add("actiontrack.working-dir", WORKING_DIR::toString);
  }

  @AfterAll
  static void cleanUp() {
    FileSystemUtils.deleteRecursively(WORKING_DIR.toFile());
  }

  @Autowired IFactory factory;

  private Result run(String... args) {
    return new CliRunner(factory).run(args);
  }

  @Test
  void summaryLayoutAsInSpec() throws IOException {
    Path in = Files.createDirectories(WORKING_DIR.resolve("layout"));
    Files.copy(
        FIXTURES.resolve("four-items/2026-10-01-planning.md"),
        in.resolve("2026-10-01-planning.md"));
    Files.write(in.resolve("empty.md"), new byte[0]);
    Files.writeString(in.resolve("notes.txt"), "not a note");
    Files.writeString(
        in.resolve("2026-10-02-misc.md"),
        "# Meeting: Misc\nDate: 2026-10-02\n\n- [ ] Zed to file the expense report\n");

    Result r = run("ingest", in.toString(), "--db", WORKING_DIR.resolve("layout.db").toString());

    assertThat(r.exitCode()).isZero();
    assertThat(r.err()).isEmpty();
    String[] lines = r.out().split("\n", 2);
    assertThat(lines[0]).startsWith("Ingested ").contains(" into ").endsWith("layout.db");
    assertThat(lines[1])
        .isEqualTo(
            """
              .md files read: 3 (2 ingested, 1 skipped)
              Items:          5 created, 0 updated, 0 marked done

            Skipped (1):
              empty.md   empty file

            Warnings (2):
              2026-10-02-misc.md     missing attendees
              2026-10-02-misc.md:4   unknown owner "Zed": not an attendee and not in the people config (item #5)

            Ignored (1):
              notes.txt
            """);
  }

  @Test
  void emptySectionsPrintNone() throws IOException {
    Path in = Files.createDirectories(WORKING_DIR.resolve("clean"));
    Files.copy(
        FIXTURES.resolve("four-items/2026-10-01-planning.md"),
        in.resolve("2026-10-01-planning.md"));

    Result r = run("ingest", in.toString(), "--db", WORKING_DIR.resolve("clean.db").toString());

    assertThat(r.exitCode()).isZero();
    assertThat(r.out())
        .contains("  .md files read: 1 (1 ingested, 0 skipped)\n")
        .contains("  Items:          4 created, 0 updated, 0 marked done\n")
        .endsWith("\nSkipped: none\n\nWarnings: none\n\nIgnored: none\n");
  }

  @Test
  void withoutDbTheDefaultFileIsCreatedInTheWorkingDir() throws IOException {
    Path in = Files.createDirectories(WORKING_DIR.resolve("default-db"));
    Files.copy(
        FIXTURES.resolve("four-items/2026-10-01-planning.md"),
        in.resolve("2026-10-01-planning.md"));

    Result r = run("ingest", in.toString());

    assertThat(r.exitCode()).isZero();
    assertThat(WORKING_DIR.resolve("actiontrack.db")).exists();
    assertThat(r.out().lines().findFirst().orElseThrow()).endsWith(" into ./actiontrack.db");
  }

  @Test
  void dbOptionIsUsedInstead() throws IOException {
    Path in = Files.createDirectories(WORKING_DIR.resolve("db-option"));
    Files.copy(
        FIXTURES.resolve("four-items/2026-10-01-planning.md"),
        in.resolve("2026-10-01-planning.md"));
    Path other = WORKING_DIR.resolve("sub/x.db");

    Result r = run("ingest", in.toString(), "--db", other.toString());

    assertThat(r.exitCode()).isZero();
    assertThat(other).exists();
    assertThat(r.out().lines().findFirst().orElseThrow()).endsWith(" into ./sub/x.db");
  }

  @Test
  void peopleOptionIsRead() throws IOException {
    Path in = Files.createDirectories(WORKING_DIR.resolve("people-option"));
    Files.copy(NOTES.resolve("2026-09-23-standup.md"), in.resolve("2026-09-23-standup.md"));
    Files.copy(PEOPLE_NINE, WORKING_DIR.resolve("other.yaml"));

    Result r =
        run(
            "ingest",
            in.toString(),
            "--db",
            WORKING_DIR.resolve("people-option.db").toString(),
            "--people",
            "other.yaml");

    assertThat(r.exitCode()).isZero();
    assertThat(r.out())
        .contains("ambiguous owner \"Rahul\": Rahul Mehta, Rahul Verma")
        .doesNotContain("unknown owner");
  }

  @Test
  void noPeopleFileStillExits0() throws IOException {
    Path in = Files.createDirectories(WORKING_DIR.resolve("no-people"));
    Files.copy(NOTES.resolve("2026-09-23-standup.md"), in.resolve("2026-09-23-standup.md"));
    assertThat(WORKING_DIR.resolve("people.yaml")).doesNotExist();

    Result r = run("ingest", in.toString(), "--db", WORKING_DIR.resolve("no-people.db").toString());

    assertThat(r.exitCode()).isZero();
    assertThat(r.out())
        .contains("unknown owner \"Rahul\"")
        .contains("unknown owner \"Sam\"")
        .contains("missing attendees");
  }

  @Test
  void missingFolderExits2WithAOneLineMessage() {
    Result r =
        run(
            "ingest",
            WORKING_DIR.resolve("does-not-exist").toString(),
            "--db",
            WORKING_DIR.resolve("missing.db").toString());

    assertThat(r.exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(r.out()).isEmpty();
    assertThat(r.err().lines().toList())
        .singleElement()
        .satisfies(line -> assertThat(line).startsWith("actiontrack: ").contains("does-not-exist"));
  }

  /** Decided with the user: the folder is echoed as typed. */
  @Test
  void headerEchoesTheFolderAsInSpecExample() throws IOException {
    Path in = Files.createDirectories(WORKING_DIR.resolve("notes"));
    Files.copy(
        FIXTURES.resolve("four-items/2026-10-01-planning.md"),
        in.resolve("2026-10-01-planning.md"));

    Result r = run("ingest", "notes/", "--db", "echo.db");

    assertThat(r.out().lines().findFirst().orElseThrow())
        .isEqualTo("Ingested notes/ into ./echo.db");
  }
}
