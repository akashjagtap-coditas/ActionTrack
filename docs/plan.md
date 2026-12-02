# actiontrack — Implementation plan

Status: draft for review · Date: 2026-12-02 · Implements: `docs/spec.md` (draft of 2026-12-02)

This document says **in what order** actiontrack is built. `docs/requirements.md` and
`docs/spec.md` win on any conflict. Tasks are in `docs/tasks.md`; each milestone below lists
its task range.

## Ground rules for every milestone

- TDD: the failing test comes first (CLAUDE.md). A task is ticked only when its "Done when"
  command passes.
- Every milestone ends with `mvn clean verify` green: all tests, Spotless check and (from M8)
  the failsafe `PackagedJarIT`.
- `notes/` is read in place and never written. Tests that need edited notes copy them to a
  `@TempDir`.
- No class in `src/main` may contain send/Gmail/MCP/network code. The guard tests from M1
  keep this true from the first commit.
- If an acceptance criterion cannot be met with the spec as written (for example a regex
  in §4–§5 that does not match a sample note), stop and propose a spec change. Do not
  silently diverge.

## Dependency overview

```
M1 skeleton ──► M2 parser ──► M3 dates ──┐
     │                                   ├──► M5 ingest ──► M6 list/done ──► M8 hardening
     ├──────────► M4 identity + dedup ───┘          │                           ▲
     └──────────► (repositories, T-23..T-25) ───────┘                           │
                                         M5 ──────────────► M7 followup ────────┘
```

- M2 and M4 depend only on M1, so they can be built in parallel. M4's `IdentityResolver`
  needs `OwnerPhraseParser` (M2, T-12) only for its input type.
- The repositories (start of M5) depend only on M1's schema and can be built alongside M2–M4.
- M6 and M7 both depend on M5 and are independent of each other, except that M7's
  `FollowupService` reuses M6's item sort order.
- **Placement note.** The spec puts `DateExpressionGrammar` and `MeetingDateParser` in
  `resolver`, but `NoteReader` (parser) needs the meeting date to classify `NO_DATE`, and
  `DuePhraseExtractor` (parser) needs the grammar. So M2 builds the structural parser
  (reading, masking, header, scanners, owner phrase), and M3 builds the date code and then
  assembles the complete `ParsedNote`. No package changes from the spec.

---

## M1 — Skeleton, build and Flyway (T-01 … T-05)

**Goal.** A Maven project that builds, formats and tests; a Spring Boot non-web app with a
picocli root command and the exit-code/error contract; SQLite opened from `--db` and migrated
by Flyway `V1__init.sql`; the injectable `Clock`; and the architecture guard tests.

**Risks.**
- Flyway's SQLite support may need the separate `flyway-database-…` module, depending on the
  Flyway version Spring Boot manages (spec §2). Settle it in T-01.
- `picocli-spring-boot-starter` plus `System.exit(SpringApplication.exit(...))` must return
  picocli's exit code, not Spring's. Wrong wiring makes every later exit-code test fail.
- Foreign keys need `SQLiteConfig.enforceForeignKeys(true)` on every connection, not a
  pragma in the migration (spec §3.1). Easy to miss with a pooled `DataSource`.
- The real groupId is unknown; `com.example.actiontrack` is a placeholder (A-1). Renaming
  later is mechanical but touches every file.
- Start-up time (NFR-2) is set by choices made here (lazy init, no banner, no web, no
  Flyway auto-configuration). Measure once in T-01 so M8 has no surprise.

**Done check.**
- `mvn clean verify` → `BUILD SUCCESS`.
- `SchemaMigrationTest`, `TodayProviderTest`, `CliExceptionHandlerTest`, `NoSendGuardTest`
  and `CliLayeringGuardTest` pass.
- `java -jar target/actiontrack-<version>.jar` with no command exits 2; with `-h` exits 0.

---

## M2 — Note parser, structural part (T-06 … T-12)

**Goal.** Pure, database-free parsing: bytes → lines with malformed detection (rules 1–3 of
spec §4.1), region masking, front matter, header fields (title, raw date value, attendees),
checkbox / `ACTION:` / table recognition, and owner-phrase splitting.

**Risks.**
- The regexes in spec §4.2–§4.5 were written from reading the sample notes; a note may still
  use a variant (heading style, attendee separator, bullet spacing). Each task runs its class
  against the relevant sample notes, not only synthetic strings.
- Line numbering must be physical lines with front matter counted and a BOM ignored
  (spec §3.2); off-by-one errors here break mention upserts and re-ingest later.
- Masking edge cases: an inline HTML comment leaves the rest of the line live; an unclosed
  fence masks to end of file; lazy blockquote continuation lines stay live.
- `OwnerPhraseParser`: names with apostrophes and hyphens, `Priya N.` vs `Priya N` vs a
  surname, `@handle:` case, and `(with B)` must not be confused with `A & B`.

**Done check.**
- `mvn test "-Dtest=NoteReaderTest,MarkdownMaskerTest,FrontMatterParserTest,NoteHeaderParserTest,ActionItemScannerTest,TableParserTest,OwnerPhraseParserTest"`
  → all green.
- The decoy lines in `2026-09-21-incident-review.md` and `2026-10-09-security-review.md`
  produce no raw items; `2026-09-30-q4-offsite.md` yields items from `-`, `*`, `+`, the nested
  sub-item, the table row and the `ACTION:` line.

---

## M3 — Date resolver and complete note parse (T-13 … T-17)

**Goal.** The date-expression grammar (spec §5.1), meeting-date parsing with file-name
fallback (§4.3, EC-26), due-phrase extraction (§5.2, EC-13), due-date resolution (§5.3,
EC-14–EC-19) and the assembled `ParsedNote` / `Malformed(NO_DATE)` result for a file.

**Risks.**
- Alternative order in the grammar matters (`EOD tomorrow` before `EOD`, `next <weekday>`
  before `<weekday>`, DMY before weekday). A wrong order gives plausible but wrong dates.
- The `(?![\p{L}\d])` boundary must reject `by 10%` and `by Fridays` but accept `by Friday.`
  and `by Friday,`.
- Rightmost-match rule (`by 10% — proposal by 2026-10-09`) and the trailing-`tomorrow` rule
  interact with task cleanup (trailing `—`, `,`, `.`).
- Year roll-over (EC-15, including 29 Feb) and the month-based roll of `mid-<month>` (A-11).
- Invalid calendar dates (`31 Sep`) must become `Unresolvable(raw)`, not exceptions.

**Done check.**
- `DueDateResolverTest` is parameterised over **every** row of spec §5.4 and passes.
- `mvn test "-Dtest=DateExpressionGrammarTest,MeetingDateParserTest,DuePhraseExtractorTest,DueDateResolverTest,ParsedNoteSampleTest"`
  → all green.
- Parsing all 35 `.md` files in `notes/` yields exactly 3 malformed results (`EMPTY`,
  `NOT_TEXT`, `NO_DATE`) and one `DATE_FALLBACK` (`2026-10-03-sales-pipeline.md`).

---

## M4 — Identity and deduplication (T-18 … T-22)

**Goal.** People config loading and lookup (§6.3, §10.1), owner resolution to the four states
(§6.2, EC-4–EC-11, D-3), task normalisation and dedup keys (§7.1–§7.2), and the pure item
projection over mentions (§7.4, EC-20–EC-22, EC-24, D-2).

**Risks.**
- "Similar" is defined only by the reference set (AC-EC-1, AC-EC-2). Exact-key matching may
  miss a pair whose wording differs more than the spec assumed. `TaskNormalizerTest` must
  hold every pair from both tables, taken from the actual note text, before M5 starts.
- Ambiguity depends only on the meeting's own attendees and the people config (A-12). Using
  other meetings' attendees would make results depend on ingest order (NFR-7).
- The ambiguous `owner_key` includes the sorted candidate ids, so it depends on person ids.
  Person ids must therefore be assigned deterministically (attendees upserted in file order).
- Projection rules are easy to get subtly wrong: earliest text, **latest dated** mention for
  due, latest checkbox for status, manual done sticky, two kinds of conflict.

**Done check.**
- `mvn test "-Dtest=PeopleDirectoryTest,IdentityResolverTest,TaskNormalizerTest,DedupKeyTest,ItemProjectorTest"`
  → all green.
- `TaskNormalizerTest` contains all 18 AC-EC-1 rows and all AC-EC-2 pairs.

---

## M5 — Repositories and the `ingest` command (T-23 … T-31)

**Goal.** `JdbcClient` repositories for every table; `IngestService` (folder listing, ignored
files, skip-and-continue, sort order, per-note transactions, dedup, mention upsert,
projection, counts, warnings, conflicts); the ingest summary renderer; `IngestCommand`; a
sample-set smoke run; idempotent re-ingest.

**Risks.**
- Per-note transactions and the catch-all for `PARSE_ERROR` must not swallow database errors
  (those exit 1, spec §11.2).
- Determinism: ids depend on sort order `(meeting_date, file_name)` and line order; owners of
  `A & B` in written order.
- Counting "updated" correctly: an unchanged mention writes nothing, so re-ingest reports
  `0 created, 0 updated, 0 marked done` (AC-EC-23).
- A `STATUS_CONFLICT` for manual done needs `first_seen_at > manual_done_at`, which relies on
  the injected `Clock` (spec §7.4, A-14).
- Paths: `meeting_note.path` is `toRealPath()`; Windows drive-letter case and `notes/` vs
  `./notes/` must map to the same row.

**Done check.**
- `mvn test "-Dtest=SchemaMigrationTest,IngestServiceTest,IngestCommandTest,SampleSetSmokeTest,ReingestIntegrationTest"`
  → all green.
- From a clean temp dir: `actiontrack ingest <repo>/notes` exits 0, reports 35 `.md` files
  read, 3 skipped, 1 ignored; running it again reports 0 created and 0 updated.

---

## M6 — `list` and `done` (T-32 … T-36)

**Goal.** `ItemQueryService` with every filter, overdue computed at query time, the fixed sort
order; table and JSON renderers; `ListCommand`; `DoneService` and `DoneCommand`; the
manual-done conflict on re-ingest.

**Risks.**
- Overdue is never stored; every query must bind `:today` (from `--today` or the `Clock`).
- `--owner` resolution: full name / alias from the people config, fall back to
  `person.full_name` with no config, reserved keywords `none` and `ambiguous`.
- JSON must be byte-stable (key order, mention order, pretty printing, `\n` line endings on
  Windows) for AC-NFR-7.
- stdout must carry only command output; any log line on stdout breaks `--json`.

**Done check.**
- `mvn test "-Dtest=ItemQueryServiceTest,ListCommandTest,DoneServiceTest,DoneCommandTest,ManualDoneConflictIntegrationTest"`
  → all green.
- On the ingested sample set, `list --today 2026-10-15` shows no done items, `list --json`
  is a valid JSON array in the same order, `done 9999` exits 3, `done abc` exits 2.

---

## M7 — `followup` and the Gmail (MCP) drafting step (T-37 … T-41)

**Goal.** Owner slug and draft file adapter behind `MailDraftPort` (save only, no send);
`DraftComposer` template; `FollowupService` with all error paths and `last_followup_on`;
`FollowupCommand` and console output; the Gmail drafting runbook
`docs/gmail-drafting.md` and the `.claude/settings.json` deny rule for send tools. Per D-1
there is **no** MCP client in the codebase: Claude creates the Gmail draft from the file.

**Risks.**
- The en dash in the subject and the `—` in item lines must survive the Windows console:
  stdout is a UTF-8 `PrintWriter` (spec §11.4).
- Order of checks matters: missing config (2) → unknown/ambiguous person (3) → no open items
  (0) → no email (3) (spec §9.1).
- The file is written first, then `last_followup_on` is set in one transaction; a failed write
  must leave the database unchanged.
- **Open input:** the exact Gmail MCP connector tool names (draft-creation and any send tools)
  are not yet confirmed (spec §9.5 step 3). T-41 needs them for the deny rule; ask the user
  rather than guess.
- AC-FR-4.7 and AC-EC-34 are manual checks; they need a working and a disabled connector.

**Done check.**
- `mvn test "-Dtest=OwnerSlugTest,FileMailDraftAdapterTest,DraftComposerTest,FollowupServiceTest,FollowupCommandTest,NoSendGuardTest"`
  → all green.
- `followup "Rahul Verma" --today 2026-10-15` (sample set, `people-nine.yaml`) writes
  `drafts/rahul-verma-2026-10-15.md`; a second run overwrites the same file.
- Manual: Claude follows `docs/gmail-drafting.md` once with the connector on (exactly one
  Gmail draft, no send tool) and once with it off (draft file unchanged, "no Gmail draft was
  created"). Result noted in `docs/tasks.md` under T-41.

---

## M8 — Hardening on the full `notes/` sample set (T-42 … T-47)

**Goal.** Every acceptance criterion in requirements §6 is proven by an automated test on the
real sample set (except AC-FR-4.7 and AC-EC-34, which are manual); non-functional checks
(error output, determinism, notes untouched, offline, < 5 s) pass against the packaged jar.

**Risks.**
- This is where spec/sample mismatches surface in bulk (for example a due date in the
  AC-EC-1 table that the projection rules do not produce). Each mismatch is a spec-change
  proposal, not a silent fix.
- Spring Boot start-up on Windows may approach the 5 s budget (NFR-2); profile lazy init,
  Flyway, and class loading if needed.
- The offline check relies on a SOCKS proxy to an unused port; confirm a socket attempt would
  actually fail on the CI machine.
- Item ids are asserted only through owner + task lookups, never as literal numbers, so the
  tests survive legitimate parser fixes.

**Done check.**
- `mvn clean verify` → `BUILD SUCCESS`, including `PackagedJarIT`.
- Every AC id in requirements §6 appears in the traceability table of `docs/tasks.md` (T-47)
  next to a passing test, or is marked "manual" with its recorded result.
- `git status notes/` shows no changes after the whole suite.
