package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class ActionItemScannerTest {

  private final ActionItemScanner scanner = new ActionItemScanner();
  private final MarkdownMasker masker = new MarkdownMasker();

  private List<RawActionItem> scan(String... lines) {
    return scanner.scan(masker.mask(List.of(lines)));
  }

  @Test
  void allBulletKindsAndIndentation() {
    List<RawActionItem> items =
        scan("- [ ] A to a", "* [ ] B to b", "+ [ ] C to c", "      - [ ] D to d");

    assertThat(items)
        .extracting(RawActionItem::body)
        .containsExactly("A to a", "B to b", "C to c", "D to d");
    assertThat(items).allMatch(i -> i.kind() == ItemKind.CHECKBOX);
  }

  @Test
  void checkedMarks() {
    List<RawActionItem> items = scan("- [ ] open", "- [x] done", "- [X] done too");

    assertThat(items).extracting(RawActionItem::checked).containsExactly(false, true, true);
  }

  @Test
  void nestedItemIsIndependentWithItsOwnLine() {
    List<RawActionItem> items = scan("intro", "- [ ] Parent to p", "  - [ ] Child to c");

    assertThat(items).extracting(RawActionItem::lineNo).containsExactly(2, 3);
    assertThat(items.get(1).rawLine()).isEqualTo("  - [ ] Child to c");
  }

  @Test
  void actionLinesUpperCaseOnly() {
    List<RawActionItem> items = scan("ACTION: Karan to circulate", "action: lower is ignored");

    assertThat(items).hasSize(1);
    assertThat(items.get(0).kind()).isEqualTo(ItemKind.ACTION_LINE);
    assertThat(items.get(0).body()).isEqualTo("Karan to circulate");
    assertThat(items.get(0).checked()).isFalse();
  }

  @Test
  void maskedLinesProduceNothing() {
    assertThat(scan("> - [ ] quoted", "```", "- [ ] code", "```", "<!-- - [ ] comment -->"))
        .isEmpty();
  }

  @Test
  void notCheckboxes() {
    assertThat(scan("- [] no space", "-[ ] no space after bullet", "- [ ]", "- [y] other mark"))
        .isEmpty();
  }

  @Test
  void itemsOutsideAnActionItemsHeading() {
    assertThat(scan("## Discussion", "- [ ] A to a", "Some text")).hasSize(1);
  }

  @Test
  void sampleOffsiteYieldsAllBulletKindsNestedAndActionLine() {
    var text =
        (NoteReadResult.Text)
            new NoteReader().readText(Path.of("notes", "2026-09-30-q4-offsite.md"));
    List<RawActionItem> items = scanner.scan(masker.mask(text.lines()));

    assertThat(items)
        .extracting(RawActionItem::body)
        .containsExactly(
            "Meera to finalise the Q4 sales targets by Oct 3rd",
            "Karan to validate targets against the budget by Oct 5th",
            "Lena to run the customer survey, results due 15 October",
            "Sam to propose the on-call rotation by mid-October",
            "Priya to own the hiring plan for the two QA roles",
            "Rahul to prepare the architecture overview by Friday",
            "Everyone to submit their Q4 goals by 7 Oct",
            "Karan to circulate the offsite summary tomorrow");
    assertThat(items.get(items.size() - 1).kind()).isEqualTo(ItemKind.ACTION_LINE);
  }
}
