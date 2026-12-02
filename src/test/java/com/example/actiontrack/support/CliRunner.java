package com.example.actiontrack.support;

import com.example.actiontrack.cli.CommandLineBuilder;
import java.io.PrintWriter;
import java.io.StringWriter;
import picocli.CommandLine;
import picocli.CommandLine.IFactory;

/** Runs the real command line in-process and captures exit code, stdout and stderr. */
public final class CliRunner {

  private final IFactory factory;

  public CliRunner(IFactory factory) {
    this.factory = factory;
  }

  public Result run(String... args) {
    return run(CommandLineBuilder.build(factory), args);
  }

  public static Result run(CommandLine commandLine, String... args) {
    StringWriter out = new StringWriter();
    StringWriter err = new StringWriter();
    commandLine.setOut(new PrintWriter(out, true));
    commandLine.setErr(new PrintWriter(err, true));
    int code = commandLine.execute(args);
    return new Result(
        code, out.toString().replace("\r\n", "\n"), err.toString().replace("\r\n", "\n"));
  }

  public record Result(int exitCode, String out, String err) {}
}
