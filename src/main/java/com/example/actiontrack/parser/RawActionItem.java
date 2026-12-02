package com.example.actiontrack.parser;

import java.util.Optional;

/**
 * One recognised action item before owner/due/task splitting (spec §4.4).
 *
 * @param lineNo 1-based physical line
 * @param kind checkbox, {@code ACTION:} line or table row
 * @param rawLine the original line, never containing {@code \r}
 * @param checked {@code [x]}/{@code [X]}; always false for ACTION lines and table rows
 * @param body checkbox/ACTION text, or the table's Action cell
 * @param ownerCell table rows only: the Owner cell
 * @param dueCell table rows only: the Due cell
 */
public record RawActionItem(
    int lineNo,
    ItemKind kind,
    String rawLine,
    boolean checked,
    String body,
    Optional<String> ownerCell,
    Optional<String> dueCell) {

  public static RawActionItem checkbox(int lineNo, String rawLine, boolean checked, String body) {
    return new RawActionItem(
        lineNo, ItemKind.CHECKBOX, rawLine, checked, body, Optional.empty(), Optional.empty());
  }

  public static RawActionItem actionLine(int lineNo, String rawLine, String body) {
    return new RawActionItem(
        lineNo, ItemKind.ACTION_LINE, rawLine, false, body, Optional.empty(), Optional.empty());
  }

  public static RawActionItem tableRow(
      int lineNo, String rawLine, String owner, String action, String due) {
    return new RawActionItem(
        lineNo, ItemKind.TABLE_ROW, rawLine, false, action, Optional.of(owner), Optional.of(due));
  }
}
