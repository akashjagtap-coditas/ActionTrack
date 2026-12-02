package com.example.actiontrack.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces the system clock with 2026-10-15T09:00:00Z (spec §8). */
@TestConfiguration
public class FixedClockConfig {

  public static final Instant NOW = Instant.parse("2026-10-15T09:00:00Z");

  @Bean
  @Primary
  public Clock fixedClock() {
    return Clock.fixed(NOW, ZoneOffset.UTC);
  }
}
