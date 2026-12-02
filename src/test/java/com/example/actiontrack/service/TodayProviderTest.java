package com.example.actiontrack.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.config.AppPaths;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TodayProviderTest {

  private final Clock fixed = Clock.fixed(Instant.parse("2026-10-15T09:00:00Z"), ZoneOffset.UTC);

  @Test
  void overrideWins() {
    TodayProvider provider = new TodayProvider(fixed);

    assertThat(provider.today(Optional.of(LocalDate.parse("2026-12-02"))))
        .isEqualTo(LocalDate.parse("2026-12-02"));
  }

  @Test
  void noOverrideUsesTheClock() {
    TodayProvider provider = new TodayProvider(fixed);

    assertThat(provider.today(Optional.empty())).isEqualTo(LocalDate.parse("2026-10-15"));
  }

  @Test
  void workingDirHonoursProperty() {
    AppPaths paths = new AppPaths("some/dir");

    assertThat(paths.workingDir()).isEqualTo(Path.of("some/dir").toAbsolutePath().normalize());
    assertThat(paths.resolve(Path.of("actiontrack.db")))
        .isEqualTo(Path.of("some/dir").toAbsolutePath().normalize().resolve("actiontrack.db"));
  }

  @Test
  void absolutePathsAreNotRebased() {
    AppPaths paths = new AppPaths("some/dir");
    Path absolute = Path.of("x.db").toAbsolutePath();

    assertThat(paths.resolve(absolute)).isEqualTo(absolute);
  }
}
