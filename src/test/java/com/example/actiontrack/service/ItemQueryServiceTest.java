package com.example.actiontrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.actiontrack.config.AppPaths;
import com.example.actiontrack.repository.ActionItemRepository;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import com.example.actiontrack.support.M6SampleDb;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** T-32: FR-2.1–FR-2.8, FR-2.10, EC-12, spec §6.3 ({@code --owner}), §8. */
class ItemQueryServiceTest {

  static final LocalDate TODAY = LocalDate.parse("2026-10-15");

  @TempDir Path dir;

  Path sampleDb;
  ItemQueryService service;

  @BeforeEach
  void setUp() {
    service =
        new ItemQueryService(
            new Workspace(new AppPaths(dir.toString())), new TodayProvider(M6SampleDb.CLOCK));
  }

  private Path sample() {
    if (sampleDb == null) {
      sampleDb = M6SampleDb.copyTo(dir.resolve("sample"));
    }
    return sampleDb;
  }

  private static Query q(Path db) {
    return new Query(db);
  }

  /** Small builder for {@link ListQuery}. */
  static final class Query {
    final Path db;
    Optional<String> status = Optional.empty();
    boolean all;
    Optional<String> owner = Optional.empty();
    Optional<LocalDate> dueBefore = Optional.empty();
    Optional<LocalDate> today = Optional.empty();
    Optional<Path> people = Optional.of(M6SampleDb.PEOPLE_NINE);

    Query(Path db) {
      this.db = db;
    }

    Query status(String s) {
      status = Optional.of(s);
      return this;
    }

    Query all() {
      all = true;
      return this;
    }

    Query owner(String o) {
      owner = Optional.of(o);
      return this;
    }

    Query dueBefore(String d) {
      dueBefore = Optional.of(LocalDate.parse(d));
      return this;
    }

    Query today(String d) {
      today = Optional.of(LocalDate.parse(d));
      return this;
    }

    Query noPeople(Path missing) {
      people = Optional.of(missing);
      return this;
    }

    ListQuery build() {
      return new ListQuery(status, all, owner, dueBefore, today, Optional.of(db), people);
    }
  }

  private List<ItemView> list(Query q) {
    return service.list(q.build());
  }

  private static ItemView byTask(List<ItemView> items, String task) {
    return items.stream().filter(v -> v.task().equals(task)).findFirst().orElseThrow();
  }

  // --- default, sorting, overdue -------------------------------------------------------------

  @Test
  void defaultShowsOpenAndOverdueButNoDoneItems() {
    List<ItemView> all = list(q(sample()).all());
    List<ItemView> def = list(q(sample()));

    assertThat(all).hasSize(95);
    assertThat(def).extracting(ItemView::status).containsOnly("open", "overdue").contains("open");
    assertThat(def).extracting(ItemView::status).contains("overdue");
    assertThat(def).hasSize((int) all.stream().filter(v -> !v.status().equals("done")).count());
  }

  @Test
  void sortsByDueAscendingThenNoDateLast() {
    Path db = dir.resolve("sorting.db");
    M6SampleDb.ingest(M6SampleDb.FIXTURES.resolve("sorting"), db, null, M6SampleDb.CLOCK);

    List<ItemView> items = list(q(db).all().today("2026-09-01"));

    assertThat(items)
        .extracting(v -> v.due().map(LocalDate::toString).orElse("none"))
        .containsExactly("2026-09-03", "2026-09-04", "none");
  }

  @Test
  void sampleSetIsSortedByDueThenId() {
    List<ItemView> items = list(q(sample()).all());

    assertThat(items).isSortedAccordingTo(ItemQueryService.ORDER);
    // ties broken by id: several items are due 2026-09-11
    List<Long> due0911 =
        items.stream()
            .filter(v -> v.due().equals(Optional.of(LocalDate.parse("2026-09-11"))))
            .map(ItemView::id)
            .toList();
    assertThat(due0911).hasSizeGreaterThan(1).isSorted();
  }

  @Test
  void dueBoundaryUsesTodayOverride() {
    Path db = dir.resolve("boundary.db");
    M6SampleDb.ingest(M6SampleDb.FIXTURES.resolve("due-boundary"), db, null, M6SampleDb.CLOCK);

    assertThat(list(q(db).today("2026-09-30"))).singleElement().returns("open", ItemView::status);
    assertThat(list(q(db).today("2026-10-01"))).singleElement().returns("open", ItemView::status);
    assertThat(list(q(db).today("2026-10-02")))
        .singleElement()
        .returns("overdue", ItemView::status);
  }

  @Test
  void withoutTodayOverrideTheClockIsUsed() {
    // fixed clock = 2026-10-15
    List<ItemView> items = list(q(sample()));

    assertThat(byTask(items, "patch the outdated express dependency").status())
        .isEqualTo("overdue");
    assertThat(byTask(items, "enable MFA on all admin accounts").status()).isEqualTo("open");
    assertThat(byTask(items, "reconcile September ledger").status()).isEqualTo("open");
  }

  @Test
  void datelessItemsAreNeverOverdue() {
    for (String today : List.of("2026-09-01", "2026-12-02", "2030-01-01")) {
      List<ItemView> items = list(q(sample()).all().today(today));
      assertThat(items)
          .filteredOn(v -> v.due().isEmpty())
          .isNotEmpty()
          .allSatisfy(v -> assertThat(v.status()).isNotEqualTo("overdue"));
      ItemView vpn = byTask(items, "share the VPN guide");
      assertThat(vpn.status()).isEqualTo("open");
      assertThat(items.indexOf(vpn))
          .isGreaterThan((int) items.stream().filter(v -> v.due().isPresent()).count() - 1);
    }
  }

  // --- status ---------------------------------------------------------------------------------

  @Test
  void statusFilters() {
    List<ItemView> all = list(q(sample()).all().today("2026-10-15"));
    List<ItemView> open = list(q(sample()).status("open").today("2026-10-15"));
    List<ItemView> done = list(q(sample()).status("done").today("2026-10-15"));
    List<ItemView> overdue = list(q(sample()).status("overdue").today("2026-10-15"));

    assertThat(open).extracting(ItemView::status).containsOnly("open", "overdue");
    assertThat(open).extracting(ItemView::status).contains("overdue");
    assertThat(done).isNotEmpty().extracting(ItemView::status).containsOnly("done");
    assertThat(overdue)
        .isNotEmpty()
        .allSatisfy(v -> {
          assertThat(v.status()).isEqualTo("overdue");
          assertThat(v.due()).hasValueSatisfying(d -> assertThat(d).isBefore(TODAY));
        });
    assertThat(all).hasSize(open.size() + done.size());
    assertThat(open).containsAll(overdue);
  }

  @Test
  void invalidStatusIsAUsageError() {
    assertThatThrownBy(() -> list(q(sample()).status("closed"))).isInstanceOf(UsageException.class);
  }

  // --- owner ----------------------------------------------------------------------------------

  @Test
  void ownerByFullName() {
    List<ItemView> items = list(q(sample()).all().owner("Priya Shah"));

    assertThat(items)
        .isNotEmpty()
        .allSatisfy(v -> {
          assertThat(v.ownerState()).isEqualTo("RESOLVED");
          assertThat(v.ownerName()).contains("Priya Shah");
        });
  }

  @Test
  void ownerByAlias() {
    List<ItemView> byAlias = list(q(sample()).all().owner("Priya N"));
    List<ItemView> byName = list(q(sample()).all().owner("priya nair"));

    assertThat(byAlias).isNotEmpty().isEqualTo(byName);
    assertThat(byAlias).allSatisfy(v -> assertThat(v.ownerName()).contains("Priya Nair"));
  }

  @Test
  void ownerNoneShowsNoneAndGroupItems() {
    List<ItemView> items = list(q(sample()).all().owner("none"));

    assertThat(items).extracting(ItemView::ownerState).containsOnly("NONE", "GROUP");
    assertThat(items)
        .extracting(ItemView::task)
        .contains(
            "update the CRM notes",
            "write the design-system changelog",
            "submit their Q4 goals",
            "decide on the launch date");
  }

  @Test
  void ownerAmbiguousShowsCandidates() {
    List<ItemView> items = list(q(sample()).all().owner("ambiguous"));

    assertThat(items).hasSize(6);
    assertThat(items)
        .allSatisfy(v -> {
          assertThat(v.ownerState()).isEqualTo("AMBIGUOUS");
          assertThat(v.candidates()).hasSize(2);
        });
    assertThat(byTask(items, "sign off the cutover checklist").candidates())
        .containsExactly("Priya Nair", "Priya Shah");
    assertThat(byTask(items, "rebase the feature branch").candidates())
        .containsExactly("Rahul Mehta", "Rahul Verma");
  }

  @Test
  void ownerFallsBackToPersonFullNameWithoutConfig() {
    List<ItemView> items =
        list(q(sample()).all().owner("Sam Okafor").noPeople(dir.resolve("absent.yaml")));

    assertThat(items)
        .isNotEmpty()
        .allSatisfy(v -> assertThat(v.ownerName()).contains("Sam Okafor"));
    // the alias is only known from the config
    assertThat(list(q(sample()).all().owner("Priya N").noPeople(dir.resolve("absent.yaml"))))
        .isEmpty();
  }

  @Test
  void unknownOwnerGivesEmptyList() {
    assertThat(list(q(sample()).all().owner("Nobody Known"))).isEmpty();
    // a first name alone does not select a person
    assertThat(list(q(sample()).all().owner("Sam"))).isEmpty();
  }

  // --- due-before, AND ------------------------------------------------------------------------

  @Test
  void dueBeforeIsStrictAndExcludesDatelessItems() {
    List<ItemView> items = list(q(sample()).all().dueBefore("2026-10-15"));

    assertThat(items)
        .isNotEmpty()
        .allSatisfy(
            v -> assertThat(v.due()).hasValueSatisfying(d -> assertThat(d).isBefore(TODAY)));
    assertThat(items).extracting(ItemView::task).doesNotContain("reconcile September ledger");
  }

  @Test
  void filtersCombineWithAnd() {
    List<ItemView> items =
        list(q(sample()).owner("Rahul Verma").status("overdue").today("2026-10-15"));

    assertThat(items)
        .extracting(ItemView::task)
        .containsExactly(
            "review the schema mapping doc",
            "add idempotency keys to the payment call",
            "estimate the SSO work",
            "fix the top three critical bugs",
            "patch the outdated express dependency",
            "start SSO spike");

    List<ItemView> narrowed =
        list(q(sample()).owner("Rahul Verma").status("overdue").dueBefore("2026-09-26"));
    assertThat(narrowed)
        .extracting(ItemView::task)
        .containsExactly(
            "review the schema mapping doc", "add idempotency keys to the payment call");
  }

  // --- view content ---------------------------------------------------------------------------

  @Test
  void sourceIsTheLatestMentionAndMentionsAreIncluded() {
    List<ItemView> items = list(q(sample()).all());

    ItemView wireframes = byTask(items, "share updated wireframes");
    assertThat(wireframes.source()).isEqualTo("2026-09-22-quote-portal-weekly.md");

    ItemView quote = byTask(items, "send the revised quote to Acme");
    assertThat(quote.source()).isEqualTo("2026-09-15-quote-portal-weekly.md");
    assertThat(quote.mentions())
        .extracting(ItemView.Mention::file)
        .containsExactly(
            "2026-09-01-quote-portal-kickoff.md",
            "2026-09-08-quote-portal-weekly.md",
            "2026-09-15-quote-portal-weekly.md");
    assertThat(quote.mentions())
        .extracting(ItemView.Mention::checked)
        .containsExactly(false, false, true);
    assertThat(quote.lastFollowup()).isEmpty();
  }

  @Test
  void lastFollowupIsIncluded() {
    Path db = sample();
    long id = byTask(list(q(db)), "share the VPN guide").id();
    try (Database d = DatabaseProvider.open(db)) {
      new ActionItemRepository(d.jdbc()).setLastFollowup(List.of(id), TODAY);
    }

    assertThat(byTask(list(q(db)), "share the VPN guide").lastFollowup()).contains(TODAY);
  }
}
