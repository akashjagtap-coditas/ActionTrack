package com.example.actiontrack.service;

/** Unknown item id, or an unknown/ambiguous/email-less owner: exit code 3 (spec §10.3). */
public class NotFoundException extends ActionTrackException {

  public static final int EXIT_CODE = 3;

  public NotFoundException(String message) {
    super(message, EXIT_CODE);
  }
}
