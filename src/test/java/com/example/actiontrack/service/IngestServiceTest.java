package com.example.actiontrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.actiontrack.config.AppPaths;
import com.example.actiontrack.parser.NoteReadResult;
import com.example.actiontrack.parser.NoteReader;
import com.example.actiontrack.parser.ParsedNote;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** T-26, T-27, T-28: {@link IngestService} against fixtures and a temp SQLite file. */
class IngestServiceTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-10-15T09:00:00Z"), ZoneOffset.UTC);
  private static final Path FIXTURES = Path.of("src", "test", "resources", "fixtures");
  private static final Path NOTES = Path.of("notes");

  @TempDir Path tmp;

  // ---------------------------------------------------------------- T-26 listing

  @Test
  void listingReadsOnlyDirectMdChildrenCaseInsensitive() throws IOException {
    Path in = folder("in");
    copyFixture("four-items", in);
    write(in.resolve("EXTRA.MD"), note("2026-10-02", "Sam Okafor", "- [ ] Sam to book the room"));
    Path sub = Files.createDirectories(in.resolve("sub"));
    write(sub.resolve("2026-10-03-nested.md"), note("2026-10-03", "Sam Okafor", "- [ ] Sam to x"));
    write(in.resolve("readme.txt"), "- [ ] Sam to read this");

    IngestReport r = ingest(in);

    assertThat(r.mdFilesRead()).isEqualTo(2);
    assertThat(r.notesIngested()).isEqualTo(2);
    assertThat(r.skipped()).isEmpty();
    assertThat(r.ignored())
        .extracting(IngestReport.Entry::fileName, IngestReport.Entry::code)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("readme.txt", "NOT_MARKDOWN"),
            org.assertj.core.groups.Tuple.tuple("sub", "DIRECTORY"));
    assertThat(itemTasks()).hasSize(5).contains("book the room").doesNotContain("x");
  }

  @Test
  void listingSkipsMalformedNotesWithReasonsAndContinues() throws IOException {
    Path in = folder("in");
    copyFixture("four-items", in);
    Files.write(in.resolve("empty.md"), new byte[0]);
    Files.write(in.resolve("binary.md"), new byte[] {0, 1, 2, (byte) 0xFF, 'a'});
    write(in.resolve("nodate.md"), "# Meeting: x\n\n- [ ] Sam to do it\n");

    IngestReport r = ingest(in);

    assertThat(r.mdFilesRead()).isEqualTo(4);
    assertThat(r.notesIngested()).isEqualTo(1);
    assertThat(r.notesSkipped()).isEqualTo(3);
    assertThat(r.skipped())
        .extracting(IngestReport.Entry::fileName, IngestReport.Entry::code)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("binary.md", "NOT_TEXT"),
            org.assertj.core.groups.Tuple.tuple("empty.md", "EMPTY"),
            org.assertj.core.groups.Tuple.tuple("nodate.md", "NO_DATE"));
    assertThat(r.skipped()).allSatisfy(e -> assertThat(e.message()).isNotBlank());
    assertThat(itemTasks()).hasSize(4);
  }

  @Test
  void listingParserThatThrowsGivesParseError() throws IOException {
    Path in = folder("in");
    copyFixture("four-items", in);
    write(in.resolve("2026-10-02-boom.md"), note("2026-10-02", "Sam Okafor", "- [ ] Sam to x"));
    NoteReader throwing =
        new NoteReader() {
          @Override
          public NoteReadResult read(Path file) {
            if (file.getFileName().toString().contains("boom")) {
              throw new IllegalStateException("parser bug");
            }
            return super.read(file);
          }
        };

    IngestReport r = ingest(new IngestService(workspace(), CLOCK, throwing), in);

    assertThat(r.skipped())
        .singleElement()
        .satisfies(e -> {
          assertThat(e.fileName()).isEqualTo("2026-10-02-boom.md");
          assertThat(e.code()).isEqualTo("PARSE_ERROR");
          assertThat(e.message()).contains("could not be parsed");
        });
    assertThat(itemTasks()).hasSize(4);
  }

  @Test
  void listingMissingOrNonDirectoryFolderIsAUsageError() throws IOException {
    Path file = write(tmp.resolve("plain.md"), "x");

    assertThatThrownBy(() -> ingest(tmp.resolve("missing"))).isInstanceOf(UsageException.class);
    assertThatThrownBy(() -> ingest(file)).isInstanceOf(UsageException.class);
  }

  @Test
  void listingNotesAreProcessedInMeetingDateThenFileNameOrder() throws IOException {
    Path in = folder("in");
    write(in.resolve("a-late.md"), note("2026-09-10", "Sam Okafor", "- [ ] Sam to write late"));
    write(in.resolve("c-early.md"), note("2026-09-01", "Sam Okafor", "- [ ] Sam to write c"));
    write(in.resolve("b-early.md"), note("2026-09-01", "Sam Okafor", "- [ ] Sam to write b"));

    ingest(in);

    assertThat(itemIdByTask("write b")).isLessThan(itemIdByTask("write c"));
    assertThat(itemIdByTask("write c")).isLessThan(itemIdByTask("write late"));
  }

  @Test
  void listingDatabaseErrorIsNotSwallowed() throws IOException {
    Path in = folder("in");
    copyFixture("four-items", in);
    Path dbIsADirectory = Files.createDirectories(tmp.resolve("db-dir"));

    assertThatThrownBy(() ->
            service()
                .ingest(
                    new IngestService.Request(in, Optional.of(dbIsADirectory), Optional.empty())))
        .isNotInstanceOf(UsageException.class);
  }

  // ---------------------------------------------------------------- T-27 items

  @Test
  void itemsFourDistinctItemsGetDistinctIds() throws IOException {
    Path in = folder("in");
    copyFixture("four-items", in);

    IngestReport r = ingest(in);

    assertThat(r.itemsCreated()).isEqualTo(4);
    assertThat(r.itemsUpdated()).isZero();
    assertThat(r.itemsMarkedDone()).isZero();
    List<Map<String, Object>> rows = rows("SELECT id FROM action_item");
    assertThat(rows).extracting(m -> m.get("id")).hasSize(4).doesNotHaveDuplicates();
  }

  @Test
  void itemsDueDatesAreResolvedAgainstTheMeetingDate() throws IOException {
    Path in = folder("in");
    copyFixture("four-items", in); // meeting 2026-10-01, a Thursday

    ingest(in);

    assertThat(dueByTask("send the revised quote to Acme")).isEqualTo("2026-10-02");
    assertThat(dueByTask("audit colour contrast on the dashboard")).isEqualTo("2026-10-09");
    assertThat(dueByTask("rotate the staging credentials")).isEqualTo("2026-10-02");
    assertThat(dueByTask("share the VPN guide")).isNull();
  }

  @Test
  void itemsOpenAndDoneFromCheckboxes() throws IOException {
    Path in = folder("in");
    copyFixture("open-and-done", in);

    IngestReport r = ingest(in);

    assertThat(item("draft the release notes"))
        .containsEntry("status", "OPEN")
        .containsEntry("done_source", null);
    assertThat(item("update the changelog"))
        .containsEntry("status", "DONE")
        .containsEntry("done_source", "NOTE");
    assertThat(r.itemsCreated()).isEqualTo(2);
    assertThat(r.itemsMarkedDone()).as("first seen done is created, not marked done").isZero();
  }

  @Test
  void itemsSameItemInTwoNotesIsOneItemWithTwoMentions() throws IOException {
    Path in = folder("in");
    write(
        in.resolve("2026-09-01-a.md"),
        note("2026-09-01", "Sam Okafor", "- [ ] Sam to share the VPN guide"));
    write(
        in.resolve("2026-09-08-b.md"),
        note("2026-09-08", "Sam Okafor", "- [ ] Sam to share VPN guide —"));

    IngestReport r = ingest(in);

    assertThat(r.itemsCreated()).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM action_item")).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM mention")).isEqualTo(2);
    assertThat(item("share the VPN guide")).isNotNull();
  }

  @Test
  void itemsTwoOwnersOnOneLineGiveTwoItemsSharingTheLine() throws IOException {
    Path in = folder("in");
    write(
        in.resolve("2026-09-18-review.md"),
        note(
            "2026-09-18",
            "Anita Desai, Rahul Mehta",
            "- [ ] Anita & Rahul to agree on the component API by Wednesday"));

    IngestReport r = ingest(in);

    assertThat(r.itemsCreated()).isEqualTo(2);
    List<Map<String, Object>> rows =
        rows(
            "SELECT i.id, p.full_name, m.line_no, i.due_date FROM action_item i"
                + " JOIN person p ON p.id = i.owner_person_id"
                + " JOIN mention m ON m.item_id = i.id ORDER BY i.id");
    assertThat(rows)
        .extracting(m -> m.get("full_name"))
        .containsExactly("Anita Desai", "Rahul Mehta");
    assertThat(rows).extracting(m -> m.get("line_no")).containsOnly(5);
    assertThat(rows).extracting(m -> m.get("due_date")).containsOnly("2026-09-23");
  }

  @Test
  void itemsCountsCreatedUpdatedMarkedDone() throws IOException {
    Path in = folder("in");
    write(
        in.resolve("2026-09-01-a.md"),
        note("2026-09-01", "Sam Okafor", "- [ ] Sam to write the runbook\n- [ ] Sam to fix CI"));
    IngestReport first = ingest(in);
    assertThat(first.itemsCreated()).isEqualTo(2);

    write(
        in.resolve("2026-09-08-b.md"),
        note(
            "2026-09-08",
            "Sam Okafor",
            "- [x] Sam to write the runbook\n- [ ] Sam to fix CI\n- [ ] Sam to plan the demo"));
    IngestReport second = ingest(in);

    assertThat(second.itemsCreated()).isEqualTo(1);
    assertThat(second.itemsUpdated()).as("runbook and CI got new mentions").isEqualTo(2);
    assertThat(second.itemsMarkedDone()).isEqualTo(1);
    assertThat(item("write the runbook")).containsEntry("status", "DONE");

    IngestReport third = ingest(in);
    assertThat(List.of(third.itemsCreated(), third.itemsUpdated(), third.itemsMarkedDone()))
        .containsOnly(0);
  }

  @Test
  void itemsOneTransactionPerNote() throws IOException {
    Path in = folder("in");
    write(in.resolve("2026-09-01-good.md"), note("2026-09-01", "Sam Okafor", "- [ ] Sam to a"));
    write(
        in.resolve("2026-09-02-bad.md"),
        note("2026-09-02", "Sam Okafor", "- [ ] Sam to b\n- [ ] Sam to c"));
    // Turns the second item of the bad note into an invalid row (line_no 0): the database
    // rejects it after the note row and the first item were written in the same transaction.
    NoteReader corrupting =
        new NoteReader() {
          @Override
          public NoteReadResult read(Path file) {
            NoteReadResult r = super.read(file);
            if (r instanceof NoteReadResult.Parsed p && p.note().fileName().contains("bad")) {
              ParsedNote n = p.note();
              ParsedNote.Item last = n.items().getLast();
              List<ParsedNote.Item> items =
                  List.of(
                      n.items().getFirst(),
                      new ParsedNote.Item(
                          0,
                          last.kind(),
                          last.rawLine(),
                          last.checked(),
                          last.owner(),
                          last.task(),
                          last.due(),
                          last.dueFromCell()));
              return new NoteReadResult.Parsed(
                  new ParsedNote(
                      n.path(),
                      n.fileName(),
                      n.sha256(),
                      n.title(),
                      n.meetingDate(),
                      n.dateSource(),
                      n.dateFallback(),
                      n.rawDateValue(),
                      n.dateLineNo(),
                      n.attendees(),
                      items));
            }
            return r;
          }
        };

    assertThatThrownBy(() -> ingest(new IngestService(workspace(), CLOCK, corrupting), in))
        .as("a database error is not swallowed")
        .isNotInstanceOf(UsageException.class);

    assertThat(rows("SELECT file_name FROM meeting_note"))
        .extracting(m -> m.get("file_name"))
        .containsExactly("2026-09-01-good.md");
    assertThat(itemTasks()).containsExactly("a");
  }

  // ---------------------------------------------------------------- T-28 warnings

  @Test
  void warningsAmbiguousOwnerWithCandidatesAndItemId() throws IOException {
    Path in = folder("in");
    write(
        in.resolve("2026-09-17-sync.md"),
        note("2026-09-17", "Priya Nair, Priya Shah", "- [ ] Priya to own the hiring plan"));

    IngestReport r = ingest(in);

    long id = itemIdByTask("own the hiring plan");
    assertThat(r.warnings())
        .singleElement()
        .satisfies(w -> {
          assertThat(w.code()).isEqualTo("AMBIGUOUS_OWNER");
          assertThat(w.lineNo()).contains(5);
          assertThat(w.itemId()).contains(id);
          assertThat(w.message())
              .isEqualTo("ambiguous owner \"Priya\": Priya Nair, Priya Shah (item #" + id + ")");
        });
    assertThat(item("own the hiring plan")).containsEntry("owner_state", "AMBIGUOUS");
    assertThat(
            rows(
                "SELECT p.full_name FROM action_item_candidate c JOIN person p"
                    + " ON p.id = c.person_id WHERE c.item_id = "
                    + id))
        .extracting(m -> m.get("full_name"))
        .containsExactlyInAnyOrder("Priya Nair", "Priya Shah");
  }

  @Test
  void warningsUnknownOwner() throws IOException {
    Path in = folder("in");
    write(
        in.resolve("2026-09-17-sync.md"),
        note("2026-09-17", "Sam Okafor", "- [ ] Zed to file the expense report"));

    IngestReport r = ingest(in);

    long id = itemIdByTask("file the expense report");
    assertThat(r.warnings())
        .singleElement()
        .satisfies(w -> {
          assertThat(w.code()).isEqualTo("UNKNOWN_OWNER");
          assertThat(w.itemId()).contains(id);
          assertThat(w.message()).contains("\"Zed\"");
        });
    assertThat(item("file the expense report"))
        .containsEntry("owner_state", "AMBIGUOUS")
        .containsEntry("owner_raw", "Zed");
    assertThat(count("SELECT count(*) FROM action_item_candidate")).isZero();
  }

  @Test
  void warningsMissingAttendeesOncePerNote() throws IOException {
    Path in = folder("in");
    copyFile(NOTES.resolve("2026-09-23-standup.md"), in);

    IngestReport r = ingest(in);

    assertThat(r.warnings())
        .filteredOn(w -> w.code().equals("MISSING_ATTENDEES"))
        .singleElement()
        .satisfies(w -> {
          assertThat(w.fileName()).isEqualTo("2026-09-23-standup.md");
          assertThat(w.lineNo()).isEmpty();
          assertThat(w.itemId()).isEmpty();
          assertThat(w.message()).isEqualTo("missing attendees");
        });
    assertThat(r.warnings())
        .filteredOn(w -> w.code().equals("UNKNOWN_OWNER"))
        .as("no people config: Rahul and Sam are unknown (AC-EC-11)")
        .hasSize(2);
  }

  @Test
  void warningsDateFallback() throws IOException {
    Path in = folder("in");
    copyFile(NOTES.resolve("2026-10-03-sales-pipeline.md"), in);

    IngestReport r = ingest(in);

    assertThat(r.warnings())
        .singleElement()
        .satisfies(w -> {
          assertThat(w.code()).isEqualTo("DATE_FALLBACK");
          assertThat(w.location()).isEqualTo("2026-10-03-sales-pipeline.md:2");
          assertThat(w.message())
              .isEqualTo(
                  "meeting date \"sometime last week\" not understood; used 2026-10-03 from the"
                      + " file name");
        });
    assertThat(dueByTask("chase Orbit Labs")).isEqualTo("2026-10-09");
  }

  @Test
  void warningsUnresolvedDueKeepsRawAndNullDate() throws IOException {
    Path in = folder("in");
    copyFixture("invalid-due", in);

    IngestReport r = ingest(in);

    assertThat(item("send the budget draft"))
        .containsEntry("due_date", null)
        .containsEntry("due_raw", "31 Sep");
    assertThat(item("Prepare the launch checklist"))
        .containsEntry("due_date", null)
        .containsEntry("due_raw", "next sprint");
    assertThat(r.warnings())
        .extracting(IngestReport.Entry::code, IngestReport.Entry::location)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple("UNRESOLVED_DUE", "2026-09-20-planning.md:6"),
            org.assertj.core.groups.Tuple.tuple("UNRESOLVED_DUE", "2026-09-20-planning.md:10"));
    assertThat(r.warnings()).allSatisfy(w -> assertThat(w.itemId()).isPresent());
  }

  @Test
  void warningsReopenedItemIsOpenWithStatusConflict() throws IOException {
    Path in = folder("in");
    copyFixture("reopen", in);

    IngestReport r = ingest(in);

    long id = itemIdByTask("archive the old dashboards");
    assertThat(count("SELECT count(*) FROM action_item")).isEqualTo(1);
    assertThat(item("archive the old dashboards"))
        .containsEntry("status", "OPEN")
        .containsEntry("done_source", null);
    assertThat(r.warnings())
        .singleElement()
        .satisfies(w -> {
          assertThat(w.code()).isEqualTo("STATUS_CONFLICT");
          assertThat(w.location()).isEqualTo("2026-09-17-sync.md:9");
          assertThat(w.itemId()).contains(id);
          assertThat(w.message()).contains("reopened by 2026-09-17-sync.md:9");
        });
  }

  @Test
  void warningsAreSortedByFileNameAndLine() throws IOException {
    Path in = folder("in");
    copyFixture("invalid-due", in);
    copyFixture("reopen", in);
    copyFile(NOTES.resolve("2026-09-23-standup.md"), in);
    copyFile(NOTES.resolve("2026-10-03-sales-pipeline.md"), in);
    write(
        in.resolve("2026-09-20-zz.md"),
        note(
            "2026-09-20",
            "Priya Nair, Priya Shah",
            "- [ ] Priya to own the hiring plan\n- [ ] Zed to file the report"));

    IngestReport r = ingest(in);

    assertThat(r.warnings()).hasSizeGreaterThanOrEqualTo(8);
    Comparator<IngestReport.Entry> order =
        Comparator.comparing(IngestReport.Entry::fileName).thenComparing(e -> e.lineNo().orElse(0));
    assertThat(r.warnings()).isSortedAccordingTo(order);
  }

  // ---------------------------------------------------------------- helpers

  private Workspace workspace() {
    return new Workspace(new AppPaths(tmp.toString()));
  }

  private IngestService service() {
    return new IngestService(workspace(), CLOCK, new NoteReader());
  }

  private Path db() {
    return tmp.resolve("m5.db");
  }

  private IngestReport ingest(Path folder) {
    return ingest(service(), folder);
  }

  private IngestReport ingest(IngestService service, Path folder) {
    return service.ingest(new IngestService.Request(folder, Optional.of(db()), Optional.empty()));
  }

  private Path folder(String name) throws IOException {
    return Files.createDirectories(tmp.resolve(name));
  }

  private static Path write(Path file, String content) throws IOException {
    return Files.writeString(file, content);
  }

  private static String note(String date, String attendees, String items) {
    return "# Meeting: Sync\nDate: " + date + "\nAttendees: " + attendees + "\n\n" + items + "\n";
  }

  private static void copyFixture(String name, Path target) throws IOException {
    try (Stream<Path> s = Files.list(FIXTURES.resolve(name))) {
      for (Path p : s.toList()) {
        copyFile(p, target);
      }
    }
  }

  private static void copyFile(Path source, Path targetDir) throws IOException {
    Files.copy(source, targetDir.resolve(source.getFileName().toString()));
  }

  private List<Map<String, Object>> rows(String sql) {
    try (Database db = DatabaseProvider.open(db())) {
      return db.jdbc().sql(sql).query().listOfRows();
    }
  }

  private int count(String sql) {
    try (Database db = DatabaseProvider.open(db())) {
      return db.jdbc().sql(sql).query(Integer.class).single();
    }
  }

  private List<String> itemTasks() {
    return rows("SELECT task_text FROM action_item ORDER BY id").stream()
        .map(m -> (String) m.get("task_text"))
        .toList();
  }

  private Map<String, Object> item(String taskText) {
    List<Map<String, Object>> found =
        rows("SELECT * FROM action_item").stream()
            .filter(m -> taskText.equals(m.get("task_text")))
            .toList();
    assertThat(found).as("item '" + taskText + "'").hasSize(1);
    return found.getFirst();
  }

  private long itemIdByTask(String taskText) {
    return ((Number) item(taskText).get("id")).longValue();
  }

  private String dueByTask(String taskText) {
    return (String) item(taskText).get("due_date");
  }
}
