package com.example.actiontrack.integration;

import static com.example.actiontrack.support.SampleSet.one;
import static com.example.actiontrack.support.SampleSet.ownerState;
import static com.example.actiontrack.support.SampleSet.task;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.SampleSet;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import picocli.CommandLine.IFactory;

/** T-44: ingest and list without a people config (AC-FR-1.16, AC-EC-11 second part). */
@SpringBootTest
@Import(FixedClockConfig.class)
class SampleSetNoPeopleIntegrationTest {

  /** An empty working dir, so there is no {@code ./people.yaml}. */
  static final Path WORK;

  static {
    try {
      WORK = Files.createTempDirectory("at-nopeople");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @DynamicPropertySource
  static void workingDir(DynamicPropertyRegistry r) {
    r.add("actiontrack.working-dir", WORK::toString);
  }

  @Autowired IFactory factory;

  @Test
  void ingestAndListWorkWithoutPeopleConfig() throws Exception {
    CliRunner cli = new CliRunner(factory);
    Path db = Files.createTempDirectory("at-np").resolve("t.db");

    Result ingest = cli.run("ingest", SampleSet.NOTES.toString(), "--db", db.toString());
    assertThat(ingest.exitCode()).as(ingest.err()).isZero();
    List<JsonNode> items = SampleSet.listJson(cli, db, null, "--all", "--today", "2026-10-15");
    assertThat(items).isNotEmpty();

    JsonNode rotate = one(items, task("rotate the staging credentials"));
    JsonNode rebase = one(items, task("rebase the feature branch"));
    assertThat(ownerState(rotate)).isNotEqualTo("resolved");
    assertThat(ownerState(rebase)).isNotEqualTo("resolved");
    assertThat(ingest.out())
        .containsPattern("2026-09-23-standup\\.md:9\\s+\\S")
        .containsPattern("2026-09-23-standup\\.md:8\\s+\\S");
    // owners elsewhere still resolve from attendee lists
    assertThat(items).anyMatch(n -> "resolved".equals(ownerState(n)));
  }

  @Test
  void peopleOptionIsRead() throws Exception {
    CliRunner cli = new CliRunner(factory);
    Path db = Files.createTempDirectory("at-np2").resolve("t.db");
    Path other = WORK.resolve("other.yaml");
    Files.copy(SampleSet.peopleNine(), other);

    Result ingest =
        cli.run(
            "ingest",
            SampleSet.NOTES.toString(),
            "--db",
            db.toString(),
            "--people",
            other.toString());
    assertThat(ingest.exitCode()).as(ingest.err()).isZero();
    List<JsonNode> items = SampleSet.listJson(cli, db, other, "--all", "--today", "2026-10-15");
    assertThat(one(items, task("rotate the staging credentials")).get("owner").get("name").asText())
        .isEqualTo("Sam Okafor");
  }
}
