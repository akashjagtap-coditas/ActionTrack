package com.example.actiontrack.parser;

import com.example.actiontrack.resolver.DateExpressionGrammar;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds and removes the due phrase, appends the helper and cleans the task text (FR-1.9, FR-1.10,
 * EC-12, EC-13, spec §4.5 steps 4-6, §5.2).
 */
public class DuePhraseExtractor {

  private static final Pattern TRAILING_TOMORROW =
      Pattern.compile("(?<![\\p{L}])(?i:tomorrow)\\s*[.!]?\\s*$");
  private static final Pattern TRAILING_JUNK = Pattern.compile("[\\s—–\\-,;:]+$");

  /** Cleaned task text and the due expression, if any. */
  public record Extraction(String task, Optional<String> due) {}

  public Extraction extract(String rest, Optional<String> helper) {
    String text = rest;
    Optional<String> due = Optional.empty();

    Matcher m = DateExpressionGrammar.TRIGGER.matcher(text);
    int start = -1;
    int end = -1;
    String expr = null;
    while (m.find()) {
      start = m.start();
      end = m.end();
      expr = m.group("expr");
    }
    if (expr != null) {
      due = Optional.of(expr);
      text = text.substring(0, start) + text.substring(end);
    } else {
      Matcher t = TRAILING_TOMORROW.matcher(text);
      if (t.find()) {
        due = Optional.of("tomorrow");
        text = text.substring(0, t.start());
      }
    }

    if (helper.isPresent()) {
      text = text.strip() + " (with " + helper.get() + ")";
    }
    return new Extraction(clean(text), due);
  }

  /** Collapse whitespace, trim, strip trailing dashes/commas/colons and one trailing dot. */
  public static String clean(String text) {
    String s = text.replaceAll("\\s+", " ").strip();
    s = TRAILING_JUNK.matcher(s).replaceAll("");
    if (s.endsWith(".")) {
      s = s.substring(0, s.length() - 1);
    }
    return TRAILING_JUNK.matcher(s).replaceAll("").strip();
  }
}
