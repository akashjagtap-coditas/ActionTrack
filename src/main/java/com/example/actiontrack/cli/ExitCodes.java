package com.example.actiontrack.cli;

/** Process exit codes (NFR-3, spec §10.3). */
public final class ExitCodes {

  public static final int OK = 0;
  public static final int INTERNAL = 1;
  public static final int USAGE = 2;
  public static final int NOT_FOUND = 3;

  private ExitCodes() {}
}
