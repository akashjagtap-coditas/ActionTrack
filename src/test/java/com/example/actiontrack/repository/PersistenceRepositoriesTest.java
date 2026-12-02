package com.example.actiontrack.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.actiontrack.parser.DateSource;
import com.example.actiontrack.parser.ParsedNote;
import com.example.actiontrack.repository.ActionItemRepository.Fields;
import com.example.actiontrack.repository.ActionItemRepository.ItemRow;
import com.example.actiontrack.repository.IngestReportRepository.Counts;
import com.example.actiontrack.repository.IngestReportRepository.Entry;
import com.example.actiontrack.repository.MentionRepository.Change;
import com.example.actiontrack.repository.MentionRepository.MentionData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** T-23, T-24, T-25: repositories against a temp SQLite file (spec §3). */
class PersistenceRepositoriesTest {

  private static final Instant NOW = Instant.parse("2026-10-15T09:00:00Z");
  private static final Instant LATER = Instant.parse("2026-10-16T09:00:00Z");

  @TempDir Path tmp;

  private Database db;
  private PersonRepository persons;
  private MeetingNoteRepository notes;
  private ActionItemRepository items;
  private MentionRepository mentions;
  private IngestReportRepository reports;

  @BeforeEach
  void open() {
    db = DatabaseProvider.open(tmp.resolve("repo.db"));
    persons = new PersonRepository(db.jdbc());
    notes = new MeetingNoteRepository(db.jdbc());
    items = new ActionItemRepository(db.jdbc());
    mentions = new MentionRepository(db.jdbc());
    reports = new IngestReportRepository(db.jdbc());
  }

  @AfterEach
  void close() {
    db.close();
  }

  // ---- T-23: person ----

  @Test
  void personUpsertByNameKeyReturnsTheSameId() {
    long first = persons.upsert("Priya Nair", NOW);
    long again = persons.upsert("priya  NAIR ", LATER);
    long other = persons.upsert("Priya Shah", NOW);

    assertThat(again).isEqualTo(first);
    assertThat(other).isNotEqualTo(first);
    assertThat(persons.all()).hasSize(2);
    assertThat(persons.fullName(first)).contains("Priya Nair");
  }

  @Test
  void personFirstAndLastNameAreDerived() {
    long priya = persons.upsert("Priya Nair", NOW);
    long single = persons.upsert("Cher", NOW);
    long three = persons.upsert("Anna Maria Lopez", NOW);

    assertThat(nameParts(priya)).containsExactly("Priya", "Nair", "priya nair");
    assertThat(nameParts(single)).containsExactly("Cher", null, "cher");
    assertThat(nameParts(three)).containsExactly("Anna", "Lopez", "anna maria lopez");
  }

  private List<String> nameParts(long id) {
    return db.jdbc()
        .sql("SELECT first_name, last_name, name_key FROM person WHERE id = ?")
        .param(id)
        .query(
            (rs, n) -> java.util.Arrays.asList(rs.getString(1), rs.getString(2), rs.getString(3)))
        .single();
  }

  // ---- T-23: meeting note ----

  @Test
  void meetingNoteUpsertByRealPath() throws Exception {
    Path file = noteFile("x.md");
    ParsedNote note = note(file, "First title", List.of());

    long id = notes.upsert(note, NOW);
    long again = notes.upsert(note(file, "Second title", List.of()), LATER);

    assertThat(again).isEqualTo(id);
    assertThat(notes.count()).isEqualTo(1);
    Map<String, Object> row =
        db.jdbc().sql("SELECT * FROM meeting_note WHERE id = ?").param(id).query().singleRow();
    assertThat(row.get("path")).isEqualTo(file.toRealPath().toString());
    assertThat(row.get("title")).isEqualTo("Second title");
    assertThat(row.get("first_ingested_at")).isEqualTo(NOW.toString());
    assertThat(row.get("last_ingested_at")).isEqualTo(LATER.toString());
  }

  @Test
  void meetingNoteDifferentSpellingsOfOnePathGiveOneRow() throws Exception {
    Path file = noteFile("x.md");
    Path dotted = tmp.resolve("./notes/x.md");
    Path roundabout = tmp.resolve("notes/../notes/./x.md");

    long a = notes.upsert(note(file, "t", List.of()), NOW);
    long b = notes.upsert(note(dotted, "t", List.of()), NOW);
    long c = notes.upsert(note(roundabout, "t", List.of()), NOW);

    assertThat(List.of(b, c)).containsOnly(a);
    assertThat(notes.count()).isEqualTo(1);
  }

  @Test
  void meetingNoteAttendeesAreReplacedInPositionOrder() throws Exception {
    long noteId = notes.upsert(note(noteFile("x.md"), "t", List.of()), NOW);
    long sam = persons.upsert("Sam Okafor", NOW);
    long anita = persons.upsert("Anita Desai", NOW);
    long rahul = persons.upsert("Rahul Mehta", NOW);

    notes.replaceAttendees(noteId, List.of(rahul, sam, anita));
    assertThat(notes.attendees(noteId)).containsExactly(rahul, sam, anita);

    notes.replaceAttendees(noteId, List.of(anita, sam));
    assertThat(notes.attendees(noteId)).containsExactly(anita, sam);
  }

  // ---- T-24: action item ----

  @Test
  void itemInsertReturnsIncreasingIds() {
    long a = insertItem("P:1", "task a");
    long b = insertItem("P:1", "task b");
    long c = insertItem("G", "task a");

    assertThat(b).isGreaterThan(a);
    assertThat(c).isGreaterThan(b);
    assertThat(items.count()).isEqualTo(3);
  }

  @Test
  void itemFindByOwnerKeyAndTaskKey() {
    long id = insertItem("N", "book venue");

    assertThat(items.find("N", "book venue")).map(ItemRow::id).contains(id);
    assertThat(items.find("G", "book venue")).isEmpty();
    assertThat(items.find("N", "book the venue")).isEmpty();
  }

  @Test
  void itemUpdateProjectedFields() {
    long person = persons.upsert("Sam Okafor", NOW);
    long id =
        items.insert(
            "RESOLVED",
            Optional.of(person),
            "P:" + person,
            "share vpn guide",
            new Fields(
                "share the VPN guide",
                Optional.of("Sam"),
                Optional.empty(),
                Optional.empty(),
                "OPEN",
                Optional.empty()),
            NOW);
    Fields done =
        new Fields(
            "share the VPN guide",
            Optional.of("Sam"),
            Optional.of(LocalDate.of(2026, 10, 2)),
            Optional.empty(),
            "DONE",
            Optional.of("NOTE"));

    assertThat(items.updateFields(id, done, LATER)).isTrue();
    assertThat(items.updateFields(id, done, LATER)).as("unchanged fields").isFalse();

    ItemRow row = items.findById(id).orElseThrow();
    assertThat(row.status()).isEqualTo("DONE");
    assertThat(row.doneSource()).contains("NOTE");
    assertThat(row.dueDate()).contains(LocalDate.of(2026, 10, 2));
    assertThat(row.ownerPersonId()).contains(person);
    assertThat(row.ownerRaw()).contains("Sam");
  }

  @Test
  void itemCandidatesAreStoredAndRead() {
    long nair = persons.upsert("Priya Nair", NOW);
    long shah = persons.upsert("Priya Shah", NOW);
    long id =
        items.insert(
            "AMBIGUOUS",
            Optional.empty(),
            "A:priya:" + nair + "," + shah,
            "own hiring plan",
            fields("own the hiring plan"),
            NOW);

    items.replaceCandidates(id, List.of(shah, nair));
    assertThat(items.candidates(id)).containsExactlyInAnyOrder(nair, shah);

    items.replaceCandidates(id, List.of(nair));
    assertThat(items.candidates(id)).containsExactly(nair);
  }

  // ---- T-24: mention ----

  @Test
  void mentionUpsertOnNoteLineAndItem() throws Exception {
    long noteId = notes.upsert(note(noteFile("x.md"), "t", List.of()), NOW);
    long item = insertItem("N", "book venue");
    MentionData m = mention(item, noteId, 6, false, Optional.empty());

    assertThat(mentions.upsert(m, NOW)).isEqualTo(Change.INSERTED);
    assertThat(mentions.upsert(m, LATER)).isEqualTo(Change.UNCHANGED);
    assertThat(mentions.count()).isEqualTo(1);
    assertThat(mentions.forItem(item).getFirst().firstSeenAt()).isEqualTo(NOW);
  }

  @Test
  void mentionChangedCheckedOrDueReportsChanged() throws Exception {
    long noteId = notes.upsert(note(noteFile("x.md"), "t", List.of()), NOW);
    long item = insertItem("N", "book venue");
    mentions.upsert(mention(item, noteId, 6, false, Optional.empty()), NOW);

    assertThat(mentions.upsert(mention(item, noteId, 6, true, Optional.empty()), LATER))
        .isEqualTo(Change.CHANGED);
    assertThat(
            mentions.upsert(
                mention(item, noteId, 6, true, Optional.of(LocalDate.of(2026, 10, 9))), LATER))
        .isEqualTo(Change.CHANGED);
    assertThat(
            mentions.upsert(
                mention(item, noteId, 6, true, Optional.of(LocalDate.of(2026, 10, 9))), LATER))
        .isEqualTo(Change.UNCHANGED);
    assertThat(mentions.count()).isEqualTo(1);
    assertThat(mentions.forItem(item).getFirst().checked()).isTrue();
  }

  @Test
  void mentionsAreNeverDeleted() throws Exception {
    long noteId = notes.upsert(note(noteFile("x.md"), "t", List.of()), NOW);
    long oldItem = insertItem("N", "book venue");
    long newItem = insertItem("N", "order laptops");
    mentions.upsert(mention(oldItem, noteId, 6, false, Optional.empty()), NOW);

    // the same line now names an unrelated task (EC-23, D-7)
    mentions.upsert(mention(newItem, noteId, 6, false, Optional.empty()), LATER);
    notes.upsert(note(noteFile("x.md"), "t2", List.of()), LATER);

    assertThat(mentions.count()).isEqualTo(2);
    assertThat(mentions.forItem(oldItem)).hasSize(1);
    assertThat(mentions.forItem(newItem)).hasSize(1);
  }

  @Test
  void mentionOneLineMayHoldTwoItems() throws Exception {
    long noteId = notes.upsert(note(noteFile("x.md"), "t", List.of()), NOW);
    long anita = insertItem("P:1", "agree on component api");
    long rahul = insertItem("P:2", "agree on component api");

    assertThat(mentions.upsert(mention(anita, noteId, 12, false, Optional.empty()), NOW))
        .isEqualTo(Change.INSERTED);
    assertThat(mentions.upsert(mention(rahul, noteId, 12, false, Optional.empty()), NOW))
        .isEqualTo(Change.INSERTED);
    assertThat(mentions.count()).isEqualTo(2);
  }

  // ---- T-25: ingest report ----

  @Test
  void reportWithCountsAndOrderedEntriesRoundTrips() {
    long item = insertItem("A:priya:1,2", "own hiring plan");
    List<Entry> entries =
        List.of(
            new Entry(
                "SKIPPED",
                "NOT_TEXT",
                "scratch.md",
                Optional.empty(),
                Optional.empty(),
                "not readable text"),
            new Entry(
                "WARNING",
                "AMBIGUOUS_OWNER",
                "2026-09-30-q4-offsite.md",
                Optional.of(16),
                Optional.of(item),
                "ambiguous owner \"Priya\""),
            new Entry(
                "WARNING",
                "MISSING_ATTENDEES",
                "2026-09-23-standup.md",
                Optional.empty(),
                Optional.empty(),
                "missing attendees"),
            new Entry(
                "IGNORED",
                "NOT_MARKDOWN",
                "2026-09-19-offsite-draft.txt",
                Optional.empty(),
                Optional.empty(),
                "not a .md file"));
    Counts counts = new Counts(35, 32, 3, 1, 95, 0, 0);

    long id = reports.save(NOW, LATER, "/notes", counts, entries);

    assertThat(reports.entries(id)).containsExactlyElementsOf(entries);
    Map<String, Object> row =
        db.jdbc().sql("SELECT * FROM ingest_report WHERE id = ?").param(id).query().singleRow();
    assertThat(row)
        .containsEntry("folder", "/notes")
        .containsEntry("started_at", NOW.toString())
        .containsEntry("finished_at", LATER.toString())
        .containsEntry("md_files_read", 35)
        .containsEntry("notes_ingested", 32)
        .containsEntry("notes_skipped", 3)
        .containsEntry("files_ignored", 1)
        .containsEntry("items_created", 95)
        .containsEntry("items_updated", 0)
        .containsEntry("items_marked_done", 0);
  }

  @Test
  void reportEntryCodesOutsideTheSpecAreRejected() {
    Counts counts = new Counts(0, 0, 0, 0, 0, 0, 0);

    for (Entry bad :
        List.of(
            entry("SKIPPED", "BROKEN"),
            entry("WARNING", "EMPTY"),
            entry("IGNORED", "UNKNOWN_OWNER"),
            entry("NOTE", "EMPTY"))) {
      assertThatThrownBy(() -> reports.save(NOW, NOW, "/f", counts, List.of(bad)))
          .as(bad.kind() + "/" + bad.code())
          .isInstanceOf(IllegalArgumentException.class);
    }
    Integer saved =
        db.jdbc().sql("SELECT count(*) FROM ingest_report").query(Integer.class).single();
    assertThat(saved).isZero();
  }

  private static Entry entry(String kind, String code) {
    return new Entry(kind, code, "a.md", Optional.empty(), Optional.empty(), "x");
  }

  // ---- helpers ----

  private Path noteFile(String name) throws Exception {
    Path dir = Files.createDirectories(tmp.resolve("notes"));
    Path file = dir.resolve(name);
    if (!Files.exists(file)) {
      Files.writeString(file, "# Meeting: x\nDate: 2026-10-01\n");
    }
    return file;
  }

  private static ParsedNote note(Path path, String title, List<String> attendees) {
    return new ParsedNote(
        path,
        path.getFileName().toString(),
        "0".repeat(64),
        title,
        LocalDate.of(2026, 10, 1),
        DateSource.DATE_LINE,
        false,
        Optional.empty(),
        Optional.of(2),
        attendees,
        List.of());
  }

  private static Fields fields(String taskText) {
    return new Fields(
        taskText, Optional.empty(), Optional.empty(), Optional.empty(), "OPEN", Optional.empty());
  }

  private long insertItem(String ownerKey, String taskKey) {
    String state =
        switch (ownerKey.charAt(0)) {
          case 'G' -> "GROUP";
          case 'A' -> "AMBIGUOUS";
          default -> "NONE";
        };
    return items.insert(state, Optional.empty(), ownerKey, taskKey, fields(taskKey), NOW);
  }

  private static MentionData mention(
      long item, long noteId, int line, boolean checked, Optional<LocalDate> due) {
    return new MentionData(
        item,
        noteId,
        line,
        "CHECKBOX",
        "- [" + (checked ? "x" : " ") + "] book the venue",
        "book the venue",
        checked,
        due,
        Optional.empty());
  }
}
