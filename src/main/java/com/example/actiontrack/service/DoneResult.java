package com.example.actiontrack.service;

/** Result of {@code done <id>} (FR-3). */
public record DoneResult(long id, String task, boolean alreadyDone) {}
