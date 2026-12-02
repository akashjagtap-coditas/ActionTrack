package com.example.actiontrack.cli;

import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import picocli.CommandLine;
import picocli.CommandLine.IFactory;

/** Builds the configured picocli {@link CommandLine} for the application and for tests. */
public final class CommandLineBuilder {

  private CommandLineBuilder() {}

  public static CommandLine build(IFactory factory) {
    CommandLine commandLine = new CommandLine(RootCommand.class, factory);
    CliExceptionHandler handler = new CliExceptionHandler();
    commandLine.setExecutionExceptionHandler(handler);
    commandLine.setParameterExceptionHandler(handler);
    commandLine.setCaseInsensitiveEnumValuesAllowed(true);
    return commandLine;
  }

  /** stdout/stderr as UTF-8 writers, so the subject's en dash survives a Windows console. */
  public static CommandLine withConsole(CommandLine commandLine, PrintStream out, PrintStream err) {
    commandLine.setOut(new PrintWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8), true));
    commandLine.setErr(new PrintWriter(new OutputStreamWriter(err, StandardCharsets.UTF_8), true));
    return commandLine;
  }
}
