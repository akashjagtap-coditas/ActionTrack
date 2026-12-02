package com.example.actiontrack.cli.render;

import com.example.actiontrack.service.ItemView;
import java.util.ArrayList;
import java.util.List;

/** The {@code list} table: two-space columns fitted to content, no truncation (spec §10.2). */
public final class ItemTableRenderer {

  private static final String[] HEADER = {"ID", "STATUS", "OWNER", "DUE", "TASK", "SOURCE"};

  private ItemTableRenderer() {}

  public static String render(List<ItemView> items) {
    List<String[]> rows = new ArrayList<>();
    rows.add(HEADER);
    for (ItemView v : items) {
      rows.add(
          new String[] {
            String.valueOf(v.id()), v.status(), owner(v), due(v), v.task(), v.source()
          });
    }
    int[] width = new int[HEADER.length];
    for (String[] r : rows) {
      for (int i = 0; i < r.length; i++) {
        width[i] = Math.max(width[i], r[i].length());
      }
    }
    StringBuilder b = new StringBuilder();
    for (String[] r : rows) {
      StringBuilder line = new StringBuilder();
      for (int i = 0; i < r.length; i++) {
        if (i > 0) {
          line.append("  ");
        }
        if (i == 0) {
          line.append(" ".repeat(width[0] - r[0].length())).append(r[0]);
        } else if (i == r.length - 1) {
          line.append(r[i]);
        } else {
          line.append(r[i]).append(" ".repeat(width[i] - r[i].length()));
        }
      }
      b.append(line.toString().stripTrailing()).append("\n");
    }
    return b.toString();
  }

  static String owner(ItemView v) {
    String raw = v.ownerRaw().orElse("-");
    return switch (v.ownerState()) {
      case "RESOLVED" -> v.ownerName().orElse(raw);
      case "AMBIGUOUS" ->
          raw
              + "? ("
              + (v.candidates().isEmpty() ? "unknown" : String.join(" | ", v.candidates()))
              + ")";
      case "GROUP" -> raw + " (group)";
      default -> raw + " (none)";
    };
  }

  static String due(ItemView v) {
    if (v.due().isPresent()) {
      return v.due().get().toString();
    }
    return v.dueRaw().map(r -> "? (" + r + ")").orElse("-");
  }
}
