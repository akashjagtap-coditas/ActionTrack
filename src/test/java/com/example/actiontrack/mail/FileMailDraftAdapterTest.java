package com.example.actiontrack.mail;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.actiontrack.config.AppPaths;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** T-37: the draft file (spec §9.3) and the single-method port (spec §9.4). */
class FileMailDraftAdapterTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 10, 15);

  @TempDir Path work;

  private Draft draft(String body) {
    return new Draft(
        "rahul.verma@example.com",
        "Open action items – Rahul Verma – 2026-10-15",
        body,
        "rahul-verma",
        TODAY);
  }

  @Test
  void writesDraftsSlugDateUnderTheWorkingDirAndCreatesTheFolder() {
    FileMailDraftAdapter adapter = new FileMailDraftAdapter(new AppPaths(work.toString()));
    assertThat(work.resolve("drafts")).doesNotExist();

    DraftRef ref = adapter.save(draft("Hi Rahul,\n\nThanks,\nJordan Lee"));

    Path expected = work.resolve("drafts").resolve("rahul-verma-2026-10-15.md");
    assertThat(ref.path().toAbsolutePath().normalize()).isEqualTo(expected.toAbsolutePath());
    assertThat(expected).isRegularFile();
  }

  @Test
  void fileFormatIsToSubjectBlankLineBodyWithoutFinalNewline() throws Exception {
    FileMailDraftAdapter adapter = new FileMailDraftAdapter(new AppPaths(work.toString()));

    DraftRef ref = adapter.save(draft("Hi Rahul,\n\nThanks,\nJordan Lee"));

    String text = Files.readString(ref.path(), StandardCharsets.UTF_8);
    assertThat(text)
        .isEqualTo(
            "To: rahul.verma@example.com\n"
                + "Subject: Open action items – Rahul Verma – 2026-10-15\n"
                + "\n"
                + "Hi Rahul,\n\nThanks,\nJordan Lee");
    byte[] bytes = Files.readAllBytes(ref.path());
    String enDash =
        new String(new byte[] {(byte) 0xE2, (byte) 0x80, (byte) 0x93}, StandardCharsets.UTF_8);
    assertThat(new String(bytes, StandardCharsets.UTF_8)).contains(enDash);
  }

  @Test
  void secondSaveOverwritesAndLeavesOneFile() throws Exception {
    FileMailDraftAdapter adapter = new FileMailDraftAdapter(new AppPaths(work.toString()));
    adapter.save(draft("first"));

    DraftRef ref = adapter.save(draft("second"));

    assertThat(Files.readString(ref.path())).endsWith("\n\nsecond");
    try (Stream<Path> files = Files.list(work.resolve("drafts"))) {
      assertThat(files.toList()).hasSize(1);
    }
  }

  @Test
  void portHasExactlyOneMethodSave() {
    Method[] methods =
        Arrays.stream(MailDraftPort.class.getDeclaredMethods())
            .filter(m -> !m.isSynthetic() && !Modifier.isStatic(m.getModifiers()))
            .toArray(Method[]::new);
    assertThat(methods).hasSize(1);
    assertThat(methods[0].getName()).isEqualTo("save");
    assertThat(methods[0].getParameterTypes()).containsExactly(Draft.class);
    assertThat(methods[0].getReturnType()).isEqualTo(DraftRef.class);
  }
}
