package com.example.actiontrack.mail;

import java.time.LocalDate;

/** A follow-up draft (spec §9.4). The body uses {@code \n} line endings and no final newline. */
public record Draft(String to, String subject, String body, String ownerSlug, LocalDate date) {}
