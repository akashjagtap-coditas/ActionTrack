package com.example.actiontrack.resolver;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.parser.OwnerPhrase;
import com.example.actiontrack.parser.OwnerPhrase.PersonName;
import com.example.actiontrack.parser.OwnerPhraseParser;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * T-19: owner resolution (spec §6.2, EC-4..EC-11, D-3, A-12). The warning code follows from the
 * state: AMBIGUOUS with candidates → {@code AMBIGUOUS_OWNER}, with none → {@code UNKNOWN_OWNER}.
 */
class IdentityResolverTest {

  private static final Path PEOPLE = Path.of("src", "test", "resources", "people");

  private static final List<String> STANDUP_0902 =
      List.of("Rahul Mehta", "Sam Okafor", "Anita Desai");
  private static final List<String> BILLING_0903 =
      List.of("Karan Joshi", "Sam Okafor", "Rahul Verma", "Priya Shah");
  private static final List<String> BILLING_0929 =
      List.of("Karan Joshi", "Sam Okafor", "Rahul Verma", "Priya Shah", "Priya Nair");

  private final IdentityResolver resolver = new IdentityResolver();
  private final OwnerPhraseParser parser = new OwnerPhraseParser();
  private final PeopleDirectory nine =
      new PeopleConfigLoader().load(PEOPLE.resolve("people-nine.yaml")).orElseThrow();
  private final PeopleDirectory noConfig = PeopleDirectory.empty(Path.of("people.yaml"));

  private OwnerPhrase owner(String body) {
    return parser.parse(body).owner().orElseThrow();
  }

  private PersonName person(String body) {
    OwnerPhrase phrase = owner(body);
    assertThat(phrase.keyword()).isEmpty();
    assertThat(phrase.persons()).hasSize(1);
    return phrase.persons().get(0);
  }

  private OwnerResolution resolve(String body, List<String> attendees, PeopleDirectory dir) {
    return resolver.resolve(person(body), attendees, dir);
  }

  private static String warning(OwnerResolution r) {
    if (r instanceof OwnerResolution.Ambiguous a) {
      return a.candidates().isEmpty() ? "UNKNOWN_OWNER" : "AMBIGUOUS_OWNER";
    }
    return null;
  }

  @Test
  void missingOwnerIsNone() {
    assertThat(parser.parse("Book the venue").owner()).isEmpty();
    assertThat(resolver.resolveKeyword(Optional.empty())).isInstanceOf(OwnerResolution.None.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"Someone to book the venue", "TBD to book the venue"})
  void someoneAndTbdAreNone(String body) {
    assertThat(resolver.resolveKeyword(Optional.of(owner(body))))
        .isInstanceOf(OwnerResolution.None.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"Everyone to review the plan", "Team to review the plan"})
  void everyoneAndTeamAreGroup(String body) {
    assertThat(resolver.resolveKeyword(Optional.of(owner(body))))
        .isInstanceOf(OwnerResolution.Group.class);
  }

  @Test
  void singleAttendeeMatchResolvesRahulByMeeting() {
    String body = "Rahul to review the schema mapping doc";
    assertThat(resolve(body, STANDUP_0902, nine))
        .isEqualTo(new OwnerResolution.Resolved("Rahul Mehta"));
    assertThat(resolve(body, BILLING_0903, nine))
        .isEqualTo(new OwnerResolution.Resolved("Rahul Verma"));
  }

  @Test
  void initialPicksBetweenTwoPriyaAttendees() {
    assertThat(resolve("Priya N. to notify customers", BILLING_0929, nine))
        .isEqualTo(new OwnerResolution.Resolved("Priya Nair"));
    assertThat(resolve("Priya S. to run the invoice rounding tests", BILLING_0929, nine))
        .isEqualTo(new OwnerResolution.Resolved("Priya Shah"));
  }

  @Test
  void surnamePicksBetweenTwoPriyaAttendees() {
    assertThat(resolve("Priya Shah to run the tests", BILLING_0929, nine))
        .isEqualTo(new OwnerResolution.Resolved("Priya Shah"));
  }

  @Test
  void twoMatchingAttendeesAreAmbiguousWithBoth() {
    OwnerResolution r = resolve("Priya to sign off the cutover checklist", BILLING_0929, nine);
    assertThat(r).isInstanceOf(OwnerResolution.Ambiguous.class);
    assertThat(((OwnerResolution.Ambiguous) r).candidates())
        .containsExactlyInAnyOrder("Priya Shah", "Priya Nair");
    assertThat(warning(r)).isEqualTo("AMBIGUOUS_OWNER");
  }

  @Test
  void noAttendeesFallsBackToPeopleConfig() {
    assertThat(resolve("Sam to rotate the staging credentials", List.of(), nine))
        .isEqualTo(new OwnerResolution.Resolved("Sam Okafor"));
    OwnerResolution rahul = resolve("Rahul to rebase the feature branch", List.of(), nine);
    assertThat(rahul).isInstanceOf(OwnerResolution.Ambiguous.class);
    assertThat(((OwnerResolution.Ambiguous) rahul).candidates())
        .containsExactlyInAnyOrder("Rahul Mehta", "Rahul Verma");
    assertThat(warning(rahul)).isEqualTo("AMBIGUOUS_OWNER");
  }

  @Test
  void attendeesNotMatchingFallBackToPeopleConfig() {
    assertThat(resolve("Meera to book the call", STANDUP_0902, nine))
        .isEqualTo(new OwnerResolution.Resolved("Meera Iyer"));
  }

  @Test
  void aliasMatchesWholePhraseInPeopleConfig() {
    PeopleDirectory dir =
        new PeopleConfigLoader()
            .parse(
                Path.of("people.yaml"),
                """
                people:
                  - name: Priya Nair
                    aliases: [Pri]
                  - name: Priya Shah
                """);
    PersonName pri = PersonName.ofFirst("Pri", "Pri");
    assertThat(resolver.resolve(pri, List.of(), dir))
        .isEqualTo(new OwnerResolution.Resolved("Priya Nair"));
    assertThat(resolve("Priya N to send the quote", List.of(), nine))
        .isEqualTo(new OwnerResolution.Resolved("Priya Nair"));
  }

  @Test
  void nobodyMatchesIsAmbiguousWithZeroCandidates() {
    OwnerResolution withConfig = resolve("Zoe to write the minutes", STANDUP_0902, nine);
    assertThat(withConfig).isEqualTo(new OwnerResolution.Ambiguous(List.of()));
    assertThat(warning(withConfig)).isEqualTo("UNKNOWN_OWNER");

    for (String body : List.of("Sam to rotate the staging credentials", "Rahul to rebase it")) {
      OwnerResolution r = resolve(body, List.of(), noConfig);
      assertThat(r).isEqualTo(new OwnerResolution.Ambiguous(List.of()));
      assertThat(warning(r)).isEqualTo("UNKNOWN_OWNER");
    }
  }

  @Test
  void handleResolvesCaseInsensitively() {
    assertThat(resolve("@anita: audit colour contrast on the dashboard", STANDUP_0902, nine))
        .isEqualTo(new OwnerResolution.Resolved("Anita Desai"));
    assertThat(resolve("@Anita: audit colour contrast", List.of(), nine))
        .isEqualTo(new OwnerResolution.Resolved("Anita Desai"));
  }

  @Test
  void otherMeetingsAttendeesAreNeverConsulted() {
    // Same phrase, same config: only this note's attendee list decides (A-12).
    String body = "Rahul to fix the bug";
    assertThat(resolve(body, STANDUP_0902, nine)).isEqualTo(resolve(body, STANDUP_0902, nine));
    assertThat(resolve(body, List.of("Rahul Verma"), nine))
        .isEqualTo(new OwnerResolution.Resolved("Rahul Verma"));
  }
}
