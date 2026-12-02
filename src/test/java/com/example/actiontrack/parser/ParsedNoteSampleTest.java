package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Parses the real sample set in {@code notes/} (read-only). */
class ParsedNoteSampleTest {

  private static final Path NOTES = Path.of("notes");
  private static final Map<String, NoteReadResult> RESULTS = new TreeMap<>();

  @BeforeAll
  static void readAll() throws IOException {
    NoteReader reader = new NoteReader();
    try (Stream<Path> files = Files.list(NOTES)) {
      files
          .filter(p -> p.getFileName().toString().endsWith(".md"))
          .forEach(p -> RESULTS.put(p.getFileName().toString(), reader.read(p)));
    }
  }

  private static ParsedNote parsed(String fileName) {
    NoteReadResult r = RESULTS.get(fileName);
    assertThat(r).as(fileName).isInstanceOf(NoteReadResult.Parsed.class);
    return ((NoteReadResult.Parsed) r).note();
  }

  private static Optional<ParsedNote.Item> item(ParsedNote note, String task) {
    return note.items().stream().filter(i -> i.task().equals(task)).findFirst();
  }

  @Test
  void sampleSetHas35NotesAnd3MalformedWithDistinctReasons() {
    assertThat(RESULTS).hasSize(35);

    Map<String, SkipReason> malformed = new TreeMap<>();
    RESULTS.forEach((name, r) -> {
      if (r instanceof NoteReadResult.Malformed m) {
        malformed.put(name, m.reason());
      }
    });

    assertThat(malformed)
        .containsExactlyInAnyOrderEntriesOf(
            Map.of(
                "2026-09-09-notes-final-v2.md", SkipReason.EMPTY,
                "scratch.md", SkipReason.NOT_TEXT,
                "untitled.md", SkipReason.NO_DATE));
    assertThat(malformed.values()).doesNotHaveDuplicates();
  }

  @Test
  void malformedMessagesComeFromTheSpec() {
    NoteReadResult.Malformed m = (NoteReadResult.Malformed) RESULTS.get("untitled.md");
    assertThat(m.message())
        .isEqualTo("no usable meeting date (no parsable Date line and no date in the file name)");
  }

  @Test
  void salesPipelineDateFallsBackToFileName() {
    ParsedNote note = parsed("2026-10-03-sales-pipeline.md");

    assertThat(note.meetingDate()).isEqualTo(LocalDate.of(2026, 10, 3));
    assertThat(note.dateSource()).isEqualTo(DateSource.FILENAME);
    assertThat(note.dateFallback()).isTrue();
    assertThat(note.rawDateValue()).contains("sometime last week");
  }

  @Test
  void acFr13MeetingDates() {
    assertThat(parsed("2026-09-09-qa-standup.md").meetingDate())
        .isEqualTo(LocalDate.of(2026, 9, 9));
    assertThat(parsed("2026-09-14-onboarding-flow-design.md").meetingDate())
        .isEqualTo(LocalDate.of(2026, 9, 14));
    assertThat(parsed("2026-09-09-qa-standup.md").dateFallback()).isFalse();
  }

  @Test
  void acFr14Attendees() {
    assertThat(parsed("2026-09-16-standup.md").attendees())
        .containsExactly("Anita Desai", "Lena Fischer", "Meera Iyer");
  }

  @Test
  void financeSyncHasFourItemsWithoutCarriageReturns() {
    ParsedNote note = parsed("2026-10-02-finance-sync.md");

    assertThat(note.items()).hasSize(4);
    for (ParsedNote.Item i : note.items()) {
      assertThat(i.rawLine()).doesNotContain("\r");
      assertThat(i.task()).doesNotContain("\r");
      i.due().ifPresent(d -> assertThat(d).doesNotContain("\r"));
    }
    assertThat(note.title()).doesNotContain("\r");
    assertThat(note.attendees()).allSatisfy(a -> assertThat(a).doesNotContain("\r"));
  }

  @Test
  void financeSyncSplitsCrlfItems() {
    ParsedNote note = parsed("2026-10-02-finance-sync.md");

    assertThat(item(note, "approve the Q4 cloud spend"))
        .hasValueSatisfying(i -> {
          assertThat(i.checked()).isTrue();
          assertThat(i.due()).isEmpty();
        });
    assertThat(item(note, "cut cloud costs by 10% — proposal"))
        .hasValueSatisfying(i -> assertThat(i.due()).contains("2026-10-09"));
    assertThat(item(note, "prepare the board finance slide"))
        .hasValueSatisfying(i -> assertThat(i.due()).contains("12 Oct"));
  }

  @Test
  void frontMatterStandupHasItemsAndDate() {
    ParsedNote note = parsed("2026-09-16-standup.md");

    assertThat(note.meetingDate()).isEqualTo(LocalDate.of(2026, 9, 16));
    assertThat(note.dateSource()).isEqualTo(DateSource.FRONT_MATTER);
    assertThat(note.items()).hasSize(2);
  }

  @Test
  void acEc27MaskedLinesGiveNoItems() {
    List<String> allLines =
        RESULTS.values().stream()
            .filter(r -> r instanceof NoteReadResult.Parsed)
            .flatMap(r -> ((NoteReadResult.Parsed) r).note().items().stream())
            .flatMap(i -> Stream.of(i.task(), i.rawLine()))
            .toList();

    assertThat(allLines).noneMatch(s -> s.contains("buy hardware tokens"));
    assertThat(allLines).noneMatch(s -> s.contains("remediate finding"));
  }

  @Test
  void acFr19AndAcFr110StringsSplitCorrectly() {
    ParsedNote note = parsed("2026-09-01-quote-portal-kickoff.md");

    ParsedNote.Item quote =
        item(note, "send the revised quote to Acme").orElseThrow(AssertionError::new);
    assertThat(quote.owner()).hasValueSatisfying(o -> assertThat(o.raw()).isEqualTo("Priya"));
    assertThat(quote.due()).contains("Friday");

    ParsedNote.Item staging =
        item(note, "set up the staging environment").orElseThrow(AssertionError::new);
    assertThat(staging.owner()).hasValueSatisfying(o -> assertThat(o.raw()).isEqualTo("Rahul"));
    assertThat(staging.due()).contains("2026-09-08");
  }
}
