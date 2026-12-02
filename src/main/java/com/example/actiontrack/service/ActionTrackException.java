package com.example.actiontrack.service;

/** An expected, user-facing failure with its exit code (spec §11.1). */
public abstract class ActionTrackException extends RuntimeException {

  private final int exitCode;

  protected ActionTrackException(String message, int exitCode) {
    super(message);
    this.exitCode = exitCode;
  }

  public int exitCode() {
    return exitCode;
  }
}
