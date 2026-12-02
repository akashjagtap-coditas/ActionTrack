package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.parser.NoteHeaderParser.NoteHeader;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class NoteHeaderParserTest {

  private final NoteHeaderParser parser = new NoteHeaderParser();
  private final MarkdownMasker masker = new MarkdownMasker();

  private NoteHeader parse(String fileName, String... lines) {
    return parser.parse(masker.mask(List.of(lines)), fileName);
  }

  @Test
  void titleFromFirstHeadingWithOptionalMeetingPrefix() {
    assertThat(parse("x.md", "# Meeting: Quote portal kickoff").title())
        .isEqualTo("Quote portal kickoff");
    assertThat(parse("x.md", "# Design review (brain dump)").title())
        .isEqualTo("Design review (brain dump)");
    assertThat(parse("x.md", "# meeting: Lower case", "# Second").title()).isEqualTo("Lower case");
    assertThat(parse("x.md", "## Not a title", "# Real title ##").title()).isEqualTo("Real title");
  }

  @Test
  void titleFallsBackToFileStem() {
    assertThat(parse("2026-10-03-sales-pipeline.md", "Date: 2026-10-03").title())
        .isEqualTo("2026-10-03-sales-pipeline");
  }

  @Test
  void dateLineValueIsCapturedRaw() {
    NoteHeader h = parse("x.md", "# T", "Date: sometime last week", "Date: 2026-01-01");

    assertThat(h.dateValue()).contains("sometime last week");
    assertThat(h.dateSource()).contains(DateSource.DATE_LINE);
    assertThat(h.dateLineNo()).contains(2);
  }

  @Test
  void noDateLine() {
    NoteHeader h = parse("x.md", "- [ ] Sam to chase the vendor");

    assertThat(h.dateValue()).isEmpty();
    assertThat(h.dateSource()).isEmpty();
  }

  @Test
  void attendeesSplitCleanedAndCollapsed() {
    NoteHeader h = parse("x.md", "Attendees: Priya  Nair (remote);  Rahul Mehta , , Anita Desai");

    assertThat(h.attendees()).containsExactly("Priya Nair", "Rahul Mehta", "Anita Desai");
  }

  @Test
  void frontMatterBeatsLiveLines() {
    NoteHeader h =
        parse(
            "x.md",
            "---",
            "title: From YAML",
            "date: 2026-09-16",
            "attendees: [Anita Desai]",
            "---",
            "# From heading",
            "Date: 2026-01-01",
            "Attendees: Someone Else");

    assertThat(h.title()).isEqualTo("From YAML");
    assertThat(h.dateValue()).contains("2026-09-16");
    assertThat(h.dateSource()).contains(DateSource.FRONT_MATTER);
    assertThat(h.attendees()).containsExactly("Anita Desai");
  }

  @Test
  void maskedLinesAreIgnored() {
    NoteHeader h =
        parse("x.md", "```", "# example title", "Date: 2020-01-01", "```", "> Attendees: X Y");

    assertThat(h.title()).isEqualTo("x");
    assertThat(h.dateValue()).isEmpty();
    assertThat(h.attendees()).isEmpty();
  }

  @Test
  void sampleQaStandup() {
    var text =
        (NoteReadResult.Text)
            new NoteReader().readText(Path.of("notes", "2026-09-09-qa-standup.md"));
    NoteHeader h = parser.parse(masker.mask(text.lines()), "2026-09-09-qa-standup.md");

    assertThat(h.title()).isEqualTo("QA and billing standup");
    assertThat(h.dateValue()).contains("9 September 2026");
    assertThat(h.attendees()).containsExactly("Rahul Verma", "Priya Shah", "Karan Joshi");
  }
}
