package com.example.actiontrack;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ApplicationContext;

@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class ActionTrackApplicationTest {

  @Autowired ApplicationContext context;

  @Test
  void contextLoads() {
    // Non-web: no embedded server context.
    assertThat(context).isNotInstanceOf(WebServerApplicationContext.class);
    // Flyway is on the classpath, but Spring's auto-configuration of it is off:
    // DatabaseProvider runs Flyway itself once --db is known (spec §2).
    assertThat(context.getBeanNamesForType(Flyway.class)).isEmpty();
    assertThat(context.getBeanNamesForType(javax.sql.DataSource.class)).isEmpty();
  }

  @Test
  void logsGoToStderrOnly(CapturedOutput output) {
    Logger log = LoggerFactory.getLogger(ActionTrackApplicationTest.class);

    log.warn("stderr-only probe 7f3a");

    assertThat(output.getErr()).contains("stderr-only probe 7f3a");
    assertThat(output.getOut()).doesNotContain("stderr-only probe 7f3a");
  }
}
