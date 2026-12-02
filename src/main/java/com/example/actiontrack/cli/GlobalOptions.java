package com.example.actiontrack.cli;

import java.nio.file.Path;
import java.util.Optional;
import picocli.CommandLine.Option;

/**
 * Global options, mixed into the root command and into every subcommand so they may appear before
 * or after the subcommand name (spec §10.1). A value given after the subcommand wins.
 */
public class GlobalOptions {

  @Option(
      names = "--db",
      paramLabel = "<path>",
      description = "SQLite database file (default: ./actiontrack.db).")
  Path db;

  @Option(
      names = "--people",
      paramLabel = "<path>",
      description = "People config (default: ./people.yaml).")
  Path people;

  @Option(names = "--verbose", description = "Debug logging and stack traces on stderr.")
  boolean verbose;

  /** Effective values: this command's own options first, then the root command's. */
  public static Effective merge(GlobalOptions local, GlobalOptions root) {
    GlobalOptions r = root == null ? new GlobalOptions() : root;
    GlobalOptions l = local == null ? new GlobalOptions() : local;
    return new Effective(
        Optional.ofNullable(l.db != null ? l.db : r.db),
        Optional.ofNullable(l.people != null ? l.people : r.people),
        l.verbose || r.verbose);
  }

  /** The merged global options of one invocation. */
  public record Effective(Optional<Path> db, Optional<Path> people, boolean verbose) {}
}
