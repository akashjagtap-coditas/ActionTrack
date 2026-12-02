package com.example.actiontrack.dedup;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Task normalisation for dedup (spec §7.1). Matching is exact equality of the key. */
public final class TaskNormalizer {

  private static final Set<String> ARTICLES = Set.of("a", "an", "the");

  private TaskNormalizer() {}

  public static String key(String task) {
    String s =
        Normalizer.normalize(task, Normalizer.Form.NFKC).replace('’', '\'').replace('‘', '\'');
    s = s.toLowerCase(Locale.ROOT);
    s = s.replaceAll("[^\\p{L}\\p{Nd}\\s]", " ");
    return Arrays.stream(s.strip().split("\\s+"))
        .filter(t -> !t.isEmpty() && !ARTICLES.contains(t))
        .collect(Collectors.joining(" "));
  }
}
