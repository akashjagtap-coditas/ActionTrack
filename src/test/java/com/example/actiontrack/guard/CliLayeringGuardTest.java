package com.example.actiontrack.guard;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * CLAUDE.md: no business logic in picocli command classes. Classes in the {@code cli} package
 * import only {@code cli}, {@code service}, picocli and {@code java.*} (spec §12.5). The {@code
 * cli.render} sub-package only formats and may use a JSON writer.
 */
class CliLayeringGuardTest {

  private static final Path CLI_DIR =
      Path.of("src", "main", "java", "com", "example", "actiontrack", "cli");

  private static final Pattern IMPORT =
      Pattern.compile("^import\\s+(?:static\\s+)?([\\w.]+(?:\\.\\*)?)\\s*;", Pattern.MULTILINE);

  private static final List<String> ALLOWED =
      List.of(
          "com.example.actiontrack.cli.", "com.example.actiontrack.service.", "picocli.", "java.");

  static List<String> violations(String fileName, String source) {
    List<String> hits = new ArrayList<>();
    Matcher m = IMPORT.matcher(source);
    while (m.find()) {
      String imported = m.group(1);
      if (ALLOWED.stream().noneMatch(imported::startsWith)) {
        hits.add(fileName + " imports " + imported);
      }
    }
    return hits;
  }

  @Test
  void cliClassesImportOnlyCliServicePicocliAndJava() throws IOException {
    List<String> hits = new ArrayList<>();
    try (Stream<Path> files = Files.list(CLI_DIR)) {
      for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
        hits.addAll(
            violations(
                file.getFileName().toString(), Files.readString(file, StandardCharsets.UTF_8)));
      }
    }
    assertThat(hits).isEmpty();
  }

  @Test
  void selfTestDetectsForbiddenImports() {
    assertThat(violations("X.java", "import com.example.actiontrack.repository.Database;"))
        .hasSize(1);
    assertThat(violations("X.java", "import org.springframework.stereotype.Component;")).hasSize(1);
    assertThat(
            violations(
                "X.java",
                "import com.example.actiontrack.service.IngestService;\nimport java.util.List;\n"
                    + "import picocli.CommandLine;"))
        .isEmpty();
  }
}
