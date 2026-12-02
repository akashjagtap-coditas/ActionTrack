package com.example.actiontrack.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.SampleSet;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import picocli.CommandLine.IFactory;

/**
 * T-45: every §10.2 error prints a short message on stderr only; stack trace only with --verbose.
 */
@SpringBootTest
@Import(FixedClockConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ErrorOutputTest {

  static final Path WORK;

  static {
    try {
      WORK = Files.createTempDirectory("at-errors");
      Files.copy(SampleSet.peopleNine(), WORK.resolve("people.yaml"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @DynamicPropertySource
  static void workingDir(DynamicPropertyRegistry r) {
    r.add("actiontrack.working-dir", WORK::toString);
  }

  @Autowired IFactory factory;

  private Path db;

  @BeforeAll
  void ingest() {
    db = WORK.resolve("t.db");
    SampleSet.ingest(new CliRunner(factory), db);
  }

  static Stream<Arguments> errorCases() {
    String lena = SampleSet.people("people-lena-no-email.yaml").toString();
    String missing = WORK.resolve("nope.yaml").toString();
    String noFolder = WORK.resolve("no-such-folder").toString();
    return Stream.of(
        Arguments.of(2, "folder", new String[] {"ingest", noFolder}),
        Arguments.of(2, "is not a date", new String[] {"list", "--today", "15-10-2026"}),
        Arguments.of(2, "", new String[] {"list", "--status", "bogus"}),
        Arguments.of(2, "", new String[] {"list", "--status", "open", "--all"}),
        Arguments.of(3, "no item with id 9999", new String[] {"done", "9999"}),
        Arguments.of(2, "'abc' is not a valid item id", new String[] {"done", "abc"}),
        Arguments.of(3, "no person named 'Zed'", new String[] {"followup", "Zed"}),
        Arguments.of(
            3,
            "'Priya' matches more than one person: Priya Nair, Priya Shah",
            new String[] {"followup", "Priya"}),
        Arguments.of(
            3,
            "Lena Fischer has open items but no email",
            new String[] {"followup", "Lena Fischer", "--people", lena}),
        Arguments.of(
            2,
            "people config not found at",
            new String[] {"followup", "Sam Okafor", "--people", missing}),
        Arguments.of(
            2,
            "'15-10-2026' is not a date; use YYYY-MM-DD.",
            new String[] {"followup", "Rahul Verma", "--today", "15-10-2026"}));
  }

  private Result run(boolean verbose, String[] args) {
    List<String> all = new ArrayList<>(Arrays.asList(args));
    all.addAll(List.of("--db", db.toString()));
    if (verbose) {
      all.add("--verbose");
    }
    return new CliRunner(factory).run(all.toArray(String[]::new));
  }

  @ParameterizedTest(name = "{2}")
  @MethodSource("errorCases")
  void shortMessageOnStderrNoStackTrace(int exit, String message, String[] args) {
    Result r = run(false, args);

    assertThat(r.exitCode()).isEqualTo(exit);
    assertThat(r.out()).isEmpty();
    assertThat(r.err()).startsWith("actiontrack: ").contains(message);
    assertThat(r.err()).doesNotContain("\tat ").doesNotContain("Exception");
    String firstBlock = r.err().split("\n\n")[0];
    assertThat(firstBlock.lines().filter(l -> l.startsWith("actiontrack: ")).count()).isEqualTo(1);
  }

  @ParameterizedTest(name = "--verbose {2}")
  @MethodSource("errorCases")
  void verboseAddsAStackTrace(int exit, String message, String[] args) {
    Result r = run(true, args);

    assertThat(r.exitCode()).isEqualTo(exit);
    assertThat(r.out()).isEmpty();
    assertThat(r.err()).contains(message);
    if (!message.isEmpty()) {
      assertThat(r.err()).contains("\tat ");
    }
  }
}
