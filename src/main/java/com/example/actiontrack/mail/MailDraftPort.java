package com.example.actiontrack.mail;

/**
 * Saves a follow-up draft. Drafts only: this port deliberately has a single {@code save} method and
 * nothing that delivers mail (FR-4.6, spec §9.4).
 */
public interface MailDraftPort {

  DraftRef save(Draft draft);
}
