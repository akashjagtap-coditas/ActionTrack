package com.example.actiontrack.repository;

import java.nio.file.Path;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An open, migrated actiontrack database: one SQLite connection with foreign keys on, a {@link
 * JdbcClient} and a {@link TransactionTemplate}. Close it when the command is done.
 */
public final class Database implements AutoCloseable {

  private final Path file;
  private final SingleConnectionDataSource dataSource;
  private final JdbcClient jdbc;
  private final TransactionTemplate tx;

  Database(Path file, SingleConnectionDataSource dataSource) {
    this.file = file;
    this.dataSource = dataSource;
    this.jdbc = JdbcClient.create(dataSource);
    this.tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
  }

  public Path file() {
    return file;
  }

  public JdbcClient jdbc() {
    return jdbc;
  }

  public TransactionTemplate tx() {
    return tx;
  }

  @Override
  public void close() {
    dataSource.destroy();
  }
}
