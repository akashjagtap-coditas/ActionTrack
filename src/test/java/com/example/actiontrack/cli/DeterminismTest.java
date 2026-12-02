package com.example.actiontrack.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.SampleSet;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine.IFactory;

/** T-45 / AC-NFR-7: same inputs and --today give byte-identical {@code list --json}. */
@SpringBootTest
@Import(FixedClockConfig.class)
class DeterminismTest {

  @Autowired IFactory factory;

  private String listJson(CliRunner cli, Path db) {
    Result r =
        cli.run(
            "list",
            "--all",
            "--json",
            "--today",
            "2026-10-15",
            "--db",
            db.toString(),
            "--people",
            SampleSet.peopleNine().toString());
    assertThat(r.exitCode()).as(r.err()).isZero();
    return r.out();
  }

  @Test
  void twoFreshDatabasesGiveIdenticalJson(@TempDir Path dir) {
    CliRunner cli = new CliRunner(factory);
    Path a = dir.resolve("a.db");
    Path b = dir.resolve("b.db");
    SampleSet.ingest(cli, a);
    SampleSet.ingest(cli, b);

    String first = listJson(cli, a);
    assertThat(first).isNotBlank();
    assertThat(listJson(cli, b)).isEqualTo(first);
    assertThat(listJson(cli, a)).isEqualTo(first);
  }
}
