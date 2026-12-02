package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.parser.FrontMatterParser.FrontMatter;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class FrontMatterParserTest {

  private final FrontMatterParser parser = new FrontMatterParser();

  @Test
  void keysAreCaseInsensitive() {
    FrontMatter fm = parser.parse("Title: Standup\nDATE: 2026-09-16\nAttendees: [Anita Desai]");

    assertThat(fm.title()).contains("Standup");
    assertThat(fm.date()).contains("2026-09-16");
    assertThat(fm.attendees()).contains(List.of("Anita Desai"));
  }

  @Test
  void unquotedAndQuotedDatesAreText() {
    assertThat(parser.parse("date: 2026-09-16").date()).contains("2026-09-16");
    assertThat(parser.parse("date: \"2026-09-16\"").date()).contains("2026-09-16");
    assertThat(parser.parse("date: 9 September 2026").date()).contains("9 September 2026");
  }

  @Test
  void attendeesAsFlowListBlockListAndString() {
    assertThat(parser.parse("attendees: [A One, B Two]").attendees())
        .contains(List.of("A One", "B Two"));
    assertThat(parser.parse("attendees:\n  - A One\n  - B Two\n").attendees())
        .contains(List.of("A One", "B Two"));
    assertThat(parser.parse("attendees: A One, B Two; C Three").attendees())
        .contains(List.of("A One", "B Two", "C Three"));
  }

  @Test
  void invalidYamlGivesEmptyResult() {
    assertThat(parser.parse("title: [unclosed\n  : : :")).isEqualTo(FrontMatter.EMPTY);
    assertThat(parser.parse("just a string")).isEqualTo(FrontMatter.EMPTY);
    assertThat(parser.parse("")).isEqualTo(FrontMatter.EMPTY);
  }

  @Test
  void sampleStandupFrontMatter() {
    var text =
        (NoteReadResult.Text) new NoteReader().readText(Path.of("notes", "2026-09-16-standup.md"));
    MaskedNote masked = new MarkdownMasker().mask(text.lines());

    FrontMatter fm = parser.parse(masked.frontMatter().orElseThrow());

    assertThat(fm.title()).contains("Team standup");
    assertThat(fm.date()).contains("2026-09-16");
    assertThat(fm.attendees()).contains(List.of("Anita Desai", "Lena Fischer", "Meera Iyer"));
  }
}
