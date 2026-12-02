package com.example.actiontrack.service;

import com.example.actiontrack.config.AppPaths;
import com.example.actiontrack.repository.Database;
import com.example.actiontrack.repository.DatabaseProvider;
import com.example.actiontrack.resolver.PeopleConfigLoader;
import com.example.actiontrack.resolver.PeopleConfigLoader.InvalidPeopleConfigException;
import com.example.actiontrack.resolver.PeopleDirectory;
import java.nio.file.Path;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Resolves {@code --db}/{@code --people} against the working dir and opens them (spec §10.1). */
@Component
public class Workspace {

  private final AppPaths paths;
  private final PeopleConfigLoader loader = new PeopleConfigLoader();

  public Workspace(AppPaths paths) {
    this.paths = paths;
  }

  public AppPaths paths() {
    return paths;
  }

  public Path dbPath(Optional<Path> db) {
    return db.map(paths::resolve).orElse(paths.defaultDb());
  }

  public Path peoplePath(Optional<Path> people) {
    return people.map(paths::resolve).orElse(paths.defaultPeople());
  }

  public Database openDatabase(Optional<Path> db) {
    return DatabaseProvider.open(dbPath(db));
  }

  /** The people config, or an empty directory when the file does not exist. */
  public PeopleDirectory peopleOrEmpty(Optional<Path> people) {
    Path path = peoplePath(people);
    return load(path).orElse(PeopleDirectory.empty(path));
  }

  /** The people config; missing → usage error naming the path (EC-36). */
  public PeopleDirectory requirePeople(Optional<Path> people) {
    Path path = peoplePath(people);
    return load(path)
        .orElseThrow(() ->
            new UsageException(
                "people config not found at "
                    + display(path)
                    + ". Create it or pass --people <path>."));
  }

  private Optional<PeopleDirectory> load(Path path) {
    try {
      return loader.load(path);
    } catch (InvalidPeopleConfigException e) {
      throw new UsageException(e.getMessage());
    }
  }

  /** A path as the user would recognise it: relative to the working dir when inside it. */
  public String display(Path path) {
    Path abs = path.toAbsolutePath().normalize();
    if (abs.startsWith(paths.workingDir())) {
      return "./" + paths.workingDir().relativize(abs).toString().replace('\\', '/');
    }
    return abs.toString();
  }
}
