package com.example.actiontrack.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.IFactory;

@SpringBootTest
class RootCommandTest {

  @Autowired IFactory factory;

  /** A subcommand that prints the merged global options, to test both option positions. */
  @Command(name = "probe")
  static class ProbeCommand extends SubcommandBase implements Callable<Integer> {
    @Override
    public Integer call() {
      GlobalOptions.Effective g = global();
      out()
          .println(
              g.db().map(Path::toString).orElse("-")
                  + "|"
                  + g.people().map(Path::toString).orElse("-")
                  + "|"
                  + g.verbose());
      return 0;
    }
  }

  private Result run(String... args) {
    CommandLine cl = CommandLineBuilder.build(factory);
    cl.addSubcommand("probe", new ProbeCommand());
    return CliRunner.run(cl, args);
  }

  @Test
  void noCommandPrintsUsageOnStderrAndExits2() {
    Result r = run();

    assertThat(r.exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(r.err()).contains("Usage: actiontrack");
    assertThat(r.out()).isEmpty();
  }

  @Test
  void helpAndVersionExit0() {
    assertThat(run("-h").exitCode()).isZero();
    assertThat(run("--help").out()).contains("Usage: actiontrack");
    Result version = run("-V");
    assertThat(version.exitCode()).isZero();
    assertThat(version.out()).contains("actiontrack");
  }

  @Test
  void unknownOptionExits2() {
    Result r = run("--bogus");

    assertThat(r.exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(r.err()).startsWith("actiontrack: ");
  }

  @Test
  void globalOptionsBeforeTheSubcommand() {
    Result r = run("--db", "a.db", "--people", "p.yaml", "--verbose", "probe");

    assertThat(r.exitCode()).isZero();
    assertThat(r.out().strip()).isEqualTo("a.db|p.yaml|true");
  }

  @Test
  void globalOptionsAfterTheSubcommand() {
    Result r = run("probe", "--db", "b.db", "--people", "q.yaml");

    assertThat(r.exitCode()).isZero();
    assertThat(r.out().strip()).isEqualTo("b.db|q.yaml|false");
  }

  @Test
  void noGlobalOptions() {
    assertThat(run("probe").out().strip()).isEqualTo("-|-|false");
  }
}
