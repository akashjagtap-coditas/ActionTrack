package com.example.actiontrack.mail;

import com.example.actiontrack.config.AppPaths;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import org.springframework.stereotype.Component;

/**
 * Writes {@code drafts/<owner-slug>-<date>.md} (spec §9.3): {@code To:}, {@code Subject:}, a blank
 * line, then the body. Overwrites atomically.
 */
@Component
public class FileMailDraftAdapter implements MailDraftPort {

  private final AppPaths paths;

  public FileMailDraftAdapter(AppPaths paths) {
    this.paths = paths;
  }

  @Override
  public DraftRef save(Draft draft) {
    Path dir = paths.draftsDir();
    Path target = dir.resolve(draft.ownerSlug() + "-" + draft.date() + ".md");
    String content =
        "To: " + draft.to() + "\n" + "Subject: " + draft.subject() + "\n" + "\n" + draft.body();
    try {
      Files.createDirectories(dir);
      Path tmp = Files.createTempFile(dir, ".draft-", ".tmp");
      Files.writeString(tmp, content, StandardCharsets.UTF_8);
      try {
        Files.move(
            tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException atomicFailed) {
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("cannot write draft " + target, e);
    }
    return new DraftRef(target);
  }
}
