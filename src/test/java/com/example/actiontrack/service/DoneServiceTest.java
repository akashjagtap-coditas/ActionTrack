package com.example.actiontrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.actiontrack.config.AppPaths;
import com.example.actiontrack.repository.ActionItemRepository;
import com.example.actiontrack.repository.ActionItemRepository.ItemRow;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.M6SampleDb;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** T-35: FR-3.1, FR-3.2, EC-30, spec §10.2 ({@code done}). */
class DoneServiceTest {

  @TempDir Path dir;

  Path db;
  DoneService service;

  @BeforeEach
  void setUp() {
    db = M6SampleDb.copyTo(dir);
    service = new DoneService(new Workspace(new AppPaths(dir.toString())), M6SampleDb.CLOCK);
  }

  private ItemRow row(long id) {
    try (Database d = DatabaseProvider.open(db)) {
      return new ActionItemRepository(d.jdbc()).findById(id).orElseThrow();
    }
  }

  private List<ItemRow> allRows() {
    try (Database d = DatabaseProvider.open(db)) {
      return new ActionItemRepository(d.jdbc()).all();
    }
  }

  private long idOf(String task) {
    return allRows().stream().filter(r -> r.taskText().equals(task)).findFirst().orElseThrow().id();
  }

  @Test
  void openItemBecomesManualDoneWithTimestampFromClock() {
    long id = idOf("write the migration runbook");
    assertThat(row(id).status()).isEqualTo("OPEN");

    DoneResult r = service.markDone(id, Optional.of(db));

    assertThat(r).isEqualTo(new DoneResult(id, "write the migration runbook", false));
    ItemRow after = row(id);
    assertThat(after.status()).isEqualTo("DONE");
    assertThat(after.doneSource()).contains("MANUAL");
    assertThat(after.manualDoneAt()).contains(FixedClockConfig.NOW);
  }

  @Test
  void usesTheInjectedClock() {
    Instant later = Instant.parse("2026-11-01T12:30:00Z");
    DoneService other =
        new DoneService(
            new Workspace(new AppPaths(dir.toString())), Clock.fixed(later, ZoneOffset.UTC));
    long id = idOf("share the VPN guide");

    other.markDone(id, Optional.of(db));

    assertThat(row(id).manualDoneAt()).contains(later);
  }

  @Test
  void alreadyDoneItemIsUnchangedAndFlagged() {
    long id = idOf("send the revised quote to Acme");
    ItemRow before = row(id);
    assertThat(before.status()).isEqualTo("DONE");
    assertThat(before.doneSource()).contains("NOTE");

    DoneResult r = service.markDone(id, Optional.of(db));

    assertThat(r.alreadyDone()).isTrue();
    assertThat(r.task()).isEqualTo("send the revised quote to Acme");
    assertThat(row(id)).isEqualTo(before);
  }

  @Test
  void markingTwiceReportsAlreadyDone() {
    long id = idOf("share the VPN guide");
    service.markDone(id, Optional.of(db));
    ItemRow first = row(id);

    DoneResult second = service.markDone(id, Optional.of(db));

    assertThat(second.alreadyDone()).isTrue();
    assertThat(row(id)).isEqualTo(first);
  }

  @Test
  void unknownIdThrowsNotFoundAndChangesNothing() {
    List<ItemRow> before = allRows();

    assertThatThrownBy(() -> service.markDone(9999, Optional.of(db)))
        .isInstanceOf(NotFoundException.class)
        .hasMessageContaining("no item with id 9999");
    assertThat(allRows()).isEqualTo(before);
  }

  @Test
  void parseIdRejectsNonNumericInput() {
    assertThat(DoneService.parseId("12")).isEqualTo(12);
    assertThatThrownBy(() -> DoneService.parseId("abc"))
        .isInstanceOf(UsageException.class)
        .hasMessage("'abc' is not a valid item id; use the number shown in 'actiontrack list'.");
  }
}
