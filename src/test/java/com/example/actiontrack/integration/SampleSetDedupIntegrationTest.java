package com.example.actiontrack.integration;

import static com.example.actiontrack.support.SampleSet.due;
import static com.example.actiontrack.support.SampleSet.matching;
import static com.example.actiontrack.support.SampleSet.mentionDates;
import static com.example.actiontrack.support.SampleSet.one;
import static com.example.actiontrack.support.SampleSet.owner;
import static com.example.actiontrack.support.SampleSet.task;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.SampleSet;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine.IFactory;

/** T-43: the AC-EC-1 reference set and the AC-EC-2/3/20/21/22 dedup checks. */
@SpringBootTest
@Import(FixedClockConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SampleSetDedupIntegrationTest {

  @Autowired IFactory factory;

  private List<JsonNode> items;

  @BeforeAll
  void ingestOnce() throws Exception {
    Path db = Files.createTempDirectory("at-dedup").resolve("t.db");
    CliRunner cli = new CliRunner(factory);
    SampleSet.ingest(cli, db);
    items = SampleSet.all(cli, db);
  }

  /** All fragments ({@code +}-separated) must appear in the task text. */
  private static Predicate<JsonNode> tasks(String fragments) {
    return Arrays.stream(fragments.split("\\+"))
        .map(String::strip)
        .map(SampleSet::task)
        .reduce(n -> true, Predicate::and);
  }

  private static List<String> checkedDates(JsonNode item) {
    List<String> d = new ArrayList<>();
    item.get("mentions")
        .forEach(m -> {
          if (m.get("checked").asBoolean()) {
            d.add(m.get("meetingDate").asText());
          }
        });
    return d;
  }

  @ParameterizedTest(name = "AC-EC-1 row {0}: {1} / {2}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          1  | Priya Nair   | revised quote + Acme          | 09-01 09-08 09-15 | 09-15 | done | 2026-09-11
          2  | Anita Desai  | updated wireframes            | 09-15 09-22       |       | open | 2026-09-24
          3  | Sam Okafor   | cloud budget + finance        | 09-01 09-15 09-22 | 09-22 | done | 2026-09-18
          4  | Rahul Mehta  | staging environment           | 09-01 09-08       | 09-08 | done | 2026-09-08
          5  | Rahul Mehta  | pagination bug                | 09-15 09-22       |       | open | 2026-09-23
          6  | Karan Joshi  | last quarter invoices         | 09-03 09-17       | 09-17 | done | 2026-09-10
          7  | Rahul Verma  | schema mapping doc            | 09-03 09-17       |       | open | 2026-09-07
          8  | Meera Iyer   | procurement form              | 09-22 10-01       | 10-01 | done | 2026-09-25
          9  | Meera Iyer   | renewal call                  | 09-10 09-28 10-14 | 10-14 | done | 2026-09-30
          10 | Anita Desai  | welcome + copy                | 09-14 09-24 10-05 | 10-05 | done | 2026-09-25
          11 | Priya Shah   | acceptance tests + signup     | 09-14 09-24       | 09-24 | done | 2026-09-18
          12 | Lena Fischer | collect + customer quotes     | 09-14 09-24       |       | open | 2026-10-02
          13 | Rahul Verma  | estimate + SSO                | 09-14 09-24       |       | open | 2026-09-28
          14 | Karan Joshi  | Q4 cloud spend                | 09-30 10-02       | 10-02 | done | 2026-10-02
          15 | Karan Joshi  | freeze invoice edits          | 09-29 10-08       |       | open |
          16 | Priya Nair   | maintenance window            | 09-29 10-08       | 10-08 | done | 2026-10-05
          17 | Rahul Mehta  | deploy + beta + staging       | 10-01 10-06 10-13 | 10-13 | done | 2026-10-07
          18 | Priya Nair   | renewal one-pager             | 09-28 10-14       |       | open | 2026-10-02
          """)
  void referenceSet(
      int row,
      String ownerName,
      String fragments,
      String dates,
      String checked,
      String status,
      String dueDate) {
    JsonNode item = one(items, tasks(fragments).and(owner(ownerName)));
    List<String> expectedDates = Arrays.stream(dates.split("\\s+")).map(d -> "2026-" + d).toList();
    assertThat(mentionDates(item)).containsExactlyElementsOf(expectedDates);
    if (checked == null) {
      assertThat(checkedDates(item)).isEmpty();
    } else {
      assertThat(checkedDates(item)).containsExactly("2026-" + checked);
    }
    if (status.equals("done")) {
      assertThat(item.get("status").asText()).isEqualTo("done");
    } else {
      assertThat(item.get("status").asText()).isIn("open", "overdue");
    }
    assertThat(due(item)).isEqualTo(dueDate);
  }

  @Test
  void similarButDifferentTasksStaySeparate_acEc2() {
    one(items, task("share first wireframes").and(owner("Anita Desai")));
    one(items, task("share updated wireframes").and(owner("Anita Desai")));
    one(items, task("procurement contact").and(owner("Meera Iyer")));
    one(items, task("procurement form").and(owner("Meera Iyer")));
    one(items, tasks("pull + usage report").and(owner("Lena Fischer")));
    one(items, task("share the usage report").and(owner("Lena Fischer")));
    one(items, tasks("collect + customer quotes").and(owner("Lena Fischer")));
    one(items, task("publish the customer quotes").and(owner("Lena Fischer")));
    one(items, tasks("estimate + SSO").and(owner("Rahul Verma")));
    one(items, task("start SSO spike").and(owner("Rahul Verma")));
    one(items, task("demo the portal to Acme").and(owner("Meera Iyer")));
    one(items, task("follow up on the demo").and(owner("Meera Iyer")));
  }

  @Test
  void samePhraseDifferentPriyaIsTwoItems_acEc3() {
    List<JsonNode> nair = matching(items, owner("Priya Nair"));
    List<JsonNode> shah = matching(items, owner("Priya Shah"));
    assertThat(nair).isNotEmpty();
    assertThat(shah).isNotEmpty();
    assertThat(nair).noneMatch(shah::contains);
  }

  @Test
  void dueComesFromTheEarliestMentionWithADue_acEc20() {
    assertThat(due(one(items, tasks("collect + customer quotes").and(owner("Lena Fischer")))))
        .isEqualTo("2026-10-02");
    assertThat(due(one(items, task("schema mapping doc").and(owner("Rahul Verma")))))
        .isEqualTo("2026-09-07");
  }

  @Test
  void karanItemsAreDone_acEc21() {
    assertThat(
            one(items, task("last quarter invoices").and(owner("Karan Joshi")))
                .get("status")
                .asText())
        .isEqualTo("done");
    assertThat(one(items, task("Q4 cloud spend").and(owner("Karan Joshi"))).get("status").asText())
        .isEqualTo("done");
  }

  @Test
  void doneOnlyItemsExist_acEc22() {
    assertThat(one(items, task("revoke access for the two ex-contractors")).get("status").asText())
        .isEqualTo("done");
    assertThat(one(items, task("update the Acme account notes")).get("status").asText())
        .isEqualTo("done");
  }
}
