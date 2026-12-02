package com.example.actiontrack.integration;

import static com.example.actiontrack.support.SampleSet.candidates;
import static com.example.actiontrack.support.SampleSet.due;
import static com.example.actiontrack.support.SampleSet.matching;
import static com.example.actiontrack.support.SampleSet.one;
import static com.example.actiontrack.support.SampleSet.owner;
import static com.example.actiontrack.support.SampleSet.ownerState;
import static com.example.actiontrack.support.SampleSet.task;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.SampleSet;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine.IFactory;

/** T-44: owner states and due dates on the sample set (AC-EC-4 to AC-EC-19, AC-EC-35). */
@SpringBootTest
@Import(FixedClockConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SampleSetOwnersDatesIntegrationTest {

  @Autowired IFactory factory;

  private CliRunner cli;
  private Path db;
  private Result summary;
  private List<JsonNode> items;

  @BeforeAll
  void ingestOnce() throws Exception {
    db = Files.createTempDirectory("at-owners").resolve("t.db");
    cli = new CliRunner(factory);
    summary = SampleSet.ingest(cli, db);
    items = SampleSet.all(cli, db);
  }

  /** The resolved due date of the single mention whose raw line contains {@code fragment}. */
  private String mentionDue(String fragment) {
    try (Database d = DatabaseProvider.open(db)) {
      return d.jdbc()
          .sql("SELECT due_date FROM mention WHERE raw_line LIKE ?")
          .param("%" + fragment + "%")
          .query(String.class)
          .single();
    }
  }

  private List<JsonNode> list(String... extra) {
    return SampleSet.listJson(cli, db, SampleSet.peopleNine(), extra);
  }

  @Test
  void someoneIsNone_acEc4() {
    JsonNode crm = one(items, task("update the CRM notes"));
    assertThat(ownerState(crm)).isEqualTo("none");
    assertThat(list("--owner", "none", "--all")).anyMatch(task("update the CRM notes"));
  }

  @Test
  void teamIsGroup_acEc5() {
    assertThat(ownerState(one(items, task("decide on the launch date")))).isEqualTo("group");
  }

  @Test
  void ownerNoneListsOnlyUnownedItems_acFr25() {
    List<JsonNode> none = list("--owner", "none", "--all");
    assertThat(none).isNotEmpty().allMatch(n -> List.of("none", "group").contains(ownerState(n)));
    assertThat(none).anyMatch(task("submit their Q4 goals")).anyMatch(task("decide on the launch"));
    List<JsonNode> ambiguous = list("--owner", "ambiguous", "--all");
    assertThat(ambiguous)
        .isNotEmpty()
        .allMatch(n -> ownerState(n).equals("ambiguous") && candidates(n).size() == 2);
  }

  @Test
  void sharedAndWithOwners_acEc6() {
    List<JsonNode> api = matching(items, task("agree on the component API"));
    assertThat(api)
        .extracting(n -> n.get("owner").get("name").asText())
        .containsExactlyInAnyOrder("Anita Desai", "Rahul Mehta");
    assertThat(api).allMatch(n -> "2026-09-23".equals(due(n)));
    JsonNode feedback = one(items, task("collect user feedback on the prototype (with Priya)"));
    assertThat(feedback.get("owner").get("name").asText()).isEqualTo("Lena Fischer");
  }

  @Test
  void handleOwner_acEc7() {
    JsonNode n = one(items, task("audit colour contrast on the dashboard"));
    assertThat(n.get("owner").get("name").asText()).isEqualTo("Anita Desai");
    assertThat(due(n)).isEqualTo("2026-09-21");
  }

  @Test
  void rahulAndPriyaResolveFromAttendees_acEc8_acEc9() {
    one(items, task("open the repo access request").and(owner("Rahul Mehta")));
    one(items, task("review the schema mapping doc").and(owner("Rahul Verma")));
    one(items, task("run the invoice rounding tests").and(owner("Priya Shah")));
    one(items, task("notify customers about the maintenance window").and(owner("Priya Nair")));
  }

  @ParameterizedTest(name = "AC-EC-10 {0}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          sign off the cutover checklist       | Priya Nair  | Priya Shah
          own the hiring plan                  | Priya Nair  | Priya Shah
          prepare the architecture overview    | Rahul Mehta | Rahul Verma
          review Anita's PR                    | Rahul Mehta | Rahul Verma
          circulate the go/no-go summary       | Priya Nair  | Priya Shah
          """)
  void ambiguousItemsHaveTwoCandidatesAndAWarning_acEc10(String fragment, String a, String b) {
    JsonNode n = one(items, task(fragment));
    assertThat(ownerState(n)).isEqualTo("ambiguous");
    assertThat(candidates(n)).containsExactlyInAnyOrder(a, b);
    assertThat(summary.out()).containsPattern("ambiguous owner .*\\(item #" + n.get("id") + "\\)");
  }

  @Test
  void standupWithoutAttendeesUsesTheConfig_acEc11() {
    assertThat(summary.out()).containsPattern("2026-09-23-standup\\.md\\s+missing attendees");
    one(items, task("rotate the staging credentials").and(owner("Sam Okafor")));
    JsonNode rebase = one(items, task("rebase the feature branch"));
    assertThat(ownerState(rebase)).isEqualTo("ambiguous");
    assertThat(candidates(rebase)).containsExactlyInAnyOrder("Rahul Mehta", "Rahul Verma");
  }

  @Test
  void noDueDateNeverOverdueAndSortsLast_acEc12() {
    JsonNode vpn = one(items, task("share the VPN guide"));
    assertThat(due(vpn)).isNull();
    List<JsonNode> late = list("--owner", "Sam Okafor", "--today", "2030-01-01");
    JsonNode lateVpn = one(late, task("share the VPN guide"));
    assertThat(lateVpn.get("status").asText()).isEqualTo("open");
    int vpnIndex = late.indexOf(lateVpn);
    assertThat(late.subList(0, vpnIndex)).allMatch(n -> due(n) != null);
    assertThat(late.subList(vpnIndex, late.size())).allMatch(n -> due(n) == null);
  }

  @Test
  void notDuePhrasesStayInTheTask_acEc13() {
    assertThat(due(one(items, task("demo the portal to Acme on 2026-10-14")))).isNull();
    assertThat(due(one(items, task("freeze invoice edits from 9 Oct")))).isNull();
    assertThat(due(one(items, task("schedule cutover for Saturday 10 Oct")))).isNull();
    assertThat(due(one(items, task("quarterly business review for November")))).isNull();
    JsonNode costs = one(items, task("cut cloud costs by 10%"));
    assertThat(due(costs)).isEqualTo("2026-10-09");
  }

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          welcome-email copy by Wed 16 Sep            | 2026-09-16
          Q4 sales targets by Oct 3rd                 | 2026-10-03
          results due 15 October                      | 2026-10-15
          export last quarter invoices by 10 Sep      | 2026-09-10
          revised quote to Acme by Friday             | 2026-09-04
          audit colour contrast on the dashboard by Mon | 2026-09-21
          start SSO spike by next Tuesday             | 2026-10-13
          write the postmortem by EOD tomorrow        | 2026-09-22
          go/no-go summary by EOD                     | 2026-10-08
          circulate the offsite summary tomorrow      | 2026-10-01
          rounding by end of next week                | 2026-09-11
          landing page by end of month                | 2026-09-30
          on-call rotation by mid-October             | 2026-10-15
          """)
  void dueDateExamples_acEc14to19(String rawFragment, String expected) {
    assertThat(mentionDue(rawFragment)).isEqualTo(expected);
  }

  @Test
  void runbookWithoutLaterMentionStaysOpen_acEc35() {
    List<JsonNode> dec = list("--owner", "Rahul Verma", "--today", "2026-12-02");
    assertThat(one(dec, task("write the migration runbook")).get("status").asText())
        .isEqualTo("open");
  }
}
