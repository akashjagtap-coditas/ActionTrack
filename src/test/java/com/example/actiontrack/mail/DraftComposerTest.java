package com.example.actiontrack.mail;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.mail.DraftComposer.DraftItem;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** T-38: the follow-up template (spec §9.2). */
class DraftComposerTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 10, 15);
  private final DraftComposer composer = new DraftComposer();

  private static DraftItem item(long id, String task, String due, String title, String date) {
    return new DraftItem(
        id, task, Optional.ofNullable(due).map(LocalDate::parse), title, LocalDate.parse(date));
  }

  private static final List<DraftItem> RAHUL =
      List.of(
          item(
              90,
              "write the migration runbook",
              null,
              "Billing migration post-cutover",
              "2026-10-12"),
          item(21, "estimate the SSO work", "2026-09-28", "Onboarding flow design", "2026-09-24"),
          item(
              8,
              "review the schema mapping doc",
              "2026-09-07",
              "Billing migration sync",
              "2026-09-17"),
          item(58, "enable MFA", "2026-10-16", "Security review", "2026-10-09"));

  private Draft rahul(Optional<String> sender) {
    return composer.compose("Rahul Verma", "rahul.verma@example.com", sender, RAHUL, TODAY);
  }

  @Test
  void recipientAndSubjectWithEnDash() {
    Draft d = rahul(Optional.of("Jordan Lee"));
    assertThat(d.to()).isEqualTo("rahul.verma@example.com");
    assertThat(d.subject()).isEqualTo("Open action items – Rahul Verma – 2026-10-15");
    assertThat(d.ownerSlug()).isEqualTo("rahul-verma");
    assertThat(d.date()).isEqualTo(TODAY);
  }

  @Test
  void fullBodyOverdueBeforeOpenSortedLikeList() {
    assertThat(rahul(Optional.of("Jordan Lee")).body())
        .isEqualTo(
            """
            Hi Rahul,

            These action items are still open as of 2026-10-15.

            Overdue
            - review the schema mapping doc — due 2026-09-07 — Billing migration sync, 2026-09-17
            - estimate the SSO work — due 2026-09-28 — Onboarding flow design, 2026-09-24

            Open
            - enable MFA — due 2026-10-16 — Security review, 2026-10-09
            - write the migration runbook — no due date — Billing migration post-cutover, 2026-10-12

            Thanks,
            Jordan Lee\
            """);
  }

  @Test
  void emptySectionIsOmittedWithItsHeading() {
    Draft d =
        composer.compose(
            "Sam Okafor",
            "sam.okafor@example.com",
            Optional.of("Jordan Lee"),
            List.of(item(5, "share the VPN guide", null, "Standup", "2026-09-02")),
            TODAY);
    assertThat(d.body()).startsWith("Hi Sam,\n").doesNotContain("Overdue").contains("\nOpen\n");
    assertThat(d.body()).contains("- share the VPN guide — no due date — Standup, 2026-09-02");
  }

  @Test
  void withoutSenderBodyEndsWithThanksAlone() {
    assertThat(rahul(Optional.empty()).body()).endsWith("\n\nThanks,");
  }

  @Test
  void dueTodayIsNotOverdue() {
    Draft d =
        composer.compose(
            "Karan Joshi",
            "karan.joshi@example.com",
            Optional.empty(),
            List.of(item(7, "reconcile the ledger", "2026-10-15", "Finance sync", "2026-10-02")),
            TODAY);
    assertThat(d.body()).doesNotContain("Overdue").contains("due 2026-10-15");
  }
}
