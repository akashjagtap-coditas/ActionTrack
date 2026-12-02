package com.example.actiontrack.service;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Filters of {@code list} (FR-2). {@code status} is open, done or overdue; empty with {@code
 * all=false} means the default (open including overdue).
 */
public record ListQuery(
    Optional<String> status,
    boolean all,
    Optional<String> owner,
    Optional<LocalDate> dueBefore,
    Optional<LocalDate> today,
    Optional<Path> db,
    Optional<Path> people) {}
