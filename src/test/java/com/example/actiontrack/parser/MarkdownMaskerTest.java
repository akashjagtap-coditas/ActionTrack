package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MarkdownMaskerTest {

  private final MarkdownMasker masker = new MarkdownMasker();

  private MaskedNote mask(String... lines) {
    return masker.mask(List.of(lines));
  }

  private static MaskedNote maskSample(String fileName) {
    var text = (NoteReadResult.Text) new NoteReader().readText(Path.of("notes", fileName));
    return new MarkdownMasker().mask(text.lines());
  }

  private static List<String> liveLinesContaining(MaskedNote note, String needle) {
    return IntStream.rangeClosed(1, note.size())
        .mapToObj(note::live)
        .filter(l -> l.contains(needle))
        .toList();
  }

  @Test
  void frontMatterClosedByDashes() {
    MaskedNote n = mask("---", "title: X", "date: 2026-09-16", "---", "- [ ] A to b");

    assertThat(n.frontMatter()).contains("title: X\ndate: 2026-09-16");
    assertThat(n.live(1)).isEmpty();
    assertThat(n.live(2)).isEmpty();
    assertThat(n.live(4)).isEmpty();
    assertThat(n.live(5)).isEqualTo("- [ ] A to b");
  }

  @Test
  void frontMatterClosedByDots() {
    MaskedNote n = mask("---", "title: X", "...", "text");

    assertThat(n.frontMatter()).contains("title: X");
    assertThat(n.live(4)).isEqualTo("text");
  }

  @Test
  void unclosedFrontMatterLeavesLineOneLive() {
    MaskedNote n = mask("---", "- [ ] A to b");

    assertThat(n.frontMatter()).isEmpty();
    assertThat(n.live(1)).isEqualTo("---");
    assertThat(n.live(2)).isEqualTo("- [ ] A to b");
  }

  @Test
  void backtickAndTildeFences() {
    MaskedNote n =
        mask("```", "- [ ] A to b", "```", "~~~ md", "- [ ] C to d", "~~~", "- [ ] E to f");

    assertThat(n.live(2)).isEmpty();
    assertThat(n.live(5)).isEmpty();
    assertThat(n.live(7)).isEqualTo("- [ ] E to f");
  }

  @Test
  void longerClosingFenceClosesShorterOnly() {
    MaskedNote n = mask("````", "```", "- [ ] hidden", "`````", "- [ ] live");

    assertThat(n.live(3)).isEmpty();
    assertThat(n.live(5)).isEqualTo("- [ ] live");
  }

  @Test
  void fenceOfOtherCharacterDoesNotClose() {
    MaskedNote n = mask("```", "~~~", "- [ ] hidden", "```", "- [ ] live");

    assertThat(n.live(3)).isEmpty();
    assertThat(n.live(5)).isEqualTo("- [ ] live");
  }

  @Test
  void unclosedFenceMasksToEndOfFile() {
    MaskedNote n = mask("text", "```", "- [ ] A to b", "- [ ] C to d");

    assertThat(n.live(1)).isEqualTo("text");
    assertThat(n.live(3)).isEmpty();
    assertThat(n.live(4)).isEmpty();
  }

  @Test
  void blockquotesAtAnyDepthLazyContinuationLive() {
    MaskedNote n = mask("> quote", "  >> - [ ] A to b", "lazy continuation", "> - [x] C to d");

    assertThat(n.live(1)).isEmpty();
    assertThat(n.live(2)).isEmpty();
    assertThat(n.live(3)).isEqualTo("lazy continuation");
    assertThat(n.live(4)).isEmpty();
  }

  @Test
  void inlineCommentKeepsTextAroundIt() {
    MaskedNote n = mask("before <!-- hidden --> after");

    assertThat(n.live(1)).isEqualTo("before  after");
  }

  @Test
  void multiLineCommentWithLiveTextAfterClose() {
    MaskedNote n = mask("<!-- start", "- [ ] hidden", "end --> - [ ] A to b", "- [ ] C to d");

    assertThat(n.live(1)).isEmpty();
    assertThat(n.live(2)).isEmpty();
    assertThat(n.live(3)).isEqualTo(" - [ ] A to b");
    assertThat(n.live(4)).isEqualTo("- [ ] C to d");
  }

  @Test
  void sampleIncidentReviewQuotedRefundIsMasked() {
    MaskedNote n = maskSample("2026-09-21-incident-review.md");

    assertThat(liveLinesContaining(n, "refund affected customers"))
        .containsExactly("- [ ] Karan to refund affected customers");
    assertThat(liveLinesContaining(n, "owns refunds")).isEmpty();
  }

  @Test
  void sampleSecurityReviewDecoysAreMasked() {
    MaskedNote n = maskSample("2026-10-09-security-review.md");

    assertThat(liveLinesContaining(n, "remediate finding")).isEmpty();
    assertThat(liveLinesContaining(n, "auditor's template")).isEmpty();
    assertThat(liveLinesContaining(n, "hardware tokens")).isEmpty();
    assertThat(liveLinesContaining(n, "enable MFA")).hasSize(1);
  }
}
