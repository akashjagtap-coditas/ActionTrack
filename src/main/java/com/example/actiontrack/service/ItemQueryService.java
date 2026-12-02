package com.example.actiontrack.service;

import com.example.actiontrack.dedup.MentionView;
import com.example.actiontrack.repository.ActionItemRepository;
import com.example.actiontrack.repository.ActionItemRepository.ItemRow;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.MentionRepository;
import com.example.actiontrack.repository.PersonRepository;
import com.example.actiontrack.resolver.PeopleDirectory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;

/** {@code list} (FR-2, spec §8): filters combine with AND; sort by due (none last), then id. */
@Service
public class ItemQueryService {

  public static final Comparator<ItemView> ORDER =
      Comparator.comparing((ItemView v) -> v.due().isEmpty())
          .thenComparing(v -> v.due().orElse(LocalDate.MAX))
          .thenComparingLong(ItemView::id);

  private final Workspace workspace;
  private final TodayProvider todayProvider;

  public ItemQueryService(Workspace workspace, TodayProvider todayProvider) {
    this.workspace = workspace;
    this.todayProvider = todayProvider;
  }

  public List<ItemView> list(ListQuery q) {
    LocalDate today = todayProvider.today(q.today());
    PeopleDirectory people = workspace.peopleOrEmpty(q.people());
    try (Database db = workspace.openDatabase(q.db())) {
      List<ItemView> all = views(db, today);
      Predicate<ItemView> filter = statusFilter(q);
      if (q.owner().isPresent()) {
        filter = filter.and(ownerFilter(q.owner().get(), people, db));
      }
      if (q.dueBefore().isPresent()) {
        LocalDate before = q.dueBefore().get();
        filter = filter.and(v -> v.due().isPresent() && v.due().get().isBefore(before));
      }
      return all.stream().filter(filter).sorted(ORDER).toList();
    }
  }

  /** All items as views for the given today, unsorted. */
  public static List<ItemView> views(Database db, LocalDate today) {
    ActionItemRepository items = new ActionItemRepository(db.jdbc());
    MentionRepository mentions = new MentionRepository(db.jdbc());
    Map<Long, String> persons = new PersonRepository(db.jdbc()).all();
    Map<String, String> titles = new java.util.HashMap<>();
    db.jdbc()
        .sql("SELECT file_name, title FROM meeting_note")
        .query((rs, n) -> Map.entry(rs.getString(1), rs.getString(2)))
        .list()
        .forEach(e -> titles.put(e.getKey(), e.getValue()));

    List<ItemView> views = new ArrayList<>();
    for (ItemRow row : items.all()) {
      List<MentionView> ms = mentions.forItem(row.id());
      MentionView latest = ms.get(ms.size() - 1);
      String status;
      if (row.isDone()) {
        status = "done";
      } else if (row.dueDate().isPresent() && row.dueDate().get().isBefore(today)) {
        status = "overdue";
      } else {
        status = "open";
      }
      views.add(
          new ItemView(
              row.id(),
              status,
              row.ownerState(),
              row.ownerPersonId().map(persons::get),
              row.ownerRaw(),
              items.candidates(row.id()).stream().map(persons::get).sorted().toList(),
              row.dueDate(),
              row.dueRaw(),
              row.taskText(),
              latest.fileName(),
              titles.getOrDefault(latest.fileName(), latest.fileName()),
              latest.meetingDate(),
              row.manualDoneAt().isPresent(),
              row.lastFollowupOn(),
              ms.stream()
                  .map(m ->
                      new ItemView.Mention(m.fileName(), m.meetingDate(), m.lineNo(), m.checked()))
                  .toList()));
    }
    return views;
  }

  private static Predicate<ItemView> statusFilter(ListQuery q) {
    if (q.all()) {
      return v -> true;
    }
    String status = q.status().orElse("open").toLowerCase(Locale.ROOT);
    return switch (status) {
      case "open" -> v -> !v.status().equals("done");
      case "done" -> v -> v.status().equals("done");
      case "overdue" -> v -> v.status().equals("overdue");
      default ->
          throw new UsageException(
              "'" + status + "' is not a valid status; use open, done or overdue.");
    };
  }

  private static Predicate<ItemView> ownerFilter(
      String owner, PeopleDirectory people, Database db) {
    String key = owner.strip().toLowerCase(Locale.ROOT);
    if (key.equals("none")) {
      return v -> v.ownerState().equals("NONE") || v.ownerState().equals("GROUP");
    }
    if (key.equals("ambiguous")) {
      return v -> v.ownerState().equals("AMBIGUOUS");
    }
    Optional<String> fullName = Optional.empty();
    if (people.lookup(owner) instanceof PeopleDirectory.Lookup.Found f) {
      fullName = Optional.of(f.person().fullName());
    } else {
      fullName =
          new PersonRepository(db.jdbc())
              .findId(owner)
              .flatMap(id -> new PersonRepository(db.jdbc()).fullName(id));
    }
    if (fullName.isEmpty()) {
      return v -> false;
    }
    String name = fullName.get();
    return v -> v.ownerState().equals("RESOLVED") && v.ownerName().map(name::equals).orElse(false);
  }
}
