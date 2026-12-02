package com.example.actiontrack.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Action-item tables: a header row whose cells include {@code owner}, {@code action} and {@code
 * due} (any order and case), a delimiter row, then data rows until the first line without {@code |}
 * (FR-1.6, spec §4.4). Each data row is one open item.
 */
public class TableParser {

  private static final Pattern DELIMITER =
      Pattern.compile("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$");

  public List<RawActionItem> parse(MaskedNote note) {
    List<RawActionItem> items = new ArrayList<>();
    int n = 1;
    while (n <= note.size()) {
      String live = note.live(n);
      if (live.contains("|") && n + 1 <= note.size()) {
        List<String> header = splitCells(live);
        int owner = indexOf(header, "owner");
        int action = indexOf(header, "action");
        int due = indexOf(header, "due");
        if (owner >= 0
            && action >= 0
            && due >= 0
            && DELIMITER.matcher(note.live(n + 1)).matches()) {
          int row = n + 2;
          while (row <= note.size() && note.live(row).contains("|")) {
            List<String> cells = splitCells(note.live(row));
            if (cells.stream().anyMatch(c -> !c.isEmpty())) {
              items.add(
                  RawActionItem.tableRow(
                      row,
                      note.line(row),
                      cell(cells, owner),
                      cell(cells, action),
                      cell(cells, due)));
            }
            row++;
          }
          n = row;
          continue;
        }
      }
      n++;
    }
    return items;
  }

  /** Splits on unescaped {@code |}, trimming an optional leading and trailing pipe. */
  static List<String> splitCells(String line) {
    String s = line.strip();
    if (s.startsWith("|")) {
      s = s.substring(1);
    }
    if (s.endsWith("|") && !s.endsWith("\\|")) {
      s = s.substring(0, s.length() - 1);
    }
    List<String> cells = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      if (c == '\\' && i + 1 < s.length() && s.charAt(i + 1) == '|') {
        current.append('|');
        i++;
      } else if (c == '|') {
        cells.add(current.toString().strip());
        current.setLength(0);
      } else {
        current.append(c);
      }
    }
    cells.add(current.toString().strip());
    return cells;
  }

  private static int indexOf(List<String> header, String name) {
    for (int i = 0; i < header.size(); i++) {
      if (header.get(i).toLowerCase(Locale.ROOT).equals(name)) {
        return i;
      }
    }
    return -1;
  }

  private static String cell(List<String> cells, int index) {
    return index < cells.size() ? cells.get(index) : "";
  }
}
