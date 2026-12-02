package com.example.actiontrack.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** "Today": the {@code --today} override if given, else the injected {@link Clock} (FR-2.10). */
@Component
public class TodayProvider {

  private final Clock clock;

  public TodayProvider(Clock clock) {
    this.clock = clock;
  }

  public LocalDate today(Optional<LocalDate> override) {
    return override.orElseGet(() -> LocalDate.now(clock));
  }

  public Clock clock() {
    return clock;
  }
}
