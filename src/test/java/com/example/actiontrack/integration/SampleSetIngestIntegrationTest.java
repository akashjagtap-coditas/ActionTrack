package com.example.actiontrack.integration;

import static com.example.actiontrack.support.SampleSet.due;
import static com.example.actiontrack.support.SampleSet.matching;
import static com.example.actiontrack.support.SampleSet.mentionDates;
import static com.example.actiontrack.support.SampleSet.mentionFiles;
import static com.example.actiontrack.support.SampleSet.one;
import static com.example.actiontrack.support.SampleSet.owner;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine.IFactory;

/** T-42: acceptance checks of {@code ingest notes/} on the real sample set. */
@SpringBootTest
@Import(FixedClockConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SampleSetIngestIntegrationTest {

  @Autowired IFactory factory;

  private Path db;
  private Result summary;
  private List<JsonNode> items;

  @BeforeAll
  void ingestOnce() throws Exception {
    db = Files.createTempDirectory("at-ingest").resolve("t.db");
    CliRunner cli = new CliRunner(factory);
    summary = SampleSet.ingest(cli, db);
    items = SampleSet.all(cli, db);
  }

  private List<String> attendees(String fileName) {
    try (Database d = DatabaseProvider.open(db)) {
      return d.jdbc()
          .sql(
              "SELECT p.full_name FROM meeting_attendee a JOIN meeting_note n"
                  + " ON n.id = a.meeting_note_id JOIN person p ON p.id = a.person_id"
                  + " WHERE n.file_name = ? ORDER BY a.position")
          .param(fileName)
          .query(String.class)
          .list();
    }
  }

  private String meetingDate(String fileName) {
    try (Database d = DatabaseProvider.open(db)) {
      return d.jdbc()
          .sql("SELECT meeting_date FROM meeting_note WHERE file_name = ?")
          .param(fileName)
          .query(String.class)
          .single();
    }
  }

  private List<JsonNode> fromNote(String fileName) {
    return matching(items, n -> mentionFiles(n).contains(fileName));
  }

  @Test
  void ingestSummaryCounts_acFr11() {
    assertThat(summary.out()).contains(".md files read: 35 (32 ingested, 3 skipped)");
  }

  @Test
  void ingestIgnoresTheTxtFile_acFr12() {
    assertThat(summary.out()).contains("Ignored (1):").contains("2026-09-19-offsite-draft.txt");
    assertThat(items)
        .noneMatch(n -> mentionFiles(n).contains("2026-09-19-offsite-draft.txt"))
        .noneMatch(n -> n.get("source").asText().endsWith(".txt"));
  }

  @Test
  void ingestMeetingDates_acFr13() {
    assertThat(meetingDate("2026-09-09-qa-standup.md")).isEqualTo("2026-09-09");
    assertThat(meetingDate("2026-09-14-onboarding-flow-design.md")).isEqualTo("2026-09-14");
  }

  @Test
  void ingestAttendees_acFr14() {
    assertThat(attendees("2026-09-16-standup.md"))
        .containsExactlyInAnyOrder("Anita Desai", "Lena Fischer", "Meera Iyer");
  }

  @Test
  void ingestAllOffsiteBulletKinds_acFr15() {
    List<JsonNode> offsite = fromNote("2026-09-30-q4-offsite.md");
    assertThat(offsite).anyMatch(task("finalise the Q4 sales targets")); // -
    assertThat(offsite).anyMatch(task("validate targets against the budget")); // indented
    assertThat(offsite).anyMatch(task("run the customer survey")); // *
    assertThat(offsite).anyMatch(task("propose the on-call rotation")); // +
  }

  @Test
  void ingestOffsiteTableItem_acFr16() {
    JsonNode n = one(items, task("refresh the brand kit").and(owner("Anita Desai")));
    assertThat(n.get("status").asText()).isNotEqualTo("done");
    assertThat(due(n)).isEqualTo("2026-10-09");
  }

  @Test
  void ingestOffsiteActionLine_acFr17() {
    JsonNode n = one(items, task("circulate the offsite summary").and(owner("Karan Joshi")));
    assertThat(n.get("status").asText()).isNotEqualTo("done");
    assertThat(due(n)).isEqualTo("2026-10-01");
  }

  @Test
  void ingestOneRefundItemWithoutDue_acFr18() {
    JsonNode n = one(items, task("refund affected customers").and(owner("Karan Joshi")));
    assertThat(due(n)).isNull();
  }

  @Test
  void ingestAcmeQuoteHasThreeSources_acFr113() {
    JsonNode n = one(items, task("revised quote").and(owner("Priya Nair")));
    assertThat(mentionDates(n)).containsExactly("2026-09-01", "2026-09-08", "2026-09-15");
    assertThat(mentionFiles(n)).hasSize(3).doesNotHaveDuplicates();
  }

  @Test
  void ingestSummaryContent_acFr114() {
    assertThat(summary.out())
        .contains("Skipped (3):")
        .contains("2026-09-09-notes-final-v2.md")
        .contains("scratch.md")
        .contains("untitled.md")
        .contains("ambiguous owner")
        .containsPattern("2026-10-03-sales-pipeline\\.md.*used 2026-10-03 from the file name")
        .containsPattern("2026-09-23-standup\\.md\\s+missing attendees");
  }

  @Test
  void ingestSkipsHaveDistinctReasons_acEc25() {
    List<String> lines =
        summary
            .out()
            .lines()
            .filter(l ->
                l.contains("notes-final-v2.md")
                    || l.contains("scratch.md")
                    || l.contains("untitled.md"))
            .map(l -> l.strip().replaceFirst("^\\S+\\s+", ""))
            .toList();
    assertThat(lines).hasSize(3).doesNotHaveDuplicates();
    assertThat(items).isNotEmpty();
  }

  @Test
  void ingestDateFallback_acEc26() {
    assertThat(meetingDate("2026-10-03-sales-pipeline.md")).isEqualTo("2026-10-03");
    assertThat(due(one(items, task("chase Orbit Labs")))).isEqualTo("2026-10-09");
  }

  @Test
  void ingestNoDecoyItems_acEc27() {
    assertThat(items).noneMatch(task("buy hardware tokens")).noneMatch(task("remediate finding"));
  }

  @Test
  void ingestCrlfAndFrontMatterNotes_acEc28() {
    List<JsonNode> finance = fromNote("2026-10-02-finance-sync.md");
    assertThat(finance).hasSize(4).noneMatch(n -> n.get("task").asText().contains("\r"));
    assertThat(fromNote("2026-09-16-standup.md")).hasSize(2);
    assertThat(meetingDate("2026-09-16-standup.md")).isEqualTo("2026-09-16");
  }
}
