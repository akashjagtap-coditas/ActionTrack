package com.example.actiontrack.service;

/** Bad input from the user: exit code 2 (spec §10.3). */
public class UsageException extends ActionTrackException {

  public static final int EXIT_CODE = 2;

  public UsageException(String message) {
    super(message, EXIT_CODE);
  }
}
