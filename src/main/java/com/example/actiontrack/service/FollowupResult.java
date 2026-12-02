package com.example.actiontrack.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Result of {@code followup}: either a written draft, or "nothing to follow up" (EC-31).
 *
 * @param draftPath where the draft was written; empty when there was nothing to follow up
 * @param draftText the draft file content as written
 */
public record FollowupResult(
    String fullName, Optional<Path> draftPath, Optional<String> draftText, List<Long> itemIds) {

  public boolean nothingToFollowUp() {
    return draftPath.isEmpty();
  }
}
