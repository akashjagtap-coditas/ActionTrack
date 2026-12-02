package com.example.actiontrack.mail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** T-37: owner slug for the draft file name (spec §9.3). */
class OwnerSlugTest {

  @ParameterizedTest(name = "{0} -> {1}")
  @CsvSource(
      delimiter = '|',
      textBlock =
          """
          Rahul Verma            | rahul-verma
          Priya Nair             | priya-nair
          José Núñez             | jose-nunez
          Zoë Ångström           | zoe-angstrom
          Anne--Marie  O'Neil    | anne-marie-o-neil
          '  -Sam Okafor-  '     | sam-okafor
          LENA FISCHER           | lena-fischer
          """)
  void slug(String fullName, String expected) {
    assertThat(OwnerSlug.of(fullName)).isEqualTo(expected);
  }
}
