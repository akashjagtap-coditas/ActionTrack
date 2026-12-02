package com.example.actiontrack.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.slf4j.LoggerFactory;

/** Turns on DEBUG logging for {@code com.example.actiontrack} when {@code --verbose} is given. */
public final class Diagnostics {

  private Diagnostics() {}

  public static void enableVerbose() {
    if (LoggerFactory.getLogger("com.example.actiontrack") instanceof Logger logger) {
      logger.setLevel(Level.DEBUG);
    }
  }
}
