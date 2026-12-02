package com.example.actiontrack.cli;

import com.example.actiontrack.service.Diagnostics;
import java.io.PrintWriter;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Spec;

/** Shared plumbing for subcommands: merged global options, stdout and stderr writers. */
public abstract class SubcommandBase {

  @Mixin GlobalOptions localOptions = new GlobalOptions();

  @ParentCommand RootCommand root;

  @Spec CommandSpec spec;

  /** The effective global options; also switches on debug logging for {@code --verbose}. */
  protected GlobalOptions.Effective global() {
    GlobalOptions.Effective effective =
        GlobalOptions.merge(localOptions, root == null ? null : root.options());
    if (effective.verbose()) {
      Diagnostics.enableVerbose();
    }
    return effective;
  }

  protected PrintWriter out() {
    return spec.commandLine().getOut();
  }

  protected PrintWriter err() {
    return spec.commandLine().getErr();
  }
}
