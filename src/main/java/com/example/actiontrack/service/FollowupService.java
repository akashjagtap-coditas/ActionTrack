package com.example.actiontrack.service;

import com.example.actiontrack.mail.Draft;
import com.example.actiontrack.mail.DraftComposer;
import com.example.actiontrack.mail.DraftComposer.DraftItem;
import com.example.actiontrack.mail.DraftRef;
import com.example.actiontrack.mail.MailDraftPort;
import com.example.actiontrack.repository.ActionItemRepository;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.resolver.PeopleDirectory;
import com.example.actiontrack.resolver.PeopleDirectory.Lookup;
import com.example.actiontrack.resolver.PeopleDirectory.Person;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** {@code followup <owner>} (FR-4, spec §9.1). Writes a draft file; never delivers mail. */
@Service
public class FollowupService {

  /** Command input. */
  public record Request(
      String owner, Optional<LocalDate> today, Optional<Path> db, Optional<Path> people) {}

  private final Workspace workspace;
  private final TodayProvider todayProvider;
  private final MailDraftPort drafts;
  private final DraftComposer composer = new DraftComposer();

  public FollowupService(Workspace workspace, TodayProvider todayProvider, MailDraftPort drafts) {
    this.workspace = workspace;
    this.todayProvider = todayProvider;
    this.drafts = drafts;
  }

  public FollowupResult followup(Request request) {
    PeopleDirectory people = workspace.requirePeople(request.people());
    String where = workspace.display(people.source());
    Person person =
        switch (people.lookup(request.owner())) {
          case Lookup.Found f -> f.person();
          case Lookup.Ambiguous a ->
              throw new NotFoundException(
                  "'"
                      + request.owner()
                      + "' matches more than one person: "
                      + names(a.candidates())
                      + ". Use the full name.");
          case Lookup.NotFound nf when nf.candidates().size() > 1 ->
              throw new NotFoundException(
                  "'"
                      + request.owner()
                      + "' matches more than one person: "
                      + names(nf.candidates())
                      + ". Use the full name.");
          case Lookup.NotFound nf when nf.candidates().size() == 1 ->
              throw new NotFoundException(
                  "no person named '"
                      + request.owner()
                      + "' in "
                      + where
                      + ". Did you mean: "
                      + nf.candidates().get(0).fullName()
                      + "?");
          case Lookup.NotFound nf ->
              throw new NotFoundException(
                  "no person named '"
                      + request.owner()
                      + "' in "
                      + where
                      + ". Use a full name or alias from that file.");
        };

    LocalDate today = todayProvider.today(request.today());
    try (Database db = workspace.openDatabase(request.db())) {
      List<ItemView> items =
          ItemQueryService.views(db, today).stream()
              .filter(v -> v.ownerState().equals("RESOLVED"))
              .filter(v ->
                  v.ownerName()
                      .map(n ->
                          PeopleDirectory.key(n).equals(PeopleDirectory.key(person.fullName())))
                      .orElse(false))
              .filter(v -> !v.status().equals("done"))
              .sorted(ItemQueryService.ORDER)
              .toList();
      if (items.isEmpty()) {
        return new FollowupResult(person.fullName(), Optional.empty(), Optional.empty(), List.of());
      }
      String email =
          person
              .email()
              .orElseThrow(() ->
                  new NotFoundException(
                      person.fullName()
                          + " has open items but no email in "
                          + where
                          + ". Add an email and run followup again."));

      Draft draft =
          composer.compose(
              person.fullName(),
              email,
              people.sender(),
              items.stream()
                  .map(v ->
                      new DraftItem(v.id(), v.task(), v.due(), v.sourceTitle(), v.sourceDate()))
                  .toList(),
              today);
      DraftRef ref = drafts.save(draft);
      List<Long> ids = items.stream().map(ItemView::id).toList();
      db.tx()
          .executeWithoutResult(
              s -> new ActionItemRepository(db.jdbc()).setLastFollowup(ids, today));
      String text = "To: " + draft.to() + "\nSubject: " + draft.subject() + "\n\n" + draft.body();
      return new FollowupResult(person.fullName(), Optional.of(ref.path()), Optional.of(text), ids);
    }
  }

  private static String names(List<Person> people) {
    return people.stream().map(Person::fullName).sorted().collect(Collectors.joining(", "));
  }
}
