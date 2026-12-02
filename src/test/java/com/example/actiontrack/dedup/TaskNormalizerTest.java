package com.example.actiontrack.dedup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * T-20: task normalisation against the reference set (spec §7.1, AC-EC-1, AC-EC-2). Task texts are
 * the cleaned texts of the mentions in {@code notes/} (owner and due phrase removed, §4.5).
 */
class TaskNormalizerTest {

  static Stream<Arguments> acEc1Rows() {
    return Stream.of(
        row(
            1,
            "send revised quote to acme",
            "send the revised quote to Acme",
            "send revised quote to Acme",
            "send the revised quote to Acme"),
        row(2, "share updated wireframes", "share updated wireframes", "share updated wireframes"),
        row(
            3,
            "confirm cloud budget with finance",
            "confirm cloud budget with finance",
            "confirm cloud budget with finance",
            "confirm cloud budget with finance"),
        row(
            4,
            "set up staging environment",
            "set up the staging environment",
            "set up the staging environment"),
        row(5, "fix pagination bug", "fix the pagination bug", "fix the pagination bug"),
        row(
            6,
            "export last quarter invoices",
            "export last quarter invoices",
            "export last quarter invoices"),
        row(
            7,
            "review schema mapping doc",
            "review the schema mapping doc",
            "review the schema mapping doc"),
        row(
            8,
            "send acme procurement form",
            "send Acme the procurement form",
            "send Acme the procurement form"),
        row(
            9,
            "book renewal call with acme s cto",
            "book the renewal call with Acme's CTO",
            "book the renewal call with Acme's CTO",
            "book the renewal call with Acme's CTO"),
        row(
            10,
            "finalise welcome email copy",
            "finalise the welcome-email copy",
            "finalise the welcome-email copy",
            "finalise the welcome-email copy"),
        row(
            11,
            "write acceptance tests for signup flow",
            "write acceptance tests for the signup flow",
            "write acceptance tests for the signup flow"),
        row(
            12,
            "collect 5 customer quotes for landing page",
            "collect 5 customer quotes for the landing page",
            "collect 5 customer quotes for the landing page"),
        row(13, "estimate sso work", "estimate the SSO work", "estimate SSO work"),
        row(
            14,
            "approve q4 cloud spend",
            "approve the Q4 cloud spend",
            "approve the Q4 cloud spend"),
        row(
            15,
            "freeze invoice edits from 9 oct",
            "freeze invoice edits from 9 Oct",
            "freeze invoice edits from 9 Oct"),
        row(
            16,
            "notify customers about maintenance window",
            "notify customers about the maintenance window",
            "notify customers about the maintenance window"),
        row(
            17,
            "deploy beta to staging",
            "deploy the beta to staging",
            "deploy the beta to staging",
            "deploy the beta to staging"),
        row(
            18,
            "prepare renewal one pager",
            "prepare the renewal one-pager",
            "prepare the renewal one-pager"));
  }

  private static Arguments row(int no, String key, String... mentions) {
    return Arguments.of(no, key, List.of(mentions));
  }

  @ParameterizedTest(name = "AC-EC-1 row {0}")
  @MethodSource("acEc1Rows")
  void everyMentionOfARowGivesOneKey(int row, String expectedKey, List<String> mentions) {
    assertThat(mentions).hasSizeGreaterThanOrEqualTo(2);
    assertThat(mentions.stream().map(TaskNormalizer::key).distinct())
        .as("row %d", row)
        .containsExactly(expectedKey);
  }

  static Stream<Arguments> acEc2Pairs() {
    return Stream.of(
        Arguments.of("share first wireframes", "share updated wireframes"),
        Arguments.of("ask Acme for their procurement contact", "send Acme the procurement form"),
        Arguments.of(
            "pull Acme's usage report for the last 6 months", "share the usage report with Meera"),
        Arguments.of(
            "collect 5 customer quotes for the landing page", "publish the customer quotes"),
        Arguments.of("estimate SSO work", "start SSO spike"),
        Arguments.of("demo the portal to Acme on 2026-10-14", "follow up on the demo"));
  }

  @ParameterizedTest(name = "AC-EC-2: {0} / {1}")
  @MethodSource("acEc2Pairs")
  void everyAcEc2PairGivesDifferentKeys(String a, String b) {
    assertThat(TaskNormalizer.key(a)).isNotEqualTo(TaskNormalizer.key(b));
  }

  @Test
  void dashesApostrophesPercentArticlesAndCaseAreIgnored() {
    assertThat(TaskNormalizer.key("Send the revised quote to Acme —"))
        .isEqualTo(TaskNormalizer.key("send revised quote to acme"))
        .isEqualTo("send revised quote to acme");
    assertThat(TaskNormalizer.key("Acme’s CTO")).isEqualTo(TaskNormalizer.key("Acme's cto"));
    assertThat(TaskNormalizer.key("Acme‘s CTO")).isEqualTo(TaskNormalizer.key("Acme's cto"));
    assertThat(TaskNormalizer.key("cut cloud costs by 10% — proposal"))
        .isEqualTo("cut cloud costs by 10 proposal");
    assertThat(TaskNormalizer.key("A plan for an Offsite – THE agenda"))
        .isEqualTo("plan for offsite agenda");
    assertThat(TaskNormalizer.key("  many   spaces\there ")).isEqualTo("many spaces here");
  }

  @Test
  void articlesInsideWordsAreKept() {
    assertThat(TaskNormalizer.key("theme an anthem")).isEqualTo("theme anthem");
  }

  @Test
  void helperSuffixStaysPartOfTheKey() {
    assertThat(TaskNormalizer.key("collect user feedback on the prototype (with Priya)"))
        .isEqualTo("collect user feedback on prototype with priya");
  }
}
