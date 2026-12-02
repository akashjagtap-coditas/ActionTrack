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
 * FR-4.6, NFR-1: nothing in {@code src/main} sends email, talks to a mail service or MCP, or uses
 * the network (spec §12.5).
 */
class NoSendGuardTest {

  static final List<Pattern> FORBIDDEN =
      List.of(
          Pattern.compile("(?i)send_?(email|message|draft)"),
          Pattern.compile("drafts\\.send"),
          Pattern.compile("(?i)gmail"),
          Pattern.compile("io\\.modelcontextprotocol"),
          Pattern.compile("java\\.net\\.http"),
          Pattern.compile("HttpURLConnection"),
          Pattern.compile("java\\.net\\.Socket"));

  static List<String> violations(String fileName, String content) {
    List<String> hits = new ArrayList<>();
    String[] lines = content.split("\\R", -1);
    for (int i = 0; i < lines.length; i++) {
      for (Pattern p : FORBIDDEN) {
        Matcher m = p.matcher(lines[i]);
        if (m.find()) {
          hits.add(
              fileName + ":" + (i + 1) + " matches /" + p.pattern() + "/: " + lines[i].strip());
        }
      }
    }
    return hits;
  }

  @Test
  void srcMainHasNoSendOrNetworkCode() throws IOException {
    Path srcMain = Path.of("src", "main");
    List<String> hits = new ArrayList<>();
    try (Stream<Path> files = Files.walk(srcMain)) {
      for (Path file : files.filter(Files::isRegularFile).toList()) {
        hits.addAll(violations(file.toString(), Files.readString(file, StandardCharsets.UTF_8)));
      }
    }
    assertThat(hits).isEmpty();
  }

  @Test
  void selfTestDetectsPlantedStrings() {
    assertThat(violations("X.java", "void sendEmail(Draft d) {}")).hasSize(1);
    assertThat(violations("X.java", "client.gmail_send_draft(x);")).isNotEmpty();
    assertThat(violations("X.java", "import io.modelcontextprotocol.client.McpClient;")).hasSize(1);
    assertThat(violations("X.java", "import java.net.http.HttpClient;")).hasSize(1);
    assertThat(violations("X.java", "new java.net.Socket(host, 25);")).hasSize(1);
    assertThat(violations("X.java", "users.drafts.send(req);")).hasSize(1);
    assertThat(violations("X.java", "DraftRef save(Draft draft);")).isEmpty();
  }
}
