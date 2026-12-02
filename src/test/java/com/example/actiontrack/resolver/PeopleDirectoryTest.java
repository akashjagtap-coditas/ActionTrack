package com.example.actiontrack.resolver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.actiontrack.config.AppPaths;
import com.example.actiontrack.resolver.PeopleConfigLoader.InvalidPeopleConfigException;
import com.example.actiontrack.resolver.PeopleDirectory.Lookup;
import com.example.actiontrack.resolver.PeopleDirectory.Person;
import com.example.actiontrack.service.UsageException;
import com.example.actiontrack.service.Workspace;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** T-18: people config loading and owner lookup (spec §6.3, §10.1, FR-1.16, EC-32, A-17, D-8). */
class PeopleDirectoryTest {

  private static final Path PEOPLE = Path.of("src", "test", "resources", "people");

  private final PeopleConfigLoader loader = new PeopleConfigLoader();

  private PeopleDirectory nine() {
    return loader.load(PEOPLE.resolve("people-nine.yaml")).orElseThrow();
  }

  private static Person found(Lookup lookup) {
    assertThat(lookup).isInstanceOf(Lookup.Found.class);
    return ((Lookup.Found) lookup).person();
  }

  private static Path write(Path dir, String yaml) throws IOException {
    Path file = dir.resolve("people.yaml");
    Files.writeString(file, yaml, StandardCharsets.UTF_8);
    return file;
  }

  @Test
  void loadsNinePeopleWithSenderEmailsAndAliases() {
    PeopleDirectory dir = nine();
    assertThat(dir.people()).hasSize(9);
    assertThat(dir.sender()).contains("Jordan Lee");
    Person priya = dir.people().get(0);
    assertThat(priya.fullName()).isEqualTo("Priya Nair");
    assertThat(priya.email()).contains("priya.nair@example.com");
    assertThat(priya.aliases()).containsExactly("Priya N");
    assertThat(priya.first()).isEqualTo("Priya");
    assertThat(priya.last()).contains("Nair");
  }

  @ParameterizedTest
  @ValueSource(strings = {"Priya Nair", "priya nair", "PRIYA NAIR", "  Priya   Nair ", "Priya N"})
  void fullNameInAnyCaseOrAliasSelectsPriyaNair(String text) {
    assertThat(found(nine().lookup(text)).fullName()).isEqualTo("Priya Nair");
  }

  @Test
  void aliasSharedByTwoPeopleIsAmbiguous() {
    PeopleDirectory dir =
        loader.parse(
            Path.of("people.yaml"),
            """
            people:
              - name: Priya Nair
                aliases: [PN, Priya]
              - name: Paul Newman
                aliases: [pn]
            """);
    Lookup lookup = dir.lookup("PN");
    assertThat(lookup).isInstanceOf(Lookup.Ambiguous.class);
    assertThat(((Lookup.Ambiguous) lookup).candidates())
        .extracting(Person::fullName)
        .containsExactlyInAnyOrder("Priya Nair", "Paul Newman");
  }

  @Test
  void sharedFirstNameIsNotFoundWithBothCandidates() {
    Lookup lookup = nine().lookup("Priya");
    assertThat(lookup).isInstanceOf(Lookup.NotFound.class);
    assertThat(((Lookup.NotFound) lookup).candidates())
        .extracting(Person::fullName)
        .containsExactly("Priya Nair", "Priya Shah");
  }

  @Test
  void uniqueFirstNameNeverSelectsButIsSuggested() {
    Lookup lookup = nine().lookup("Sam");
    assertThat(lookup).isInstanceOf(Lookup.NotFound.class);
    assertThat(((Lookup.NotFound) lookup).candidates())
        .extracting(Person::fullName)
        .containsExactly("Sam Okafor");
  }

  @Test
  void unknownNameIsNotFoundWithoutCandidates() {
    Lookup lookup = nine().lookup("Zoe Smith");
    assertThat(lookup).isInstanceOf(Lookup.NotFound.class);
    assertThat(((Lookup.NotFound) lookup).candidates()).isEmpty();
  }

  @Test
  void missingFileIsAbsent(@TempDir Path tmp) {
    assertThat(loader.load(tmp.resolve("people.yaml"))).isEmpty();
  }

  @Test
  void missingFileGivesAnEmptyDirectoryForIngestAndList(@TempDir Path tmp) {
    Workspace ws = new Workspace(new AppPaths(tmp.toString()));
    PeopleDirectory dir = ws.peopleOrEmpty(Optional.empty());
    assertThat(dir.isEmpty()).isTrue();
    assertThat(dir.sender()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "people: [unclosed",
        "people:\n\t- name: A\n",
        "- just\n- a list\n",
        "people: not-a-list\n",
        "people:\n  - email: nobody@example.com\n",
        "people:\n  - plain string entry\n"
      })
  void invalidYamlOrWrongShapeIsRejected(String yaml, @TempDir Path tmp) throws IOException {
    Path file = write(tmp, yaml);
    assertThatThrownBy(() -> loader.load(file)).isInstanceOf(InvalidPeopleConfigException.class);
    Workspace ws = new Workspace(new AppPaths(tmp.toString()));
    assertThatThrownBy(() -> ws.peopleOrEmpty(Optional.empty()))
        .isInstanceOf(UsageException.class)
        .hasMessageContaining("people config");
  }

  @Test
  void senderIsOptional() {
    PeopleDirectory dir = loader.load(PEOPLE.resolve("people-no-sender.yaml")).orElseThrow();
    assertThat(dir.sender()).isEmpty();
    assertThat(dir.people()).hasSize(9);
  }

  @Test
  void emailIsOptional() {
    PeopleDirectory dir = loader.load(PEOPLE.resolve("people-lena-no-email.yaml")).orElseThrow();
    Person lena = found(dir.lookup("Lena Fischer"));
    assertThat(lena.email()).isEmpty();
    assertThat(lena.aliases()).isEmpty();
  }
}
