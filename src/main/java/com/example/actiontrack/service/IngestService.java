package com.example.actiontrack.service;

import com.example.actiontrack.dedup.DedupKey;
import com.example.actiontrack.dedup.ItemProjector;
import com.example.actiontrack.dedup.MentionView;
import com.example.actiontrack.dedup.Projection;
import com.example.actiontrack.dedup.TaskNormalizer;
import com.example.actiontrack.parser.NoteReadResult;
import com.example.actiontrack.parser.NoteReader;
import com.example.actiontrack.parser.OwnerPhrase;
import com.example.actiontrack.parser.OwnerPhrase.PersonName;
import com.example.actiontrack.parser.ParsedNote;
import com.example.actiontrack.parser.SkipReason;
import com.example.actiontrack.repository.ActionItemRepository;
import com.example.actiontrack.repository.ActionItemRepository.Fields;
import com.example.actiontrack.repository.ActionItemRepository.ItemRow;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.IngestReportRepository;
import com.example.actiontrack.repository.MeetingNoteRepository;
import com.example.actiontrack.repository.MentionRepository;
import com.example.actiontrack.repository.MentionRepository.Change;
import com.example.actiontrack.repository.MentionRepository.MentionData;
import com.example.actiontrack.repository.PersonRepository;
import com.example.actiontrack.resolver.DueDateResolver;
import com.example.actiontrack.resolver.DueResolution;
import com.example.actiontrack.resolver.IdentityResolver;
import com.example.actiontrack.resolver.OwnerResolution;
import com.example.actiontrack.resolver.PeopleDirectory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** {@code ingest <folder>} (FR-1, spec §7.3). A single note can never fail the run (NFR-5). */
@Service
public class IngestService {

  private static final Logger LOG = LoggerFactory.getLogger(IngestService.class);

  /** Command input. */
  public record Request(Path folder, Optional<Path> db, Optional<Path> people) {}

  private final Workspace workspace;
  private final Clock clock;
  private final NoteReader reader;
  private final IdentityResolver identity = new IdentityResolver();
  private final DueDateResolver dueResolver = new DueDateResolver();
  private final ItemProjector projector = new ItemProjector();

  @org.springframework.beans.factory.annotation.Autowired
  public IngestService(Workspace workspace, Clock clock) {
    this(workspace, clock, new NoteReader());
  }

  public IngestService(Workspace workspace, Clock clock, NoteReader reader) {
    this.workspace = workspace;
    this.clock = clock;
    this.reader = reader;
  }

  public IngestReport ingest(Request request) {
    Instant started = clock.instant();
    Path folder = workspace.paths().resolve(request.folder());
    if (!Files.isDirectory(folder)) {
      throw new UsageException(
          "folder '" + request.folder() + "' does not exist or is not a directory.");
    }
    List<Path> children;
    try (Stream<Path> s = Files.list(folder)) {
      children = s.sorted(Comparator.comparing(p -> p.getFileName().toString())).toList();
    } catch (IOException e) {
      throw new UsageException("folder '" + request.folder() + "' cannot be listed.");
    }

    PeopleDirectory people = workspace.peopleOrEmpty(request.people());

    List<IngestReport.Entry> skipped = new ArrayList<>();
    List<IngestReport.Entry> ignored = new ArrayList<>();
    List<IngestReport.Entry> warnings = new ArrayList<>();
    List<ParsedNote> notes = new ArrayList<>();
    int mdRead = 0;

    for (Path child : children) {
      String name = child.getFileName().toString();
      if (Files.isDirectory(child)) {
        ignored.add(entry("DIRECTORY", name, null, null, "directory"));
        continue;
      }
      if (!name.toLowerCase(Locale.ROOT).endsWith(".md")) {
        ignored.add(entry("NOT_MARKDOWN", name, null, null, "not a .md file"));
        continue;
      }
      mdRead++;
      NoteReadResult result;
      try {
        result = reader.read(child);
      } catch (RuntimeException e) {
        LOG.debug("parse error in {}", name, e);
        result = NoteReadResult.Malformed.of(SkipReason.PARSE_ERROR);
      }
      LOG.debug("{} -> {}", name, result.getClass().getSimpleName());
      switch (result) {
        case NoteReadResult.Parsed p -> notes.add(p.note());
        case NoteReadResult.Malformed m ->
            skipped.add(entry(m.reason().name(), name, null, null, m.message()));
        case NoteReadResult.Text t ->
            skipped.add(entry("PARSE_ERROR", name, null, null, SkipReason.PARSE_ERROR.message()));
      }
    }
    notes.sort(Comparator.comparing(ParsedNote::meetingDate).thenComparing(ParsedNote::fileName));

    Run run = new Run();
    Path dbPath = workspace.dbPath(request.db());
    try (Database db = workspace.openDatabase(request.db())) {
      Repos repos = new Repos(db);
      for (ParsedNote note : notes) {
        db.tx().executeWithoutResult(status -> ingestNote(note, people, repos, run, warnings));
      }
      warnings.sort(
          Comparator.comparing(IngestReport.Entry::fileName)
              .thenComparing(e -> e.lineNo().orElse(0)));

      IngestReport report =
          new IngestReport(
              asTyped(request.folder()),
              workspace.display(dbPath),
              mdRead,
              notes.size(),
              skipped.size(),
              run.created.size(),
              run.updated.size(),
              run.markedDone.size(),
              skipped,
              warnings,
              ignored);
      List<IngestReportRepository.Entry> entries = new ArrayList<>();
      skipped.forEach(e -> entries.add(toRepo("SKIPPED", e)));
      warnings.forEach(e -> entries.add(toRepo("WARNING", e)));
      ignored.forEach(e -> entries.add(toRepo("IGNORED", e)));
      repos.reports.save(
          started,
          clock.instant(),
          folder.toString(),
          new IngestReportRepository.Counts(
              mdRead,
              notes.size(),
              skipped.size(),
              ignored.size(),
              run.created.size(),
              run.updated.size(),
              run.markedDone.size()),
          entries);
      return report;
    }
  }

  private void ingestNote(
      ParsedNote note,
      PeopleDirectory people,
      Repos repos,
      Run run,
      List<IngestReport.Entry> warnings) {
    Instant now = clock.instant();
    long noteId = repos.notes.upsert(note, now);
    List<Long> attendeeIds = new ArrayList<>();
    for (String a : note.attendees()) {
      attendeeIds.add(repos.persons.upsert(a, now));
    }
    repos.notes.replaceAttendees(noteId, attendeeIds);

    if (note.attendees().isEmpty()) {
      warnings.add(entry("MISSING_ATTENDEES", note.fileName(), null, null, "missing attendees"));
    }
    if (note.dateFallback()) {
      String msg =
          note.rawDateValue()
                  .map(v -> "meeting date \"" + v + "\" not understood; used ")
                  .orElse("no meeting date line; used ")
              + note.meetingDate()
              + " from the file name";
      warnings.add(
          entry("DATE_FALLBACK", note.fileName(), note.dateLineNo().orElse(null), null, msg));
    }

    for (ParsedNote.Item item : note.items()) {
      Optional<DueResolution> due = resolveDue(item, note.meetingDate());
      Optional<LocalDate> dueDate =
          due.filter(d -> d instanceof DueResolution.Resolved)
              .map(d -> ((DueResolution.Resolved) d).date());
      Optional<String> dueRaw =
          due.filter(d -> d instanceof DueResolution.Unresolvable)
              .map(d -> ((DueResolution.Unresolvable) d).raw());

      for (Owner owner : owners(item.owner(), note.attendees(), people)) {
        long itemId =
            storeItem(note, noteId, item, owner, dueDate, dueRaw, now, repos, run, warnings);
        if (dueRaw.isPresent()) {
          warnings.add(
              entry(
                  "UNRESOLVED_DUE",
                  note.fileName(),
                  item.lineNo(),
                  itemId,
                  "due date \""
                      + dueRaw.get()
                      + "\" could not be resolved (item #"
                      + itemId
                      + ")"));
        }
      }
    }
  }

  private Optional<DueResolution> resolveDue(ParsedNote.Item item, LocalDate meeting) {
    if (item.due().isEmpty()) {
      return Optional.empty();
    }
    if (item.dueFromCell()) {
      return dueResolver.resolveCell(item.due().get(), meeting);
    }
    return Optional.of(dueResolver.resolve(item.due().get(), meeting));
  }

  /** One owner of an item: its state, raw text, resolution and the name it was written as. */
  private record Owner(
      OwnerResolution resolution, Optional<String> raw, Optional<PersonName> name) {}

  private List<Owner> owners(
      Optional<OwnerPhrase> phrase, List<String> attendees, PeopleDirectory people) {
    if (phrase.isEmpty() || phrase.get().keyword().isPresent()) {
      return List.of(
          new Owner(
              identity.resolveKeyword(phrase), phrase.map(OwnerPhrase::raw), Optional.empty()));
    }
    List<Owner> owners = new ArrayList<>();
    for (PersonName p : phrase.get().persons()) {
      owners.add(
          new Owner(identity.resolve(p, attendees, people), Optional.of(p.raw()), Optional.of(p)));
    }
    return owners;
  }

  private long storeItem(
      ParsedNote note,
      long noteId,
      ParsedNote.Item item,
      Owner owner,
      Optional<LocalDate> dueDate,
      Optional<String> dueRaw,
      Instant now,
      Repos repos,
      Run run,
      List<IngestReport.Entry> warnings) {
    String state;
    Optional<Long> personId = Optional.empty();
    String ownerKey;
    List<Long> candidates = List.of();
    switch (owner.resolution()) {
      case OwnerResolution.Resolved r -> {
        state = "RESOLVED";
        personId = Optional.of(repos.persons.upsert(r.fullName(), now));
        ownerKey = DedupKey.resolved(personId.get());
      }
      case OwnerResolution.Ambiguous a -> {
        state = "AMBIGUOUS";
        List<Long> ids = new ArrayList<>();
        for (String c : a.candidates()) {
          ids.add(repos.persons.upsert(c, now));
        }
        candidates = ids;
        PersonName n = owner.name().orElseThrow();
        ownerKey = DedupKey.ambiguous(n.first(), n.initial().or(n::surname), ids);
      }
      case OwnerResolution.Group g -> {
        state = "GROUP";
        ownerKey = DedupKey.GROUP;
      }
      case OwnerResolution.None none -> {
        state = "NONE";
        ownerKey = DedupKey.NONE;
      }
    }

    String taskKey = TaskNormalizer.key(item.task());
    Optional<ItemRow> existing = repos.items.find(ownerKey, taskKey);
    long itemId;
    if (existing.isEmpty()) {
      Fields fields =
          new Fields(
              item.task(),
              owner.raw(),
              dueDate,
              dueRaw,
              item.checked() ? "DONE" : "OPEN",
              item.checked() ? Optional.of("NOTE") : Optional.empty());
      itemId = repos.items.insert(state, personId, ownerKey, taskKey, fields, now);
      run.created.add(itemId);
    } else {
      itemId = existing.get().id();
      run.statusBefore.putIfAbsent(itemId, existing.get().status());
    }
    if (!candidates.isEmpty()) {
      repos.items.replaceCandidates(itemId, candidates);
    }

    Change change =
        repos.mentions.upsert(
            new MentionData(
                itemId,
                noteId,
                item.lineNo(),
                item.kind().name(),
                item.rawLine(),
                item.task(),
                item.checked(),
                dueDate,
                dueRaw),
            now);

    ItemRow row = repos.items.findById(itemId).orElseThrow();
    List<MentionView> mentions = repos.mentions.forItem(itemId);
    Projection p = projector.project(mentions, row.manualDoneAt());
    boolean fieldsChanged =
        repos.items.updateFields(
            itemId,
            new Fields(
                p.taskText(),
                p.ownerRaw(),
                p.dueDate(),
                p.dueRaw(),
                p.done() ? "DONE" : "OPEN",
                p.doneSource()),
            now);

    if (!run.created.contains(itemId) && (change != Change.UNCHANGED || fieldsChanged)) {
      run.updated.add(itemId);
    }
    if (!run.created.contains(itemId) && p.done() && "OPEN".equals(run.statusBefore.get(itemId))) {
      run.markedDone.add(itemId);
    }

    switch (owner.resolution()) {
      case OwnerResolution.Ambiguous a when !a.candidates().isEmpty() ->
          warnings.add(
              entry(
                  "AMBIGUOUS_OWNER",
                  note.fileName(),
                  item.lineNo(),
                  itemId,
                  "ambiguous owner \""
                      + owner.raw().orElse("")
                      + "\": "
                      + String.join(", ", a.candidates())
                      + " (item #"
                      + itemId
                      + ")"));
      case OwnerResolution.Ambiguous a ->
          warnings.add(
              entry(
                  "UNKNOWN_OWNER",
                  note.fileName(),
                  item.lineNo(),
                  itemId,
                  "unknown owner \""
                      + owner.raw().orElse("")
                      + "\": not an attendee and not in the people config (item #"
                      + itemId
                      + ")"));
      default -> {
        // resolved, group and none owners need no warning
      }
    }

    for (MentionView conflict : p.manualConflicts()) {
      if (conflict.fileName().equals(note.fileName()) && conflict.lineNo() == item.lineNo()) {
        warnings.add(
            entry(
                "STATUS_CONFLICT",
                note.fileName(),
                item.lineNo(),
                itemId,
                "item #" + itemId + " was marked done manually but is open here; it stays done"));
      }
    }
    if (p.reopenedBy().isPresent()
        && p.reopenedBy().get().fileName().equals(note.fileName())
        && p.reopenedBy().get().lineNo() == item.lineNo()) {
      warnings.add(
          entry(
              "STATUS_CONFLICT",
              note.fileName(),
              item.lineNo(),
              itemId,
              "item #"
                  + itemId
                  + " was done and is reopened by "
                  + p.reopenedBy().get().location()));
    }
    return itemId;
  }

  private static IngestReport.Entry entry(
      String code, String fileName, Integer lineNo, Long itemId, String message) {
    return new IngestReport.Entry(
        code, fileName, Optional.ofNullable(lineNo), Optional.ofNullable(itemId), message);
  }

  private static IngestReportRepository.Entry toRepo(String kind, IngestReport.Entry e) {
    return new IngestReportRepository.Entry(
        kind, e.code(), e.fileName(), e.lineNo(), e.itemId(), e.message());
  }

  /** The folder as the user typed it, with one trailing separator (spec §10.2 example). */
  private static String asTyped(Path folder) {
    String s = folder.toString();
    return s.endsWith("/") || s.endsWith("\\") ? s : s + "/";
  }

  private static final class Run {
    final Set<Long> created = new HashSet<>();
    final Set<Long> updated = new HashSet<>();
    final Set<Long> markedDone = new HashSet<>();
    final Map<Long, String> statusBefore = new HashMap<>();
  }

  private static final class Repos {
    final PersonRepository persons;
    final MeetingNoteRepository notes;
    final ActionItemRepository items;
    final MentionRepository mentions;
    final IngestReportRepository reports;

    Repos(Database db) {
      persons = new PersonRepository(db.jdbc());
      notes = new MeetingNoteRepository(db.jdbc());
      items = new ActionItemRepository(db.jdbc());
      mentions = new MentionRepository(db.jdbc());
      reports = new IngestReportRepository(db.jdbc());
    }
  }

  static String joinIds(Set<Long> ids) {
    return ids.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
  }
}
