package com.example.actiontrack.cli;

import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/** {@code actiontrack [global options] <command>}. Without a command: usage on stderr, exit 2. */
@Command(
    name = "actiontrack",
    mixinStandardHelpOptions = true,
    version = "actiontrack 0.1.0",
    description = "Tracks action items from markdown meeting notes and drafts follow-up emails.",
    subcommands = {
      IngestCommand.class,
      ListCommand.class,
      DoneCommand.class,
      FollowupCommand.class
    })
public class RootCommand implements Callable<Integer> {

  @Mixin GlobalOptions options = new GlobalOptions();

  @Spec CommandSpec spec;

  public GlobalOptions options() {
    return options;
  }

  @Override
  public Integer call() {
    spec.commandLine().getErr().println("actiontrack: missing command.");
    spec.commandLine().usage(spec.commandLine().getErr());
    return ExitCodes.USAGE;
  }
}
