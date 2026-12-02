package com.example.actiontrack.service;

import com.example.actiontrack.repository.ActionItemRepository;
import com.example.actiontrack.repository.ActionItemRepository.ItemRow;
import com.example.actiontrack.repository.Database;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** {@code done <id>}: marks an item done manually; a manual done is sticky (FR-3, EC-24). */
@Service
public class DoneService {

  private final Workspace workspace;
  private final Clock clock;

  public DoneService(Workspace workspace, Clock clock) {
    this.workspace = workspace;
    this.clock = clock;
  }

  public DoneResult markDone(long id, Optional<Path> dbPath) {
    try (Database db = workspace.openDatabase(dbPath)) {
      ActionItemRepository items = new ActionItemRepository(db.jdbc());
      ItemRow row =
          items
              .findById(id)
              .orElseThrow(() ->
                  new NotFoundException(
                      "no item with id " + id + ". Run 'actiontrack list --all' to see item ids."));
      if (row.isDone()) {
        return new DoneResult(id, row.taskText(), true);
      }
      items.markManualDone(id, clock.instant());
      return new DoneResult(id, row.taskText(), false);
    }
  }

  /** Parses a user-typed id; non-numeric → usage error (EC-30). */
  public static long parseId(String text) {
    if (text != null && text.strip().matches("\\d{1,18}")) {
      return Long.parseLong(text.strip());
    }
    throw new UsageException(
        "'" + text + "' is not a valid item id; use the number shown in 'actiontrack list'.");
  }
}
