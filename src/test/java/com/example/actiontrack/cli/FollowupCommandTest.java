package com.example.actiontrack.cli;

import static com.example.actiontrack.support.SampleSet.one;
import static com.example.actiontrack.support.SampleSet.owner;
import static com.example.actiontrack.support.SampleSet.task;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.support.CliRunner;
import com.example.actiontrack.support.CliRunner.Result;
import com.example.actiontrack.support.FixedClockConfig;
import com.example.actiontrack.support.M6SampleDb;
import com.example.actiontrack.support.SampleSet;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.FileSystemUtils;
import picocli.CommandLine.IFactory;

/** T-40: {@code followup} end to end with the real file adapter (spec §10.2). */
@SpringBootTest
@Import(FixedClockConfig.class)
class FollowupCommandTest {

  static final Path WORK;

  static {
    try {
      WORK = Files.createTempDirectory("at-followup");
      Files.copy(SampleSet.peopleNine(), WORK.resolve("people.yaml"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @DynamicPropertySource
  static void workingDir(DynamicPropertyRegistry r) {
    r.add("actiontrack.working-dir", WORK::toString);
  }

  @Autowired IFactory factory;

  private CliRunner cli;
  private Path db;
  private final Path drafts = WORK.resolve("drafts");

  @BeforeEach
  void setUp() throws IOException {
    cli = new CliRunner(factory);
    FileSystemUtils.deleteRecursively(drafts);
    db = M6SampleDb.copyTo(Files.createTempDirectory(WORK, "db"));
  }

  private Result followup(String... args) {
    List<String> all = new ArrayList<>(List.of("followup"));
    all.addAll(Arrays.asList(args));
    all.addAll(List.of("--db", db.toString()));
    return cli.run(all.toArray(String[]::new));
  }

  private List<Path> draftFiles() throws IOException {
    if (!Files.exists(drafts)) {
      return List.of();
    }
    try (Stream<Path> s = Files.list(drafts)) {
      return s.toList();
    }
  }

  private List<JsonNode> all() {
    return SampleSet.listJson(
        cli, db, WORK.resolve("people.yaml"), "--all", "--today", "2026-10-15");
  }

  @Test
  void aliasSelectsPriyaNair_acFr41() {
    Result r = followup("Priya N", "--today", "2026-10-15");
    assertThat(r.exitCode()).as(r.err()).isZero();
    assertThat(r.out()).startsWith("Draft written to drafts/priya-nair-2026-10-15.md");
    assertThat(r.out()).contains("To: priya.nair@example.com");
  }

  @Test
  void rahulVermaDraftFileStdoutAndOverwrite_acFr42to45() throws Exception {
    Result r = followup("Rahul Verma", "--today", "2026-10-15");

    assertThat(r.exitCode()).as(r.err()).isZero();
    Path file = drafts.resolve("rahul-verma-2026-10-15.md");
    String text = Files.readString(file, StandardCharsets.UTF_8);
    assertThat(text)
        .startsWith(
            "To: rahul.verma@example.com\nSubject: Open action items – Rahul Verma –"
                + " 2026-10-15\n\nHi Rahul,\n");
    assertThat(text.indexOf("\nOverdue\n")).isLessThan(text.indexOf("\nOpen\n"));
    assertThat(text).endsWith("Thanks,\nJordan Lee");
    assertThat(r.out())
        .contains("Draft written to drafts/rahul-verma-2026-10-15.md")
        .contains(text);

    // no done item, no Rahul Mehta item, no ambiguous "Rahul" item
    List<JsonNode> items = all();
    items.stream()
        .filter(n ->
            n.get("status").asText().equals("done")
                || owner("Rahul Mehta").test(n)
                || n.get("owner").get("state").asText().equals("ambiguous"))
        .forEach(n -> assertThat(text).doesNotContain("- " + n.get("task").asText() + " —"));

    Result again = followup("Rahul Verma", "--today", "2026-10-15");
    assertThat(again.exitCode()).isZero();
    assertThat(draftFiles()).containsExactly(file);
  }

  @Test
  void lastFollowupOnlyOnIncludedItems_acFr48() {
    Result r = followup("Rahul Verma", "--today", "2026-10-15");
    assertThat(r.exitCode()).isZero();

    for (JsonNode n : all()) {
      boolean included = owner("Rahul Verma").test(n) && !n.get("status").asText().equals("done");
      if (included) {
        assertThat(n.get("lastFollowup").asText()).isEqualTo("2026-10-15");
      } else {
        assertThat(n.get("lastFollowup").isNull()).as(n.get("task").asText()).isTrue();
      }
    }
  }

  @Test
  void samDraftShowsNoDueDate_acEc12() {
    Result r = followup("Sam Okafor", "--today", "2026-10-15");
    assertThat(r.exitCode()).as(r.err()).isZero();
    assertThat(r.out()).contains("- share the VPN guide — no due date —");
  }

  @Test
  void allDonePersonHasNothingToFollowUp_acEc31() throws Exception {
    Path people = WORK.resolve("people-plus.yaml");
    Files.writeString(
        people,
        Files.readString(SampleSet.peopleNine())
            + "  - name: Zoe Park\n    email: zoe.park@example.com\n");

    Result r = followup("Zoe Park", "--today", "2026-10-15", "--people", people.toString());

    assertThat(r.exitCode()).isZero();
    assertThat(r.out().strip()).isEqualTo("Nothing to follow up for Zoe Park: no open items.");
    assertThat(draftFiles()).isEmpty();
  }

  @Test
  void ambiguousAndUnknownExit3_acEc32() throws Exception {
    Result priya = followup("Priya");
    assertThat(priya.exitCode()).isEqualTo(ExitCodes.NOT_FOUND);
    assertThat(priya.err().strip())
        .isEqualTo(
            "actiontrack: 'Priya' matches more than one person: Priya Nair, Priya Shah. Use the"
                + " full name.");
    Result zed = followup("Zed");
    assertThat(zed.exitCode()).isEqualTo(ExitCodes.NOT_FOUND);
    assertThat(zed.err().strip())
        .isEqualTo(
            "actiontrack: no person named 'Zed' in ./people.yaml. Use a full name or alias from"
                + " that file.");
    assertThat(draftFiles()).isEmpty();
  }

  @Test
  void noEmailExits3_acEc33() throws Exception {
    Result r =
        followup(
            "Lena Fischer", "--people", SampleSet.people("people-lena-no-email.yaml").toString());
    assertThat(r.exitCode()).isEqualTo(ExitCodes.NOT_FOUND);
    assertThat(r.err()).contains("Lena Fischer has open items but no email in");
    assertThat(draftFiles()).isEmpty();
  }

  @Test
  void missingConfigExits2NamingThePath_acEc36() throws Exception {
    Path empty = Files.createTempDirectory("at-noconfig");
    Result r = followup("Sam Okafor", "--people", empty.resolve("people.yaml").toString());
    assertThat(r.exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(r.err())
        .contains("people config not found at")
        .contains("people.yaml")
        .contains("Create it or pass --people <path>.");
    assertThat(draftFiles()).isEmpty();
  }

  @Test
  void badTodayExits2() {
    Result r = followup("Rahul Verma", "--today", "15-10-2026");
    assertThat(r.exitCode()).isEqualTo(ExitCodes.USAGE);
    assertThat(r.err().strip())
        .isEqualTo("actiontrack: '15-10-2026' is not a date; use YYYY-MM-DD.");
  }

  @Test
  void crmNotesWithNoOwnerIsInNoFollowup_acEc4() {
    one(all(), task("update the CRM notes"));
    for (String person : List.of("Karan Joshi", "Meera Iyer", "Lena Fischer")) {
      Result r = followup(person, "--today", "2026-10-15");
      assertThat(r.out()).doesNotContain("update the CRM notes");
    }
  }
}
