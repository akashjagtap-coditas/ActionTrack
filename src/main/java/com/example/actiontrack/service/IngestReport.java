package com.example.actiontrack.service;

import java.util.List;
import java.util.Optional;

/** The result of one {@code ingest} run (FR-1.14), already sorted for printing. */
public record IngestReport(
    String folder,
    String database,
    int mdFilesRead,
    int notesIngested,
    int notesSkipped,
    int itemsCreated,
    int itemsUpdated,
    int itemsMarkedDone,
    List<Entry> skipped,
    List<Entry> warnings,
    List<Entry> ignored) {

  public IngestReport {
    skipped = List.copyOf(skipped);
    warnings = List.copyOf(warnings);
    ignored = List.copyOf(ignored);
  }

  /** One summary line: a skipped note, a warning or an ignored file. */
  public record Entry(
      String code,
      String fileName,
      Optional<Integer> lineNo,
      Optional<Long> itemId,
      String message) {

    public String location() {
      return lineNo.map(n -> fileName + ":" + n).orElse(fileName);
    }
  }
}
