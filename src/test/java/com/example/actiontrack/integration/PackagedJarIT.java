package com.example.actiontrack.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * T-46: the packaged jar, run as {@code java -jar} (spec §12.6). NFR-2: {@code ingest notes/} into
 * a new database in under 5 s wall-clock (after one untimed warm-up run, so a cold disk cache is
 * not measured). NFR-1 / AC-FR-4.6: every command works with the network disabled through an
 * unusable SOCKS proxy.
 */
class PackagedJarIT {

  private static final Path NOTES = Path.of("notes").toAbsolutePath();
  private static final Path PEOPLE =
      Path.of("src/test/resources/people/people-nine.yaml").toAbsolutePath();
  private static final List<String> OFFLINE =
      List.of("-DsocksProxyHost=127.0.0.1", "-DsocksProxyPort=9");

  private static Path jar;

  record Run(int exit, String out, String err, Duration took) {}

  @BeforeAll
  static void findJar() throws IOException {
    try (Stream<Path> s = Files.list(Path.of("target"))) {
      jar =
          s.filter(p -> p.getFileName().toString().matches("actiontrack-.*\\.jar"))
              .filter(p -> !p.getFileName().toString().endsWith("-plain.jar"))
              .findFirst()
              .orElseThrow(() -> new IllegalStateException("run mvn package first"))
              .toAbsolutePath();
    }
  }

  private static Run run(Path workDir, List<String> jvm, String... args) throws Exception {
    List<String> cmd = new ArrayList<>();
    cmd.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    cmd.addAll(jvm);
    cmd.addAll(List.of("-jar", jar.toString()));
    cmd.addAll(List.of(args));
    Path out = workDir.resolve("stdout.txt");
    Path err = workDir.resolve("stderr.txt");
    long start = System.nanoTime();
    Process p =
        new ProcessBuilder(cmd)
            .directory(workDir.toFile())
            .redirectOutput(out.toFile())
            .redirectError(err.toFile())
            .start();
    assertThat(p.waitFor(60, TimeUnit.SECONDS)).as("finished within 60 s").isTrue();
    Duration took = Duration.ofNanos(System.nanoTime() - start);
    return new Run(
        p.exitValue(),
        Files.readString(out, StandardCharsets.UTF_8),
        Files.readString(err, StandardCharsets.UTF_8),
        took);
  }

  @Test
  void ingestOfTheSampleSetTakesLessThanFiveSeconds(@TempDir Path dir) throws Exception {
    run(
        dir,
        List.of(),
        "ingest",
        NOTES.toString(),
        "--db",
        "warmup.db",
        "--people",
        PEOPLE.toString());

    Run r =
        run(
            dir,
            List.of(),
            "ingest",
            NOTES.toString(),
            "--db",
            "timed.db",
            "--people",
            PEOPLE.toString());

    assertThat(r.exit()).as(r.err()).isZero();
    assertThat(r.out()).contains(".md files read: 35 (32 ingested, 3 skipped)");
    assertThat(r.took()).as("ingest wall-clock").isLessThan(Duration.ofSeconds(5));
  }

  @Test
  void everyCommandWorksWithTheNetworkDisabled(@TempDir Path dir) throws Exception {
    Files.copy(PEOPLE, dir.resolve("people.yaml"));

    Run ingest = run(dir, OFFLINE, "ingest", NOTES.toString());
    assertThat(ingest.exit()).as(ingest.err()).isZero();
    Run list = run(dir, OFFLINE, "list", "--today", "2026-10-15");
    assertThat(list.exit()).as(list.err()).isZero();
    assertThat(list.out()).startsWith("ID");
    Run done = run(dir, OFFLINE, "done", "1");
    assertThat(done.exit()).as(done.err()).isZero();
    Run followup = run(dir, OFFLINE, "followup", "Rahul Verma", "--today", "2026-10-15");
    assertThat(followup.exit()).as(followup.err()).isZero();
    assertThat(dir.resolve("drafts/rahul-verma-2026-10-15.md")).isRegularFile();
    assertThat(dir.resolve("actiontrack.db")).isRegularFile();
  }
}
