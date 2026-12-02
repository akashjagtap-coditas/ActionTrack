package com.example.actiontrack.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.SampleSet;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import picocli.CommandLine;
import picocli.CommandLine.IFactory;

/** T-33 (table), T-34 (JSON) and T-45 (sample-set filters) for {@code list}. */
@SpringBootTest
@Import(FixedClockConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ListCommandTest {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  @Autowired IFactory factory;

  private CliRunner cli;
  private Path db;
  private Path formsDb;

  @BeforeAll
  void setUp() throws Exception {
    cli = new CliRunner(factory);
    Path dir = Files.createTempDirectory("at-list");
    db = dir.resolve("sample.db");
    SampleSet.ingest(cli, db);

    // owner/due display forms not present in the sample set: unknown owner, unresolved due
    Path forms = Files.createDirectories(dir.resolve("forms"));
    Files.copy(
        Path.of("src/test/resources/fixtures/invalid-due/2026-09-20-planning.md"),
        forms.resolve("2026-09-20-planning.md"));
    Files.writeString(
        forms.resolve("2026-09-21-misc.md"),
        "# Meeting: Misc\nDate: 2026-09-21\nAttendees: Sam Okafor\n\n- [ ] Zed to water the plants\n");
    formsDb = dir.resolve("forms.db");
    Result r =
        cli.run(
            "ingest",
            forms.toString(),
            "--db",
            formsDb.toString(),
            "--people",
            SampleSet.peopleNine().toString());
    assertThat(r.exitCode()).as(r.err()).isZero();
  }

  private Result list(Path database, String... extra) {
    List<String> args = new ArrayList<>(List.of("list", "--db", database.toString()));
    args.addAll(List.of("--people", SampleSet.peopleNine().toString()));
    args.addAll(Arrays.asList(extra));
    return cli.run(args.toArray(String[]::new));
  }

  private static List<String> rows(Result r) {
    return r.out().lines().skip(1).toList();
  }

  private static List<Long> tableIds(Result r) {
    return rows(r).stream().map(l -> Long.parseLong(l.strip().split("\\s+")[0])).toList();
  }

  private static JsonNode json(Result r) throws Exception {
    return MAPPER.readTree(r.out());
  }

  // ---- T-33 table ----

  @Test
  void tableHeaderHasTheSixColumns() {
    Result r = list(db, "--today", "2026-10-15");
    assertThat(r.exitCode()).isZero();
    assertThat(r.out().lines().findFirst().orElseThrow().split("\\s{2,}"))
        .containsExactly("ID", "STATUS", "OWNER", "DUE", "TASK", "SOURCE");
  }

  @Test
  void tableOwnerColumnForms() {
    String all = list(db, "--all", "--today", "2026-10-15").out();
    assertThat(all)
        .contains("Rahul Verma")
        .containsPattern("Priya\\? \\(Priya (Nair|Shah) \\| Priya (Nair|Shah)\\)")
        .contains("Everyone (group)")
        .contains("Someone (none)");
    String forms = list(formsDb, "--all", "--today", "2026-10-15").out();
    assertThat(forms).contains("Zed? (unknown)");
  }

  @Test
  void tableDueColumnForms() {
    String all = list(db, "--all", "--today", "2026-10-15").out();
    assertThat(all)
        .containsPattern("share the VPN guide")
        .containsPattern("\\s-\\s{2,}share the VPN");
    String forms = list(formsDb, "--all", "--today", "2026-10-15").out();
    assertThat(forms).contains("? (31 Sep)").contains("? (next sprint)");
  }

  @Test
  void tableDefaultHasNoDoneRowsAndLatestSource_acFr21() {
    Result r = list(db, "--today", "2026-10-15");
    assertThat(rows(r)).noneMatch(l -> l.matches("\\s*\\d+\\s+done\\s.*"));
    assertThat(rows(r))
        .filteredOn(l -> l.contains("share updated wireframes"))
        .singleElement()
        .satisfies(l -> assertThat(l).endsWith("2026-09-22-quote-portal-weekly.md"));
  }

  @Test
  void tableOverdueVersusOpen_acFr23() {
    Result r = list(db, "--today", "2026-10-15");
    assertThat(rows(r))
        .filteredOn(l -> l.contains("patch the outdated express dependency"))
        .singleElement()
        .satisfies(l -> assertThat(l).contains("overdue"));
    assertThat(rows(r))
        .filteredOn(l -> l.contains("enable MFA"))
        .singleElement()
        .satisfies(l -> assertThat(l).matches("\\s*\\d+\\s+open\\s.*"));
  }

  @Test
  void tableNoMatch_acFr211() {
    Result r = list(db, "--owner", "Nobody Known");
    assertThat(r.exitCode()).isZero();
    assertThat(r.out()).isEqualTo("No items match.\n");
  }

  @Test
  void tableUsageErrorsExit2() {
    assertThat(list(db, "--status", "open", "--all").exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(list(db, "--today", "15-10-2026").exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(list(db, "--due-before", "2026/10/15").exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(list(db, "--status", "later").exitCode()).isEqualTo(ExitCodes.USAGE);
  }

  // ---- T-34 JSON ----

  @Test
  void jsonSameItemsAndOrderAsTable() throws Exception {
    Result table = list(db, "--all", "--today", "2026-10-15");
    JsonNode arr = json(list(db, "--all", "--today", "2026-10-15", "--json"));
    assertThat(arr.isArray()).isTrue();
    List<Long> ids = new ArrayList<>();
    arr.forEach(n -> ids.add(n.get("id").asLong()));
    assertThat(ids).isEqualTo(tableIds(table));
  }

  @Test
  void jsonKeyOrderAsInSpec() throws Exception {
    JsonNode first = json(list(db, "--all", "--json")).get(0);
    List<String> keys = new ArrayList<>();
    first.fieldNames().forEachRemaining(keys::add);
    assertThat(keys)
        .containsExactly(
            "id",
            "status",
            "owner",
            "due",
            "dueRaw",
            "task",
            "source",
            "closedManually",
            "lastFollowup",
            "mentions");
    List<String> ownerKeys = new ArrayList<>();
    first.get("owner").fieldNames().forEachRemaining(ownerKeys::add);
    assertThat(ownerKeys).containsExactly("state", "name", "raw", "candidates");
  }

  @Test
  void jsonAcmeQuoteHasThreeMentions_acFr29() throws Exception {
    JsonNode arr = json(list(db, "--all", "--json", "--owner", "Priya Nair"));
    JsonNode quote = null;
    for (JsonNode n : arr) {
      if (n.get("task").asText().contains("revised quote")) {
        quote = n;
      }
    }
    assertThat(quote).isNotNull();
    assertThat(quote.get("mentions")).hasSize(3);
    for (JsonNode m : quote.get("mentions")) {
      List<String> keys = new ArrayList<>();
      m.fieldNames().forEachRemaining(keys::add);
      assertThat(keys).containsExactly("file", "meetingDate", "line", "checked");
    }
    assertThat(quote.get("lastFollowup").isNull()).isTrue();
  }

  @Test
  void jsonNoMatchIsEmptyArray() throws Exception {
    Result r = list(db, "--owner", "Nobody Known", "--json");
    assertThat(r.exitCode()).isZero();
    assertThat(json(r).isArray()).isTrue();
    assertThat(json(r)).isEmpty();
    assertThat(r.out().strip()).isEqualTo("[]");
  }

  // ---- T-45 sample-set filters (AC-FR-2.4 to 2.8, --today 2026-10-15) ----

  private List<JsonNode> sample(String... extra) throws Exception {
    List<String> args = new ArrayList<>(Arrays.asList(extra));
    args.addAll(List.of("--json", "--today", "2026-10-15"));
    List<JsonNode> items = new ArrayList<>();
    json(list(db, args.toArray(String[]::new))).forEach(items::add);
    return items;
  }

  private static String ownerName(JsonNode n) {
    return n.get("owner").get("name").asText(null);
  }

  @Test
  void sampleSetOwnerPriyaShah_acFr24() throws Exception {
    List<JsonNode> rows = sample("--owner", "Priya Shah", "--all");
    assertThat(rows).isNotEmpty().allMatch(n -> "Priya Shah".equals(ownerName(n)));
  }

  @Test
  void sampleSetOwnerNoneAndAmbiguous_acFr25() throws Exception {
    List<JsonNode> none = sample("--owner", "none", "--all");
    assertThat(none)
        .isNotEmpty()
        .allMatch(n -> List.of("none", "group").contains(n.get("owner").get("state").asText()));
    List<String> raws = none.stream().map(n -> n.get("owner").get("raw").asText("")).toList();
    assertThat(raws).contains("Someone", "Everyone", "Team");
    assertThat(list(db, "--owner", "ambiguous", "--all").out())
        .contains("Priya? (Priya Nair | Priya Shah)")
        .contains("Rahul? (Rahul Mehta | Rahul Verma)");
  }

  @Test
  void sampleSetStatusCounts_acFr26() throws Exception {
    List<JsonNode> open = sample("--status", "open");
    List<JsonNode> done = sample("--status", "done");
    List<JsonNode> overdue = sample("--status", "overdue");
    List<JsonNode> all = sample("--all");
    assertThat(open).anyMatch(n -> n.get("status").asText().equals("overdue"));
    assertThat(open).noneMatch(n -> n.get("status").asText().equals("done"));
    assertThat(done).isNotEmpty().allMatch(n -> n.get("status").asText().equals("done"));
    assertThat(overdue)
        .isNotEmpty()
        .allMatch(n ->
            n.get("status").asText().equals("overdue")
                && n.get("due").asText().compareTo("2026-10-15") < 0);
    assertThat(all).hasSize(open.size() + done.size());
  }

  @Test
  void sampleSetDueBefore_acFr27() throws Exception {
    List<JsonNode> rows = sample("--due-before", "2026-10-15", "--all");
    assertThat(rows)
        .isNotEmpty()
        .allMatch(n -> !n.get("due").isNull() && n.get("due").asText().compareTo("2026-10-15") < 0);
    assertThat(rows).noneMatch(n -> n.get("task").asText().contains("ledger"));
    assertThat(sample("--all"))
        .anyMatch(n ->
            n.get("task").asText().contains("ledger")
                && "2026-10-15".equals(n.get("due").asText()));
  }

  @Test
  void sampleSetCombinedRahulVermaOverdue_acFr28() throws Exception {
    List<JsonNode> rows = sample("--owner", "Rahul Verma", "--status", "overdue");
    assertThat(rows)
        .isNotEmpty()
        .allMatch(n ->
            "Rahul Verma".equals(ownerName(n))
                && n.get("status").asText().equals("overdue")
                && n.get("due").asText().compareTo("2026-10-15") < 0);
    assertThat(rows).noneMatch(n -> n.get("task").asText().contains("migration runbook"));
  }

  @Test
  void jsonUsesLfLineEndingsOnly() {
    CommandLine cl = CommandLineBuilder.build(factory);
    StringWriter out = new StringWriter();
    cl.setOut(new PrintWriter(out, true));
    cl.setErr(new PrintWriter(new StringWriter(), true));
    int code =
        cl.execute(
            "list", "--json", "--db", db.toString(), "--people", SampleSet.peopleNine().toString());
    assertThat(code).isZero();
    assertThat(out.toString()).contains("\n").doesNotContain("\r");
  }
}
