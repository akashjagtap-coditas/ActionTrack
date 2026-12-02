package com.example.actiontrack.cli.render;

import com.example.actiontrack.service.IngestReport;
import java.util.List;
import java.util.function.Function;

/** The ingest summary of spec §10.2. */
public final class IngestSummaryRenderer {

  private IngestSummaryRenderer() {}

  public static String render(IngestReport r) {
    StringBuilder b = new StringBuilder();
    b.append("Ingested ").append(r.folder()).append(" into ").append(r.database()).append("\n");
    b.append("  .md files read: ")
        .append(r.mdFilesRead())
        .append(" (")
        .append(r.notesIngested())
        .append(" ingested, ")
        .append(r.notesSkipped())
        .append(" skipped)\n");
    b.append("  Items:          ")
        .append(r.itemsCreated())
        .append(" created, ")
        .append(r.itemsUpdated())
        .append(" updated, ")
        .append(r.itemsMarkedDone())
        .append(" marked done\n");
    section(b, "Skipped", r.skipped(), IngestReport.Entry::fileName, true);
    section(b, "Warnings", r.warnings(), IngestReport.Entry::location, true);
    section(b, "Ignored", r.ignored(), IngestReport.Entry::fileName, false);
    return b.toString();
  }

  private static void section(
      StringBuilder b,
      String title,
      List<IngestReport.Entry> entries,
      Function<IngestReport.Entry, String> left,
      boolean withMessage) {
    b.append("\n");
    if (entries.isEmpty()) {
      b.append(title).append(": none\n");
      return;
    }
    b.append(title).append(" (").append(entries.size()).append("):\n");
    int width = entries.stream().mapToInt(e -> left.apply(e).length()).max().orElse(0);
    for (IngestReport.Entry e : entries) {
      String l = left.apply(e);
      b.append("  ").append(l);
      if (withMessage) {
        b.append(" ".repeat(width - l.length() + 3)).append(e.message());
      }
      b.append("\n");
    }
  }
}
