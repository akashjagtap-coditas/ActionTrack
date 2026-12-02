package com.example.actiontrack.cli;

import static com.example.actiontrack.support.SampleSet.one;
import static com.example.actiontrack.support.SampleSet.task;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.M6SampleDb;
import com.example.actiontrack.support.SampleSet;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine.IFactory;

/** T-35: {@code done <id>} (AC-FR-3.1, AC-FR-3.2, AC-EC-30). */
@SpringBootTest
@Import(FixedClockConfig.class)
class DoneCommandTest {

  @Autowired IFactory factory;

  @TempDir Path dir;

  private CliRunner cli;
  private Path db;

  @BeforeEach
  void setUp() {
    cli = new CliRunner(factory);
    db = M6SampleDb.copyTo(dir);
  }

  private List<JsonNode> list(String... extra) {
    return SampleSet.listJson(cli, db, SampleSet.peopleNine(), extra);
  }

  private long runbookId() {
    return one(list("--all"), task("write the migration runbook")).get("id").asLong();
  }

  @Test
  void openItemIsMarkedDone_acFr31() {
    long id = runbookId();

    Result r = cli.run("done", String.valueOf(id), "--db", db.toString());

    assertThat(r.exitCode()).isZero();
    assertThat(r.out().strip()).isEqualTo("Marked #" + id + " done: write the migration runbook");
    assertThat(list("--status", "done")).anyMatch(n -> n.get("id").asLong() == id);
    assertThat(list()).noneMatch(n -> n.get("id").asLong() == id);
    JsonNode item = one(list("--all"), n -> n.get("id").asLong() == id);
    assertThat(item.get("closedManually").asBoolean()).isTrue();
  }

  @Test
  void alreadyDoneItemIsReportedAndUnchanged_acFr32() throws Exception {
    long id = runbookId();
    cli.run("done", String.valueOf(id), "--db", db.toString());
    byte[] before = Files.readAllBytes(db);

    Result r = cli.run("done", String.valueOf(id), "--db", db.toString());

    assertThat(r.exitCode()).isZero();
    assertThat(r.out().strip())
        .isEqualTo("#" + id + " is already done: write the migration runbook");
    assertThat(Files.readAllBytes(db)).isEqualTo(before);
  }

  @Test
  void unknownIdExits3AndChangesNothing_acEc30() throws Exception {
    byte[] before = Files.readAllBytes(db);

    Result r = cli.run("done", "9999", "--db", db.toString());

    assertThat(r.exitCode()).isEqualTo(ExitCodes.NOT_FOUND);
    assertThat(r.out()).isEmpty();
    assertThat(r.err().strip())
        .isEqualTo(
            "actiontrack: no item with id 9999. Run 'actiontrack list --all' to see item ids.");
    assertThat(Files.readAllBytes(db)).isEqualTo(before);
  }

  @Test
  void nonNumericIdExits2_acEc30() {
    Result r = cli.run("done", "abc", "--db", db.toString());

    assertThat(r.exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(r.err().strip())
        .isEqualTo(
            "actiontrack: 'abc' is not a valid item id; use the number shown in 'actiontrack"
                + " list'.");
  }
}
