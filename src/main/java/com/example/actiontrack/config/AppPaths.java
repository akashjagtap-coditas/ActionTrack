package com.example.actiontrack.config;

import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Base directory for default paths ({@code ./actiontrack.db}, {@code ./people.yaml}, {@code
 * drafts/}). Property {@code actiontrack.working-dir}, default {@code user.dir} (spec §10.1), so
 * tests can point it at a temp folder.
 */
@Component
public class AppPaths {

  public static final String DEFAULT_DB = "actiontrack.db";
  public static final String DEFAULT_PEOPLE = "people.yaml";
  public static final String DRAFTS_DIR = "drafts";

  private final Path workingDir;

  public AppPaths(@Value("${actiontrack.working-dir:${user.dir}}") String workingDir) {
    this.workingDir = Path.of(workingDir).toAbsolutePath().normalize();
  }

  public Path workingDir() {
    return workingDir;
  }

  /** Resolves a relative path against the working dir; absolute paths are returned unchanged. */
  public Path resolve(Path path) {
    return path.isAbsolute() ? path : workingDir.resolve(path).normalize();
  }

  public Path defaultDb() {
    return workingDir.resolve(DEFAULT_DB);
  }

  public Path defaultPeople() {
    return workingDir.resolve(DEFAULT_PEOPLE);
  }

  public Path draftsDir() {
    return workingDir.resolve(DRAFTS_DIR);
  }
}
