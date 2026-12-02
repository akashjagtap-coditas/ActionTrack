package com.example.actiontrack.cli;

import com.example.actiontrack.service.ActionTrackException;
import java.io.PrintWriter;
import java.util.List;
import picocli.CommandLine;
import picocli.CommandLine.IExecutionExceptionHandler;
import picocli.CommandLine.IParameterExceptionHandler;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.ParseResult;

/**
 * Turns exceptions into {@code actiontrack: <message>} on stderr plus an exit code (spec §11.1).
 * Stack traces are printed only with {@code --verbose} (NFR-4).
 */
public class CliExceptionHandler implements IExecutionExceptionHandler, IParameterExceptionHandler {

  @Override
  public int handleExecutionException(
      Exception ex, CommandLine commandLine, ParseResult parseResult) {
    PrintWriter err = commandLine.getErr();
    boolean verbose = isVerbose(parseResult == null ? List.of() : parseResult.originalArgs());
    int code;
    if (ex instanceof ActionTrackException known) {
      err.println("actiontrack: " + known.getMessage());
      code = known.exitCode();
    } else {
      err.println(
          "actiontrack: unexpected error: " + oneLine(ex) + ". Run with --verbose for details.");
      code = ExitCodes.INTERNAL;
    }
    if (verbose) {
      ex.printStackTrace(err);
    }
    err.flush();
    return code;
  }

  @Override
  public int handleParseException(ParameterException ex, String[] args) {
    CommandLine cmd = ex.getCommandLine();
    PrintWriter err = cmd.getErr();
    err.println("actiontrack: " + ex.getMessage());
    err.print(cmd.getHelp().fullSynopsis());
    err.println("Run '" + cmd.getCommandSpec().qualifiedName() + " --help' for more information.");
    if (isVerbose(List.of(args))) {
      ex.printStackTrace(err);
    }
    err.flush();
    return ExitCodes.USAGE;
  }

  static boolean isVerbose(List<String> args) {
    return args.contains("--verbose");
  }

  private static String oneLine(Throwable ex) {
    String message = ex.getMessage();
    if (message == null || message.isBlank()) {
      return ex.getClass().getSimpleName();
    }
    String first = message.strip().lines().findFirst().orElse("");
    return first.endsWith(".") ? first.substring(0, first.length() - 1) : first;
  }
}
