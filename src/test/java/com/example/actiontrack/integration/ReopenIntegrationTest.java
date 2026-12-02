package com.example.actiontrack.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.M6SampleDb;
import com.example.actiontrack.support.SampleSet;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine.IFactory;

/** T-36 / D-2: {@code [x]} in one note, then {@code [ ]} in a later one, reopens the item. */
@SpringBootTest
@Import(FixedClockConfig.class)
class ReopenIntegrationTest {

  @Autowired IFactory factory;

  @Test
  void tickedThenUncheckedIsOpenWithAReopenWarning(@TempDir Path dir) {
    CliRunner cli = new CliRunner(factory);
    Path db = dir.resolve("t.db");

    Result ingest =
        cli.run(
            "ingest",
            M6SampleDb.FIXTURES.resolve("reopen").toString(),
            "--db",
            db.toString(),
            "--people",
            SampleSet.peopleNine().toString());

    assertThat(ingest.exitCode()).as(ingest.err()).isZero();
    assertThat(ingest.out())
        .contains("Items:          1 created")
        .contains("was done and is reopened by 2026-09-17-sync.md:");
    List<JsonNode> open =
        SampleSet.listJson(cli, db, SampleSet.peopleNine(), "--today", "2026-10-15");
    assertThat(open).hasSize(1);
    JsonNode item = open.get(0);
    assertThat(item.get("task").asText()).isEqualTo("archive the old dashboards");
    assertThat(item.get("status").asText()).isEqualTo("open");
    assertThat(item.get("source").asText()).isEqualTo("2026-09-17-sync.md");
    assertThat(item.get("mentions")).hasSize(2);
  }
}
