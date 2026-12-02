package com.example.actiontrack.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.service.NotFoundException;
import com.example.actiontrack.service.UsageException;
import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

class CliExceptionHandlerTest {

  @Command(name = "thrower")
  static class Thrower implements Callable<Integer> {
    @Option(names = "--kind")
    String kind;

    @Option(names = "--verbose")
    boolean verbose;

    @Override
    public Integer call() {
      switch (kind) {
        case "usage" -> throw new UsageException("'15-10-2026' is not a date; use YYYY-MM-DD.");
        case "notfound" -> throw new NotFoundException("no item with id 9999.");
        default -> throw new IllegalStateException("database is locked");
      }
    }
  }

  private static Result run(String... args) {
    CommandLine cl = new CommandLine(new Thrower());
    CliExceptionHandler handler = new CliExceptionHandler();
    cl.setExecutionExceptionHandler(handler);
    cl.setParameterExceptionHandler(handler);
    return CliRunner.run(cl, args);
  }

  @Test
  void usageExceptionExits2() {
    Result r = run("--kind", "usage");

    assertThat(r.exitCode()).isEqualTo(2);
    assertThat(r.err()).isEqualTo("actiontrack: '15-10-2026' is not a date; use YYYY-MM-DD.\n");
    assertThat(r.out()).isEmpty();
  }

  @Test
  void notFoundExceptionExits3() {
    Result r = run("--kind", "notfound");

    assertThat(r.exitCode()).isEqualTo(3);
    assertThat(r.err()).isEqualTo("actiontrack: no item with id 9999.\n");
  }

  @Test
  void otherExceptionExits1WithoutStackTrace() {
    Result r = run("--kind", "boom");

    assertThat(r.exitCode()).isEqualTo(1);
    assertThat(r.err())
        .isEqualTo(
            "actiontrack: unexpected error: database is locked. Run with --verbose for details.\n");
    assertThat(r.err()).doesNotContain("\tat ");
  }

  @Test
  void verbosePrintsTheStackTrace() {
    Result r = run("--kind", "boom", "--verbose");

    assertThat(r.exitCode()).isEqualTo(1);
    assertThat(r.err()).contains("java.lang.IllegalStateException: database is locked");
    assertThat(r.err()).contains("\tat ");
  }

  @Test
  void parameterErrorExits2WithUsage() {
    Result r = run("--nope");

    assertThat(r.exitCode()).isEqualTo(2);
    assertThat(r.err()).startsWith("actiontrack: Unknown option: '--nope'");
    assertThat(r.err()).contains("Usage: thrower");
    assertThat(r.err()).doesNotContain("\tat ");
  }
}
