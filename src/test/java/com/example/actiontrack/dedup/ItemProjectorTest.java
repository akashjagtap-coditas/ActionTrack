package com.example.actiontrack.dedup;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** T-22: which occurrence wins (spec §7.4, EC-20..EC-24, EC-35, D-2, A-14). */
class ItemProjectorTest {

  private static final Instant T0 = Instant.parse("2026-10-15T09:00:00Z");

  private final ItemProjector projector = new ItemProjector();

  private static MentionView m(
      String file, int line, boolean checked, String task, String due, String dueRaw) {
    return mAt(file, line, checked, task, due, dueRaw, T0);
  }

  private static MentionView mAt(
      String file,
      int line,
      boolean checked,
      String task,
      String due,
      String dueRaw,
      Instant firstSeen) {
    return new MentionView(
        LocalDate.parse(file.substring(0, 10)),
        file,
        line,
        checked,
        task,
        Optional.of(task.split(" ")[0]),
        Optional.ofNullable(due).map(LocalDate::parse),
        Optional.ofNullable(dueRaw),
        firstSeen);
  }

  private Projection project(List<MentionView> mentions) {
    return projector.project(mentions, Optional.empty());
  }

  @Test
  void taskTextAndOwnerFromEarliestMention() {
    MentionView late =
        new MentionView(
            LocalDate.parse("2026-09-08"),
            "2026-09-08-quote-portal-weekly.md",
            9,
            false,
            "send revised quote to Acme",
            Optional.of("Priya N."),
            Optional.of(LocalDate.parse("2026-09-11")),
            Optional.of("Friday"),
            T0);
    MentionView early =
        new MentionView(
            LocalDate.parse("2026-09-01"),
            "2026-09-01-quote-portal-kickoff.md",
            9,
            false,
            "send the revised quote to Acme",
            Optional.of("Priya"),
            Optional.of(LocalDate.parse("2026-09-04")),
            Optional.of("Friday"),
            T0);
    Projection p = project(List.of(late, early));
    assertThat(p.taskText()).isEqualTo("send the revised quote to Acme");
    assertThat(p.ownerRaw()).contains("Priya");
    assertThat(p.dueDate()).contains(LocalDate.parse("2026-09-11"));
    assertThat(p.sourceFile()).isEqualTo("2026-09-08-quote-portal-weekly.md");
  }

  @Test
  void laterDueDateReplacesEarlierOne() {
    // EC-20 example 1: Lena's customer quotes, 09-30 then 10-02.
    Projection p =
        project(
            List.of(
                m(
                    "2026-09-14-onboarding-flow-design.md",
                    12,
                    false,
                    "collect 5 customer quotes for the landing page",
                    "2026-09-30",
                    "end of month"),
                m(
                    "2026-09-24-onboarding-flow-design.md",
                    11,
                    false,
                    "collect 5 customer quotes for the landing page",
                    "2026-10-02",
                    "2 Oct")));
    assertThat(p.dueDate()).contains(LocalDate.parse("2026-10-02"));
    assertThat(p.dueRaw()).isEmpty();
  }

  @Test
  void laterDatelessMentionKeepsDueDate() {
    // EC-20 example 2: Rahul Verma's schema review keeps 2026-09-07.
    Projection p =
        project(
            List.of(
                m(
                    "2026-09-03-billing-migration-sync.md",
                    10,
                    false,
                    "review the schema mapping doc",
                    "2026-09-07",
                    "Monday"),
                m(
                    "2026-09-17-billing-migration-sync.md",
                    12,
                    false,
                    "review the schema mapping doc",
                    null,
                    null)));
    assertThat(p.dueDate()).contains(LocalDate.parse("2026-09-07"));
    assertThat(p.sourceFile()).isEqualTo("2026-09-17-billing-migration-sync.md");
    assertThat(p.done()).isFalse();
  }

  @Test
  void rawOnlyDueIsKeptAsDueRaw() {
    Projection p =
        project(
            List.of(
                m("2026-09-01-a.md", 3, false, "plan it", "2026-09-05", "Friday"),
                m("2026-09-08-a.md", 3, false, "plan it", null, "next sprint")));
    assertThat(p.dueDate()).isEmpty();
    assertThat(p.dueRaw()).contains("next sprint");
  }

  @Test
  void tickedInLaterMeetingIsDoneFromNote() {
    // EC-21: Karan's invoices, open 09-03, ticked 09-17.
    Projection p =
        project(
            List.of(
                m(
                    "2026-09-03-billing-migration-sync.md",
                    9,
                    false,
                    "export",
                    "2026-09-10",
                    "10 Sep"),
                m("2026-09-17-billing-migration-sync.md", 11, true, "export", null, null)));
    assertThat(p.done()).isTrue();
    assertThat(p.doneSource()).contains("NOTE");
    assertThat(p.dueDate()).contains(LocalDate.parse("2026-09-10"));
    assertThat(p.reopenedBy()).isEmpty();
  }

  @Test
  void firstSeenAlreadyDoneIsDone() {
    // EC-22
    Projection p =
        project(List.of(m("2026-09-21-incident-review.md", 9, true, "revoke", null, null)));
    assertThat(p.done()).isTrue();
    assertThat(p.doneSource()).contains("NOTE");
  }

  @Test
  void singleOpenMentionStaysOpen() {
    // EC-35
    Projection p = project(List.of(m("2026-09-03-a.md", 4, false, "write runbook", null, null)));
    assertThat(p.done()).isFalse();
    assertThat(p.doneSource()).isEmpty();
    assertThat(p.manualConflicts()).isEmpty();
    assertThat(p.reopenedBy()).isEmpty();
  }

  @Test
  void manualDoneIsStickyAndLaterUncheckedMentionIsAConflict() {
    // EC-24, A-14
    Instant doneAt = T0.plusSeconds(60);
    MentionView before = mAt("2026-09-01-a.md", 5, false, "task", null, null, T0);
    MentionView after = mAt("2026-09-08-a.md", 5, false, "task", null, null, T0.plusSeconds(120));
    Projection p = projector.project(List.of(before, after), Optional.of(doneAt));
    assertThat(p.done()).isTrue();
    assertThat(p.doneSource()).contains("MANUAL");
    assertThat(p.manualConflicts()).containsExactly(after);
    assertThat(p.reopenedBy()).isEmpty();
  }

  @Test
  void manualDoneWithoutLaterMentionHasNoConflict() {
    MentionView before = mAt("2026-09-01-a.md", 5, false, "task", null, null, T0);
    Projection p = projector.project(List.of(before), Optional.of(T0.plusSeconds(60)));
    assertThat(p.done()).isTrue();
    assertThat(p.manualConflicts()).isEmpty();
  }

  @Test
  void tickedThenUncheckedIsReopened() {
    // D-2
    MentionView later = m("2026-09-08-a.md", 7, false, "task", null, null);
    Projection p = project(List.of(m("2026-09-01-a.md", 5, true, "task", null, null), later));
    assertThat(p.done()).isFalse();
    assertThat(p.doneSource()).isEmpty();
    assertThat(p.reopenedBy()).contains(later);
    assertThat(p.reopenedBy().orElseThrow().location()).isEqualTo("2026-09-08-a.md:7");
  }

  @Test
  void sameDateOrdersByFileThenLine() {
    Projection p =
        project(
            List.of(
                m("2026-09-30-standup.md", 2, true, "second", null, null),
                m("2026-09-30-q4-offsite.md", 9, false, "first", null, null)));
    assertThat(p.taskText()).isEqualTo("first");
    assertThat(p.done()).isTrue();
    assertThat(p.sourceFile()).isEqualTo("2026-09-30-standup.md");
  }

  @Test
  void resultIsIndependentOfInputOrder() {
    List<MentionView> mentions =
        List.of(
            m("2026-09-10-acme-renewal-prep.md", 11, false, "book call", null, null),
            m("2026-09-28-acme-renewal-checkin.md", 9, false, "book call", "2026-09-30", "Wed"),
            m("2026-10-14-acme-renewal-wrapup.md", 11, true, "book call", null, null));
    Projection expected = project(mentions);
    assertThat(expected.done()).isTrue();
    assertThat(expected.dueDate()).contains(LocalDate.parse("2026-09-30"));
    assertThat(expected.sourceFile()).isEqualTo("2026-10-14-acme-renewal-wrapup.md");
    for (int i = 0; i < 6; i++) {
      List<MentionView> shuffled = new ArrayList<>(mentions);
      Collections.shuffle(shuffled, new java.util.Random(i));
      assertThat(project(shuffled)).isEqualTo(expected);
    }
    assertThat(project(mentions.reversed())).isEqualTo(expected);
  }
}
