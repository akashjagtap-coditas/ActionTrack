package com.example.actiontrack.repository;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * Opens the SQLite file given by {@code --db} (created if missing) and migrates it with Flyway
 * {@code V1__init.sql} (spec §2, §3). Spring's own DataSource and Flyway auto-configuration are
 * disabled, because the file is only known once the command line is parsed.
 */
public final class DatabaseProvider {

  private DatabaseProvider() {}

  public static Database open(Path file) {
    Path absolute = file.toAbsolutePath().normalize();
    try {
      Path parent = absolute.getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("cannot create directory for " + absolute, e);
    }

    SQLiteDataSource sqlite = new SQLiteDataSource(config());
    sqlite.setUrl("jdbc:sqlite:" + absolute);

    Flyway.configure().dataSource(sqlite).locations("classpath:db/migration").load().migrate();

    try {
      Connection connection = sqlite.getConnection();
      return new Database(absolute, new SingleConnectionDataSource(connection, true));
    } catch (SQLException e) {
      throw new IllegalStateException(
          "cannot open database " + absolute + ": " + e.getMessage(), e);
    }
  }

  private static SQLiteConfig config() {
    SQLiteConfig config = new SQLiteConfig();
    // A PRAGMA inside the migration would not persist; it must be set on every connection.
    config.enforceForeignKeys(true);
    config.setBusyTimeout(5000);
    config.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
    return config;
  }
}
