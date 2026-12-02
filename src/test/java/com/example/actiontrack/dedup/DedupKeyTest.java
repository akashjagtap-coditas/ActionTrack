package com.example.actiontrack.dedup;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** T-21: owner keys and the {@code (owner_key, task_key)} pair (spec §7.2, EC-3, EC-6). */
class DedupKeyTest {

  private static List<String> key(String ownerKey, String task) {
    return List.of(ownerKey, TaskNormalizer.key(task));
  }

  @Test
  void resolvedOwner() {
    assertThat(DedupKey.resolved(7)).isEqualTo("P:7");
  }

  @Test
  void ambiguousWithFirstNameOnly() {
    assertThat(DedupKey.ambiguous("Priya", Optional.empty(), List.of(2L, 1L)))
        .isEqualTo("A:priya:1,2");
  }

  @Test
  void ambiguousWithInitialOrSurname() {
    assertThat(DedupKey.ambiguous("Priya", Optional.of("N"), List.of(3L))).isEqualTo("A:priya.n:3");
    assertThat(DedupKey.ambiguous("Priya", Optional.of("Nair"), List.of(3L, 4L)))
        .isEqualTo("A:priya.nair:3,4");
  }

  @Test
  void ambiguousWithNoCandidates() {
    assertThat(DedupKey.ambiguous("Zoe", Optional.empty(), List.of())).isEqualTo("A:zoe:");
  }

  @Test
  void candidateOrderIsIrrelevantAndIdsSortNumerically() {
    assertThat(DedupKey.ambiguous("Rahul", Optional.empty(), List.of(10L, 2L, 5L)))
        .isEqualTo(DedupKey.ambiguous("rahul", Optional.empty(), List.of(5L, 10L, 2L)))
        .isEqualTo("A:rahul:2,5,10");
  }

  @Test
  void groupAndNone() {
    assertThat(DedupKey.GROUP).isEqualTo("G");
    assertThat(DedupKey.NONE).isEqualTo("N");
  }

  @Test
  void differentResolvedOwnersWithSameTaskGetDifferentKeys() {
    String task = "review the schema mapping doc";
    assertThat(key(DedupKey.resolved(1), task)).isNotEqualTo(key(DedupKey.resolved(2), task));
  }

  @Test
  void twoOwnersOfOneItemGetTwoKeys() {
    String task = "agree on the component API";
    assertThat(key(DedupKey.resolved(4), task)).isNotEqualTo(key(DedupKey.resolved(5), task));
  }

  @Test
  void sameOwnerAndSimilarTaskGetEqualKeys() {
    assertThat(key(DedupKey.resolved(1), "send the revised quote to Acme"))
        .isEqualTo(key(DedupKey.resolved(1), "send revised quote to Acme —"));
  }

  @Test
  void ownerStatesNeverCollide() {
    String task = "book the venue";
    assertThat(
            List.of(
                key(DedupKey.resolved(1), task),
                key(DedupKey.ambiguous("Sam", Optional.empty(), List.of(1L)), task),
                key(DedupKey.GROUP, task),
                key(DedupKey.NONE, task)))
        .doesNotHaveDuplicates();
  }
}
