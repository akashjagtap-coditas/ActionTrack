package com.example.actiontrack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.actiontrack.config.AppPaths;
import com.example.actiontrack.mail.Draft;
import com.example.actiontrack.mail.FakeMailDraftPort;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import com.example.actiontrack.support.M6SampleDb;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** T-39: {@link FollowupService} with {@link FakeMailDraftPort} (spec §9.1). */
class FollowupServiceTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 10, 15);

  @TempDir Path dir;

  private Path db;
  private FakeMailDraftPort port;

  @BeforeEach
  void setUp() {
    db = M6SampleDb.copyTo(dir);
    port = new FakeMailDraftPort();
  }

  private FollowupService service(FakeMailDraftPort p) {
    return new FollowupService(
        new Workspace(new AppPaths(dir.toString())), new TodayProvider(M6SampleDb.CLOCK), p);
  }

  private FollowupResult followup(String owner, Path people) {
    return service(port)
        .followup(
            new FollowupService.Request(
                owner, Optional.of(TODAY), Optional.of(db), Optional.of(people)));
  }

  private List<Long> ids(String where) {
    try (Database d = DatabaseProvider.open(db)) {
      return d.jdbc()
          .sql(
              "SELECT i.id FROM action_item i LEFT JOIN person p ON p.id = i.owner_person_id WHERE "
                  + where
                  + " ORDER BY i.id")
          .query(Long.class)
          .list();
    }
  }

  @Test
  void includesOnlyResolvedOpenItemsOfThatPerson() {
    FollowupResult r = followup("Rahul Verma", M6SampleDb.PEOPLE_NINE);

    List<Long> expected =
        ids("i.owner_state = 'RESOLVED' AND p.full_name = 'Rahul Verma' AND i.status = 'OPEN'");
    assertThat(expected).isNotEmpty();
    assertThat(r.itemIds()).containsExactlyInAnyOrderElementsOf(expected);
    assertThat(r.fullName()).isEqualTo("Rahul Verma");
    assertThat(port.saved()).hasSize(1);
    Draft d = port.saved().get(0);
    assertThat(d.to()).isEqualTo("rahul.verma@example.com");
    assertThat(d.body())
        .doesNotContain("rebase the feature branch")
        .doesNotContain("prepare the architecture overview")
        .doesNotContain("open the repo access request");
  }

  @Test
  void lastFollowupIsSetOnlyOnIncludedItems() {
    FollowupResult r = followup("Rahul Verma", M6SampleDb.PEOPLE_NINE);

    assertThat(ids("i.last_followup_on = '2026-10-15'"))
        .containsExactlyInAnyOrderElementsOf(r.itemIds());
    assertThat(ids("i.last_followup_on IS NOT NULL")).hasSameSizeAs(r.itemIds());
  }

  @Test
  void failingSaveChangesNothingInTheDatabase() throws Exception {
    byte[] before = Files.readAllBytes(db);
    FollowupService failing = service(new FakeMailDraftPort().failing());

    assertThatThrownBy(() ->
            failing.followup(
                new FollowupService.Request(
                    "Rahul Verma",
                    Optional.of(TODAY),
                    Optional.of(db),
                    Optional.of(M6SampleDb.PEOPLE_NINE))))
        .isInstanceOf(RuntimeException.class);
    assertThat(ids("i.last_followup_on IS NOT NULL")).isEmpty();
    assertThat(Files.readAllBytes(db)).isEqualTo(before);
  }

  @Test
  void missingConfigIsAUsageErrorNamingThePath() {
    Path missing = dir.resolve("nope.yaml");
    assertThatThrownBy(() -> followup("Sam Okafor", missing))
        .isInstanceOf(UsageException.class)
        .hasMessageContaining("people config not found at")
        .hasMessageContaining("nope.yaml");
    assertThat(port.saved()).isEmpty();
  }

  @Test
  void unknownAmbiguousAndFirstNameOnlyAreNotFoundWithCandidates() {
    assertThatThrownBy(() -> followup("Zed", M6SampleDb.PEOPLE_NINE))
        .isInstanceOf(NotFoundException.class)
        .hasMessageContaining("no person named 'Zed'");
    assertThatThrownBy(() -> followup("Priya", M6SampleDb.PEOPLE_NINE))
        .isInstanceOf(NotFoundException.class)
        .hasMessageContaining("Priya Nair, Priya Shah");
    assertThatThrownBy(() -> followup("Sam", M6SampleDb.PEOPLE_NINE))
        .isInstanceOf(NotFoundException.class)
        .hasMessageContaining("Sam Okafor");
    assertThat(port.saved()).isEmpty();
  }

  @Test
  void noOpenItemsIsNothingToFollowUpEvenWithoutEmail() throws Exception {
    Path people = dir.resolve("people.yaml");
    Files.writeString(
        people,
        Files.readString(M6SampleDb.PEOPLE_NINE)
            + "  - name: Zoe Park\n"
            + "  - name: Yan Li\n"
            + "    email: yan.li@example.com\n");

    FollowupResult zoe = followup("Zoe Park", people);
    FollowupResult yan = followup("Yan Li", people);

    assertThat(zoe.nothingToFollowUp()).isTrue();
    assertThat(yan.nothingToFollowUp()).isTrue();
    assertThat(port.saved()).isEmpty();
  }

  @Test
  void openItemsButNoEmailIsNotFoundNamingThePerson() {
    Path lena = M6SampleDb.PEOPLE_DIR.resolve("people-lena-no-email.yaml");
    assertThatThrownBy(() -> followup("Lena Fischer", lena))
        .isInstanceOf(NotFoundException.class)
        .hasMessageContaining("Lena Fischer has open items but no email");
    assertThat(port.saved()).isEmpty();
  }
}
