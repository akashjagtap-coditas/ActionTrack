package com.example.actiontrack.mail;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** In-memory {@link MailDraftPort} for tests (spec §9.4); can be told to fail. */
public class FakeMailDraftPort implements MailDraftPort {

  private final List<Draft> saved = new ArrayList<>();
  private boolean fail;

  public FakeMailDraftPort failing() {
    this.fail = true;
    return this;
  }

  @Override
  public DraftRef save(Draft draft) {
    if (fail) {
      throw new IllegalStateException("draft store unavailable");
    }
    saved.add(draft);
    return new DraftRef(Path.of("drafts", draft.ownerSlug() + "-" + draft.date() + ".md"));
  }

  public List<Draft> saved() {
    return List.copyOf(saved);
  }
}
