package com.example.actiontrack.cli.render;

import com.example.actiontrack.service.FollowupResult;

/** {@code followup} output: the draft path and the draft text (FR-4.4), or "nothing to do". */
public final class DraftConsoleRenderer {

  private DraftConsoleRenderer() {}

  public static String render(FollowupResult r, String displayPath) {
    if (r.nothingToFollowUp()) {
      return "Nothing to follow up for " + r.fullName() + ": no open items.\n";
    }
    return "Draft written to " + displayPath + "\n\n" + r.draftText().orElse("") + "\n";
  }
}
