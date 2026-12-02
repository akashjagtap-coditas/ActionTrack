package com.example.actiontrack;

import com.example.actiontrack.cli.CommandLineBuilder;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import picocli.CommandLine;

/**
 * Spring Boot entry point. Runs the picocli command line and makes its result the process exit code
 * (spec §10.3). The CLI arguments are not passed to Spring, so options such as {@code --db=x} never
 * become Spring properties.
 */
@SpringBootApplication
public class ActionTrackApplication {

  public static void main(String[] args) {
    ConfigurableApplicationContext context = SpringApplication.run(ActionTrackApplication.class);
    CommandLine commandLine =
        CommandLineBuilder.withConsole(
            CommandLineBuilder.build(context.getBean(CommandLine.IFactory.class)),
            System.out,
            System.err);
    int exitCode = commandLine.execute(args);
    System.exit(SpringApplication.exit(context, () -> exitCode));
  }
}
