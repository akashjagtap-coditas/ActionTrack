package com.example.actiontrack.parser;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Marks front matter, fenced code, HTML comments and blockquote lines as masked; only live text is
 * scanned for headers and items (FR-1.8, EC-27, spec §4.2).
 */
public class MarkdownMasker {

  private static final Pattern FENCE_OPEN = Pattern.compile("^ {0,3}(`{3,}|~{3,})");
  private static final Pattern FENCE_CLOSE = Pattern.compile("^ {0,3}(`{3,}|~{3,})\\s*$");

  public MaskedNote mask(List<String> lines) {
    List<String> live = new ArrayList<>(lines.size());
    Optional<String> frontMatter = Optional.empty();
    int i = 0;

    if (!lines.isEmpty() && lines.get(0).equals("---")) {
      int close = -1;
      for (int j = 1; j < lines.size(); j++) {
        if (lines.get(j).equals("---") || lines.get(j).equals("...")) {
          close = j;
          break;
        }
      }
      if (close > 0) {
        frontMatter = Optional.of(String.join("\n", lines.subList(1, close)));
        for (int j = 0; j <= close; j++) {
          live.add("");
        }
        i = close + 1;
      }
    }

    char fenceChar = 0;
    int fenceLength = 0;
    boolean inComment = false;

    for (; i < lines.size(); i++) {
      String line = lines.get(i);

      if (fenceChar != 0) {
        live.add("");
        Matcher close = FENCE_CLOSE.matcher(line);
        if (close.find()
            && close.group(1).charAt(0) == fenceChar
            && close.group(1).length() >= fenceLength) {
          fenceChar = 0;
        }
        continue;
      }

      if (!inComment) {
        Matcher open = FENCE_OPEN.matcher(line);
        if (open.find()) {
          fenceChar = open.group(1).charAt(0);
          fenceLength = open.group(1).length();
          live.add("");
          continue;
        }
        if (line.stripLeading().startsWith(">")) {
          live.add("");
          continue;
        }
      }

      StringBuilder kept = new StringBuilder();
      int pos = 0;
      while (pos <= line.length()) {
        if (inComment) {
          int end = line.indexOf("-->", pos);
          if (end < 0) {
            pos = line.length() + 1;
            break;
          }
          inComment = false;
          pos = end + 3;
        } else {
          int start = line.indexOf("<!--", pos);
          if (start < 0) {
            kept.append(line, pos, line.length());
            break;
          }
          kept.append(line, pos, start);
          inComment = true;
          pos = start + 4;
        }
      }
      live.add(kept.toString());
    }

    return new MaskedNote(lines, live, frontMatter);
  }
}
