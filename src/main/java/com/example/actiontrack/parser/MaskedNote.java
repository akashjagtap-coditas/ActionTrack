package com.example.actiontrack.parser;

import java.util.List;
import java.util.Optional;

/**
 * A note's lines with masked regions removed. {@code live(n)} is the live text of physical line
 * {@code n} (1-based): the whole line, the line minus masked comment spans, or {@code ""} when the
 * line is fully masked.
 *
 * @param lines original lines
 * @param live live text per line, same size as {@code lines}
 * @param frontMatter YAML between the front-matter fences, if the note has closed front matter
 */
public record MaskedNote(List<String> lines, List<String> live, Optional<String> frontMatter) {

  public MaskedNote {
    lines = List.copyOf(lines);
    live = List.copyOf(live);
  }

  public int size() {
    return lines.size();
  }

  public String line(int lineNo) {
    return lines.get(lineNo - 1);
  }

  public String live(int lineNo) {
    return live.get(lineNo - 1);
  }

  /** True when the whole physical line is live (nothing masked). */
  public boolean fullyLive(int lineNo) {
    return line(lineNo).equals(live(lineNo));
  }
}
