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
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import picocli.CommandLine.IFactory;

/** T-45 / AC-NFR-6: no command changes any file in {@code notes/}. */
@SpringBootTest
@Import(FixedClockConfig.class)
class NotesUntouchedTest {

  static final Path WORK;

  static {
    try {
      WORK = Files.createTempDirectory("at-untouched");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @DynamicPropertySource
  static void workingDir(DynamicPropertyRegistry r) {
    r.add("actiontrack.working-dir", WORK::toString);
  }

  @Autowired IFactory factory;

  private static Map<String, String> checksums() throws Exception {
    Map<String, String> sums = new TreeMap<>();
    try (Stream<Path> files = Files.walk(SampleSet.NOTES)) {
      for (Path f : files.filter(Files::isRegularFile).toList()) {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(f));
        sums.put(SampleSet.NOTES.relativize(f).toString(), HexFormat.of().formatHex(hash));
      }
    }
    return sums;
  }

  @Test
  void everyCommandLeavesNotesUnchanged() throws Exception {
    Map<String, String> before = checksums();
    CliRunner cli = new CliRunner(factory);
    String db = WORK.resolve("t.db").toString();
    String people = SampleSet.peopleNine().toString();

    SampleSet.ingest(cli, WORK.resolve("t.db"));
    assertThat(cli.run("list", "--all", "--db", db, "--people", people).exitCode()).isZero();
    assertThat(cli.run("list", "--json", "--db", db, "--people", people).exitCode()).isZero();
    assertThat(cli.run("done", "1", "--db", db).exitCode()).isZero();
    Result f =
        cli.run("followup", "Rahul Verma", "--today", "2026-10-15", "--db", db, "--people", people);
    assertThat(f.exitCode()).as(f.err()).isZero();
    SampleSet.ingest(cli, WORK.resolve("t.db"));

    assertThat(checksums()).isEqualTo(before);
  }
}
