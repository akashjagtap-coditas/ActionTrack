package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TableParserTest {

  private final TableParser parser = new TableParser();
  private final MarkdownMasker masker = new MarkdownMasker();

  private List<RawActionItem> parse(String... lines) {
    return parser.parse(masker.mask(List.of(lines)));
  }

  @Test
  void headerInAnyOrderAndCaseWithExtraColumns() {
    List<RawActionItem> items =
        parse(
            "| DUE | Notes | action | Owner |",
            "|-----|-------|--------|-------|",
            "| 2026-10-09 | x | Refresh the brand kit | Anita |");

    assertThat(items).hasSize(1);
    RawActionItem item = items.get(0);
    assertThat(item.kind()).isEqualTo(ItemKind.TABLE_ROW);
    assertThat(item.ownerCell()).contains("Anita");
    assertThat(item.body()).isEqualTo("Refresh the brand kit");
    assertThat(item.dueCell()).contains("2026-10-09");
    assertThat(item.checked()).isFalse();
    assertThat(item.lineNo()).isEqualTo(3);
  }

  @Test
  void delimiterRowIsRequired() {
    assertThat(parse("| Owner | Action | Due |", "| Anita | Do it | Friday |")).isEmpty();
  }

  @Test
  void rowsEndAtFirstLineWithoutPipe() {
    List<RawActionItem> items =
        parse(
            "Owner | Action | Due",
            ":--|:--:|--:",
            "A | a | ",
            "B | b | Friday",
            "",
            "C | c | Monday");

    assertThat(items).extracting(RawActionItem::body).containsExactly("a", "b");
    assertThat(items).extracting(RawActionItem::lineNo).containsExactly(3, 4);
  }

  @Test
  void emptyRowsAreSkipped() {
    List<RawActionItem> items =
        parse("| Owner | Action | Due |", "|---|---|---|", "|  |  |  |", "| A | a | - |");

    assertThat(items).extracting(RawActionItem::body).containsExactly("a");
  }

  @Test
  void escapedPipeIsKeptInACell() {
    List<RawActionItem> items =
        parse("| Owner | Action | Due |", "|---|---|---|", "| A | pick a \\| b | |");

    assertThat(items.get(0).body()).isEqualTo("pick a | b");
    assertThat(items.get(0).dueCell()).isEqualTo(Optional.of(""));
  }

  @Test
  void tableWithoutRequiredColumnsIsIgnored() {
    assertThat(parse("| Owner | Task |", "|---|---|", "| A | a |")).isEmpty();
  }

  @Test
  void sampleOffsiteTableRow() {
    var text =
        (NoteReadResult.Text)
            new NoteReader().readText(Path.of("notes", "2026-09-30-q4-offsite.md"));
    List<RawActionItem> items = parser.parse(masker.mask(text.lines()));

    assertThat(items).hasSize(1);
    assertThat(items.get(0).ownerCell()).contains("Anita");
    assertThat(items.get(0).body()).isEqualTo("Refresh the brand kit");
    assertThat(items.get(0).dueCell()).contains("2026-10-09");
    assertThat(items.get(0).rawLine()).isEqualTo("| Anita | Refresh the brand kit | 2026-10-09 |");
  }
}
