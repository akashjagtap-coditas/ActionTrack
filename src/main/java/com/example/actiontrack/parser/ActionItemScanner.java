package com.example.actiontrack.parser;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds checkbox items and {@code ACTION:} lines anywhere in the live text, at any indentation
 * (FR-1.5, FR-1.7, FR-1.11, EC-28, spec §4.4). Table rows come from {@link TableParser}; {@link
 * #scanAll} merges both in line order.
 */
public class ActionItemScanner {

  private static final Pattern CHECKBOX =
      Pattern.compile("^\\s*[-*+]\\s+\\[(?<mark>[ xX])\\]\\s+(?<body>\\S.*?)\\s*$");
  private static final Pattern ACTION = Pattern.compile("^\\s*ACTION:\\s*(?<body>\\S.*?)\\s*$");

  private final TableParser tableParser;

  public ActionItemScanner() {
    this(new TableParser());
  }

  public ActionItemScanner(TableParser tableParser) {
    this.tableParser = tableParser;
  }

  /** Checkbox items and ACTION lines. */
  public List<RawActionItem> scan(MaskedNote note) {
    List<RawActionItem> items = new ArrayList<>();
    for (int n = 1; n <= note.size(); n++) {
      String live = note.live(n);
      if (live.isEmpty()) {
        continue;
      }
      Matcher m = CHECKBOX.matcher(live);
      if (m.matches()) {
        boolean checked = !m.group("mark").equals(" ");
        items.add(RawActionItem.checkbox(n, note.line(n), checked, m.group("body")));
        continue;
      }
      m = ACTION.matcher(live);
      if (m.matches()) {
        items.add(RawActionItem.actionLine(n, note.line(n), m.group("body")));
      }
    }
    return items;
  }

  /** Checkbox items, ACTION lines and table rows, in line order. */
  public List<RawActionItem> scanAll(MaskedNote note) {
    List<RawActionItem> items = new ArrayList<>(scan(note));
    items.addAll(tableParser.parse(note));
    items.sort(Comparator.comparingInt(RawActionItem::lineNo));
    return items;
  }
}
