package com.example.actiontrack.parser;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.parser.OwnerPhrase.Keyword;
import com.example.actiontrack.parser.OwnerPhrase.PersonName;
import com.example.actiontrack.parser.OwnerPhraseParser.Split;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OwnerPhraseParserTest {

  private final OwnerPhraseParser parser = new OwnerPhraseParser();

  /** Owner phrase column of the spec §4.5 example table. */
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "Priya to send the revised quote to Acme by Friday | Priya | send the revised quote to Acme by Friday",
        "Priya N. to send revised quote to Acme — by Friday | Priya N. | send revised quote to Acme — by Friday",
        "@anita: audit colour contrast on the dashboard by Mon | @anita | audit colour contrast on the dashboard by Mon",
        "Anita & Rahul to agree on the component API by Wednesday | Anita & Rahul | agree on the component API by Wednesday",
        "Lena (with Priya) to collect user feedback on the prototype by 2026-09-25 | Lena | collect user feedback on the prototype by 2026-09-25",
        "Sam to cut cloud costs by 10% — proposal by 2026-10-09 | Sam | cut cloud costs by 10% — proposal by 2026-10-09",
        "Lena to run the customer survey, results due 15 October | Lena | run the customer survey, results due 15 October",
        "Karan to circulate the offsite summary tomorrow | Karan | circulate the offsite summary tomorrow",
        "Meera to demo the portal to Acme on 2026-10-14 | Meera | demo the portal to Acme on 2026-10-14",
      })
  void specExampleTable(String body, String ownerRaw, String rest) {
    Split split = parser.parse(body);

    assertThat(split.owner()).isPresent();
    assertThat(split.owner().get().raw()).isEqualTo(ownerRaw);
    assertThat(split.rest()).isEqualTo(rest);
  }

  @Test
  void noOwner() {
    Split split = parser.parse("Book the venue");

    assertThat(split.owner()).isEmpty();
    assertThat(split.rest()).isEqualTo("Book the venue");
  }

  @Test
  void initialsAndSurnames() {
    assertThat(person("Priya N. to x"))
        .isEqualTo(new PersonName("Priya N.", "Priya", Optional.of("N"), Optional.empty()));
    assertThat(person("Priya N to x"))
        .isEqualTo(new PersonName("Priya N", "Priya", Optional.of("N"), Optional.empty()));
    assertThat(person("Priya Shah to x"))
        .isEqualTo(new PersonName("Priya Shah", "Priya", Optional.empty(), Optional.of("Shah")));
    assertThat(person("Priya S. to x").initial()).contains("S");
  }

  @Test
  void ampersandGivesTwoPersonsInOrder() {
    OwnerPhrase owner = parser.parse("Anita & Rahul to agree").owner().orElseThrow();

    assertThat(owner.persons()).extracting(PersonName::first).containsExactly("Anita", "Rahul");
    assertThat(owner.persons()).extracting(PersonName::raw).containsExactly("Anita", "Rahul");
  }

  @Test
  void helper() {
    OwnerPhrase owner = parser.parse("Lena (with Priya) to collect feedback").owner().orElseThrow();

    assertThat(owner.persons()).extracting(PersonName::first).containsExactly("Lena");
    assertThat(owner.helper()).contains("Priya");
  }

  @Test
  void handlesAreCaseInsensitive() {
    assertThat(person("@anita: audit")).extracting(PersonName::first).isEqualTo("anita");
    assertThat(person("@Anita: audit")).extracting(PersonName::first).isEqualTo("anita");
    assertThat(parser.parse("@Anita: audit").owner().orElseThrow().raw()).isEqualTo("@Anita");
  }

  @Test
  void keywords() {
    assertThat(keyword("Someone to update the CRM notes")).contains(Keyword.SOMEONE);
    assertThat(keyword("TBD to write the changelog")).contains(Keyword.TBD);
    assertThat(keyword("Everyone to review the prototype")).contains(Keyword.EVERYONE);
    assertThat(keyword("Team to decide on the launch date")).contains(Keyword.TEAM);
    assertThat(keyword("Team to decide")).map(Keyword::isGroup).contains(true);
    assertThat(keyword("TBD to write")).map(Keyword::isGroup).contains(false);
  }

  @Test
  void andIsNotSplit() {
    Split split = parser.parse("Anita and Rahul to agree on the API");

    // "Anita and Rahul" is not an OWNERS phrase, so the body has no owner [A-10].
    assertThat(split.owner()).isEmpty();
  }

  @Test
  void tableOwnerCellWithoutTo() {
    OwnerPhrase owner = parser.parseCell("Anita").orElseThrow();

    assertThat(owner.persons()).extracting(PersonName::first).containsExactly("Anita");
    assertThat(parser.parseCell("Everyone").orElseThrow().keyword()).contains(Keyword.EVERYONE);
    assertThat(parser.parseCell("Priya N.").orElseThrow().persons().get(0).initial()).contains("N");
    assertThat(parser.parseCell("")).isEmpty();
    assertThat(parser.parseCell("-")).isEmpty();
  }

  private PersonName person(String body) {
    return parser.parse(body).owner().orElseThrow().persons().get(0);
  }

  private Optional<Keyword> keyword(String body) {
    return parser.parse(body).owner().orElseThrow().keyword();
  }
}
