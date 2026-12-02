# actiontrack — Tasks

Status: draft for review · Date: 2026-12-02 · Implements: `docs/plan.md`, `docs/spec.md`

Each task is about 1–2 hours and touches a few files. Work TDD: write the "Test first" tests,
see them fail, write the code, run "Done when". Tick a task only when that command passes
(CLAUDE.md).

## Conventions

- **Paths.** `main/` = `src/main/java/com/example/actiontrack/`,
  `test/` = `src/test/java/com/example/actiontrack/`,
  `res/` = `src/main/resources/`, `tres/` = `src/test/resources/`.
- **Commands** are written for PowerShell: arguments containing `.` or `,` are quoted
  (`"-Dtest=A,B"`), because PowerShell splits unquoted `-Dx.y=z` and `a,b`.
- **"Green"** means Maven prints `BUILD SUCCESS` with `Failures: 0, Errors: 0`, and the named
  test classes ran (none skipped).
- **Every task** also requires `mvn spotless:check` → `BUILD SUCCESS` before it is ticked.
- **[P]** = can run in parallel with the other [P] tasks of the same milestone once its
  "Depends on" tasks are done. Tasks without [P] are on the critical path.
- **Depends on** is added to each task so the parallel marks can be checked.
- Test classes not named in spec §12 (`DateExpressionGrammarTest`, `ParsedNoteSampleTest`,
  `SampleSetSmokeTest`, `RootCommandTest`, `CliExceptionHandlerTest`, `TodayProviderTest`,
  `PersistenceRepositoriesTest`, `SampleSetDedupIntegrationTest`,
  `SampleSetOwnersDatesIntegrationTest`) are extra test classes, not new production code.

---

## M1 — Skeleton, build and Flyway

- [x] **T-01 Maven project, Spring Boot entry point, build plugins**
  - Covers: NFR-2 (start-up settings), spec §2, §11.4
  - Files: `pom.xml`, `main/ActionTrackApplication.java`, `res/application.properties`,
    `res/logback-spring.xml`, `test/ActionTrackApplicationTest.java`
  - Depends on: —
  - Test first: `ActionTrackApplicationTest#contextLoads` (non-web context starts with Flyway
    auto-configuration disabled); `#logsGoToStderrOnly` (a WARN log line appears on stderr and
    not on stdout).
  - Notes: Java 21, Spring Boot 3.x, picocli starter, sqlite-jdbc, Flyway (add the
    `flyway-database-…` SQLite module if this Flyway version needs it), jackson-databind,
    spring-jdbc, Spotless + google-java-format, surefire + failsafe. Banner off, lazy init on,
    `web-application-type=none`.
  - Done when: `mvn clean verify` → green, and `java -jar target/actiontrack-<version>.jar`
    starts and exits (the exit code is set in T-04).

- [x] **T-02 Clock, today and paths** [P]
  - Covers: FR-2.10, FR-1.15 (default path base), NFR-7, spec §8, §10.1
  - Files: `main/config/ClockConfig.java`, `main/config/AppPaths.java`,
    `main/service/TodayProvider.java`, `test/service/TodayProviderTest.java`
  - Depends on: T-01
  - Test first: `TodayProviderTest` — override wins; no override uses a fixed `Clock`
    (2026-10-15T09:00Z → 2026-10-15); `AppPaths.workingDir()` honours
    `actiontrack.working-dir`.
  - Done when: `mvn test "-Dtest=TodayProviderTest"` → green.

- [x] **T-03 SQLite DatabaseProvider and Flyway V1 schema** [P]
  - Covers: FR-1.15, spec §3.1–§3.3
  - Files: `main/repository/DatabaseProvider.java`, `res/db/migration/V1__init.sql`,
    `test/repository/SchemaMigrationTest.java`
  - Depends on: T-01
  - Test first: `SchemaMigrationTest` — V1 applies to a new temp file and creates all 8 tables;
    a second open is a no-op; a mention with an unknown `item_id` is rejected (foreign keys
    on); `status='OVERDUE'`, `owner_state='RESOLVED'` with null person, and a duplicate
    `(owner_key, task_key)` are rejected.
  - Done when: `mvn test "-Dtest=SchemaMigrationTest"` → green.

- [x] **T-04 Root command, exit codes and error handler**
  - Covers: NFR-3, NFR-4, spec §10.1, §10.3, §11.1
  - Files: `main/cli/RootCommand.java`, `main/cli/GlobalOptions.java`,
    `main/cli/ExitCodes.java`, `main/cli/CliExceptionHandler.java`,
    `main/service/ActionTrackException.java`, `main/service/UsageException.java`,
    `main/service/NotFoundException.java`, `main/ActionTrackApplication.java` (exit code),
    `test/cli/RootCommandTest.java`, `test/cli/CliExceptionHandlerTest.java`
  - Depends on: T-01, T-02
  - Test first: `RootCommandTest` — no command → usage on stderr, exit 2; `-h` and `-V` → 0;
    unknown option → 2; `--db`/`--people`/`--verbose` accepted before and after a subcommand
    (`ScopeType.INHERIT`). `CliExceptionHandlerTest` — `UsageException` → 2,
    `NotFoundException` → 3, other exception → 1 with `actiontrack: unexpected error: …`;
    no stack trace unless `--verbose`.
  - Done when: `mvn test "-Dtest=RootCommandTest,CliExceptionHandlerTest"` → green.

- [x] **T-05 Architecture guard tests** [P]
  - Covers: FR-4.6, NFR-1, CLAUDE.md hard rules, spec §9.4, §12.5
  - Files: `test/guard/NoSendGuardTest.java`, `test/guard/CliLayeringGuardTest.java`
  - Depends on: T-01
  - Test first: `NoSendGuardTest` scans `src/main/**` for `(?i)send_?(email|message|draft)`,
    `drafts\.send`, `gmail`, `io.modelcontextprotocol`, `java.net.http`,
    `HttpURLConnection`, `java.net.Socket`; a self-test proves it fails on a planted string.
    `CliLayeringGuardTest`: classes in `cli` import only `cli`, `service`, picocli, `java.*`.
  - Done when: `mvn test "-Dtest=NoSendGuardTest,CliLayeringGuardTest"` → green.

---

## M2 — Note parser, structural part

- [x] **T-06 NoteReader: bytes, text checks, lines** [P]
  - Covers: EC-25 (empty, binary), EC-28 (CRLF), NFR-5, spec §4.1 rules 1–3, §3.2
  - Files: `main/parser/NoteReader.java`, `main/parser/NoteReadResult.java`,
    `test/parser/NoteReaderTest.java`
  - Depends on: T-01
  - Test first: `NoteReaderTest` — 0 bytes and whitespace-only → `EMPTY`; BOM-only → `EMPTY`;
    `notes/2026-09-09-notes-final-v2.md` → `EMPTY`; `notes/scratch.md` → `NOT_TEXT`;
    invalid UTF-8, U+0000, >10 % control chars → `NOT_TEXT`; `IOException` → `UNREADABLE`;
    `\r\n`, `\r`, `\n` give the same lines with no `\r`; a BOM does not shift line numbers.
  - Done when: `mvn test "-Dtest=NoteReaderTest"` → green.

- [x] **T-07 MarkdownMasker** [P]
  - Covers: FR-1.8, EC-27, spec §4.2
  - Files: `main/parser/MarkdownMasker.java`, `test/parser/MarkdownMaskerTest.java`
  - Depends on: T-01
  - Test first: `MarkdownMaskerTest` — front matter region (closed by `---` or `...`;
    unclosed → line 1 is live); ```` ``` ```` and `~~~` fences incl. longer closing fence and
    unclosed fence; blockquotes at any depth, lazy continuation live; multi-line and inline
    `<!-- -->` with live text after `-->`. Sample: the decoy lines in
    `notes/2026-09-21-incident-review.md` and `notes/2026-10-09-security-review.md` are masked.
  - Done when: `mvn test "-Dtest=MarkdownMaskerTest"` → green.

- [x] **T-08 FrontMatterParser** [P]
  - Covers: FR-1.3, FR-1.4, EC-28 (front matter), spec §4.3
  - Files: `main/parser/FrontMatterParser.java`, `test/parser/FrontMatterParserTest.java`
  - Depends on: T-01
  - Test first: `FrontMatterParserTest` — keys case-insensitive; unquoted ISO date (loaded as
    `Date`/`LocalDate`) and quoted string both returned as text; attendees as flow list, block
    list and comma string; invalid YAML → empty result, not an exception. Sample:
    `notes/2026-09-16-standup.md` → Anita Desai, Lena Fischer, Meera Iyer (AC-FR-1.4).
  - Done when: `mvn test "-Dtest=FrontMatterParserTest"` → green.

- [x] **T-09 NoteHeaderParser: title, Date line, Attendees line**
  - Covers: FR-1.3, FR-1.4, spec §4.3 (A-7 precedence)
  - Files: `main/parser/NoteHeaderParser.java`, `test/parser/NoteHeaderParserTest.java`
  - Depends on: T-07, T-08
  - Test first: `NoteHeaderParserTest` — first `#` heading with optional `Meeting:` prefix;
    title falls back to file stem; `Date:` raw value captured (parsing is M3); attendees split
    on `,`/`;`, `(remote)` dropped, whitespace collapsed; front matter beats live lines; masked
    lines ignored.
  - Done when: `mvn test "-Dtest=NoteHeaderParserTest"` → green.

- [x] **T-10 ActionItemScanner: checkboxes and ACTION: lines**
  - Covers: FR-1.5, FR-1.7, FR-1.11, EC-28 (bullets, nesting, outside section), spec §4.4
  - Files: `main/parser/ActionItemScanner.java`, `main/parser/RawActionItem.java`,
    `test/parser/ActionItemScannerTest.java`
  - Depends on: T-06, T-07
  - Test first: `ActionItemScannerTest` — `-`/`*`/`+` with any indentation; `[ ]` open,
    `[x]`/`[X]` done; nested item independent with its own line number; `ACTION:` upper-case
    only; masked lines produce nothing; items found outside an "Action items" heading.
    Sample: `notes/2026-09-30-q4-offsite.md` yields the `-`, `*`, `+`, nested and `ACTION:`
    items (AC-FR-1.5).
  - Done when: `mvn test "-Dtest=ActionItemScannerTest"` → green.

- [x] **T-11 TableParser** [P]
  - Covers: FR-1.6, spec §4.4 (tables)
  - Files: `main/parser/TableParser.java`, `test/parser/TableParserTest.java`
  - Depends on: T-06, T-07
  - Test first: `TableParserTest` — header with Owner/Action/Due in any order and case, extra
    columns ignored; delimiter row required; rows end at first line without `|`; empty rows
    skipped; escaped `\|` kept in a cell; each row → open raw item with owner cell, action
    cell and due cell, and its own line number. Sample: the table row in the offsite note
    (Anita, "Refresh the brand kit", `2026-10-09`).
  - Done when: `mvn test "-Dtest=TableParserTest"` → green.

- [x] **T-12 OwnerPhraseParser** [P]
  - Covers: FR-1.9 (owner part), EC-4, EC-5, EC-6, EC-7, EC-9, spec §4.5 steps 1–3, A-10
  - Files: `main/parser/OwnerPhraseParser.java`, `main/parser/OwnerPhrase.java`,
    `test/parser/OwnerPhraseParserTest.java`
  - Depends on: T-01
  - Test first: `OwnerPhraseParserTest` — every "Owner phrase" cell of the §4.5 example table;
    `Priya N.`, `Priya N`, `Priya Shah` → first + initial/surname; `Anita & Rahul` → two
    persons in order; `Lena (with Priya)` → Lena + helper; `@anita:` and `@Anita:` → `anita`;
    `Someone`/`TBD`/`Everyone`/`Team` keywords; `Book the venue` → no owner; `A and B` → not
    split; owner cell of a table parsed without `to`.
  - Done when: `mvn test "-Dtest=OwnerPhraseParserTest"` → green.

---

## M3 — Date resolver and complete note parse

- [ ] **T-13 DateExpressionGrammar**
  - Covers: FR-1.10, EC-13, EC-14, spec §5.1
  - Files: `main/resolver/DateExpressionGrammar.java`,
    `test/resolver/DateExpressionGrammarTest.java`
  - Depends on: T-01
  - Test first: `DateExpressionGrammarTest` — each `EXPR` kind is recognised and classified
    (ISO, DMY, MDY with ordinals and optional year, NEXT_WD, EOD_TMRW, EOD, TOMORROW,
    END_NEXT_WK, END_MONTH, MID_MONTH, WD); order holds (`EOD tomorrow` ≠ `EOD`,
    `next Tuesday` ≠ `Tuesday`, `Wed 16 Sep` is DMY); boundary rejects `Fridays`, `10%`;
    accepts `Friday.` and `Friday,`.
  - Done when: `mvn test "-Dtest=DateExpressionGrammarTest"` → green.

- [ ] **T-14 MeetingDateParser with file-name fallback** [P]
  - Covers: FR-1.3, EC-26, spec §4.3 (date forms, A-8, A-9)
  - Files: `main/resolver/MeetingDateParser.java`, `test/resolver/MeetingDateParserTest.java`
  - Depends on: T-13
  - Test first: `MeetingDateParserTest` — `2026-09-01`, `9 September 2026`,
    `Monday, 14 September 2026` parse; weekday prefix not checked; missing year, `sometime
    last week`, `2026-02-30` do not parse; fallback to a valid `YYYY-MM-DD` file-name prefix
    is flagged as `FILENAME`; no value and no file-name date → none.
  - Done when: `mvn test "-Dtest=MeetingDateParserTest"` → green.

- [ ] **T-15 DueDateResolver** [P]
  - Covers: FR-1.10, EC-14, EC-15, EC-16, EC-17, EC-18, EC-19, spec §5.3, §5.4, A-11
  - Files: `main/resolver/DueDateResolver.java`, `main/resolver/DueResolution.java`,
    `test/resolver/DueDateResolverTest.java`
  - Depends on: T-13
  - Test first: `DueDateResolverTest` parameterised over **every** row of spec §5.4 (incl.
    `by 5 Jan` on 2026-12-20 → 2027-01-05, Friday meeting → +7, `next Tuesday` on 2026-10-05 →
    2026-10-13, `end of next week` on 2026-09-03 → 2026-09-11); `31 Sep` and `2026-02-30` →
    `Unresolvable(raw)`; 29 Feb roll-over re-validated; table cells `-`, `—`, `n/a`, empty →
    no due; `next sprint` → `Unresolvable`.
  - Done when: `mvn test "-Dtest=DueDateResolverTest"` → green.

- [ ] **T-16 DuePhraseExtractor and task cleanup**
  - Covers: FR-1.9 (due + task), FR-1.10, EC-12, EC-13, EC-6 (helper text), spec §4.5
    steps 4–6, §5.2
  - Files: `main/parser/DuePhraseExtractor.java`, `test/parser/DuePhraseExtractorTest.java`
  - Depends on: T-12, T-13
  - Test first: `DuePhraseExtractorTest` — every row of the §4.5 example table (due phrase and
    task columns, AC-FR-1.9); rightmost `by`/`due` wins (`cut cloud costs by 10% — proposal
    by 2026-10-09`); trailing `tomorrow`; `on`/`from`/`for`/`before` and `by 10%` keep text and
    give no due; helper appended as ` (with Priya)`; trailing `—`, `,`, `.` stripped; no due
    phrase → none (EC-12).
  - Done when: `mvn test "-Dtest=DuePhraseExtractorTest"` → green.

- [ ] **T-17 Complete ParsedNote assembly (incl. NO_DATE)**
  - Covers: FR-1.3–FR-1.11, EC-25 (`NO_DATE`), EC-26, EC-27, EC-28, spec §4.1 rule 4
  - Files: `main/parser/ParsedNote.java`, `main/parser/NoteReader.java` (assembly),
    `main/parser/NoteReadResult.java`, `test/parser/ParsedNoteSampleTest.java`
  - Depends on: T-06 … T-16
  - Test first: `ParsedNoteSampleTest` over the real `notes/`: 35 `.md` files → 3 malformed
    with distinct reasons (`untitled.md` → `NO_DATE`); `2026-10-03-sales-pipeline.md` → date
    2026-10-03 from `FILENAME`; AC-FR-1.3 dates; AC-FR-1.4 attendees; `2026-10-02-finance-sync.md`
    → 4 raw items without `\r`; `2026-09-16-standup.md` → 2 raw items; no raw item for
    "buy hardware tokens" or "Owner to remediate finding" (AC-EC-27); AC-FR-1.9 and
    AC-FR-1.10 strings split correctly.
  - Done when: `mvn test "-Dtest=ParsedNoteSampleTest,NoteReaderTest"` → green.

---

## M4 — Identity and deduplication

- [ ] **T-18 PeopleConfigLoader and PeopleDirectory, plus people fixtures** [P]
  - Covers: FR-1.16, FR-4.1, EC-32, EC-36 (load error), spec §6.3, §10.1, A-17, D-8
  - Files: `main/resolver/PeopleConfigLoader.java`, `main/resolver/PeopleDirectory.java`,
    `tres/people/people-nine.yaml`, `tres/people/people-no-sender.yaml`,
    `tres/people/people-lena-no-email.yaml`, `test/resolver/PeopleDirectoryTest.java`
  - Depends on: T-01
  - Test first: `PeopleDirectoryTest` — full name (any case) and alias `Priya N` select Priya
    Nair; shared alias → ambiguous; `Priya` → no match with candidates Priya Nair, Priya Shah;
    `Sam` → no match with candidate Sam Okafor (D-8); missing file → "absent" (empty
    directory); invalid YAML or wrong shape → `UsageException`; `sender` optional.
  - Done when: `mvn test "-Dtest=PeopleDirectoryTest"` → green.

- [ ] **T-19 IdentityResolver**
  - Covers: EC-4, EC-5, EC-8, EC-9, EC-10, EC-11, D-3, spec §6.2, A-12
  - Files: `main/resolver/IdentityResolver.java`, `main/resolver/OwnerResolution.java`,
    `test/resolver/IdentityResolverTest.java`
  - Depends on: T-12, T-18
  - Test first: `IdentityResolverTest` — Someone/TBD/missing → NONE; Everyone/Team → GROUP;
    single attendee match → RESOLVED (Rahul → Mehta vs Verma by attendee list); initial picks
    `Priya N.` vs `Priya S.`; two matching attendees → AMBIGUOUS with both, `AMBIGUOUS_OWNER`;
    no attendees → people config (Sam → Sam Okafor, Rahul → ambiguous); alias match; nobody →
    AMBIGUOUS with zero candidates and `UNKNOWN_OWNER`; `@anita` → Anita Desai.
  - Done when: `mvn test "-Dtest=IdentityResolverTest"` → green.

- [ ] **T-20 TaskNormalizer with the reference set** [P]
  - Covers: EC-1, EC-2, AC-EC-1, AC-EC-2, spec §7.1
  - Files: `main/dedup/TaskNormalizer.java`, `test/dedup/TaskNormalizerTest.java`
  - Depends on: T-01
  - Test first: `TaskNormalizerTest` parameterised — for each of the 18 AC-EC-1 rows, the
    cleaned task texts of all its mentions (copied from the actual notes after owner/due
    removal) give one key; every AC-EC-2 pair gives different keys; `—`, `’`, `%`, articles and
    case are ignored. If a row cannot be made equal under §7.1, stop and propose a spec change.
  - Done when: `mvn test "-Dtest=TaskNormalizerTest"` → green.

- [ ] **T-21 DedupKey** [P]
  - Covers: EC-3, EC-6, spec §7.2
  - Files: `main/dedup/DedupKey.java`, `test/dedup/DedupKeyTest.java`
  - Depends on: T-19, T-20
  - Test first: `DedupKeyTest` — `P:<id>`, `A:<first>[.<initial>]:<sorted ids>` (empty list
    allowed, candidate order irrelevant), `G`, `N`; two resolved owners with the same task →
    different keys; same owner and similar task → equal keys.
  - Done when: `mvn test "-Dtest=DedupKeyTest"` → green.

- [ ] **T-22 ItemProjector** [P]
  - Covers: EC-20, EC-21, EC-22, EC-24, EC-35, D-2, FR-1.13, spec §7.4, A-14
  - Files: `main/dedup/ItemProjector.java`, `main/dedup/MentionView.java`,
    `main/dedup/Projection.java`, `test/dedup/ItemProjectorTest.java`
  - Depends on: T-01
  - Test first: `ItemProjectorTest` — task text and raw owner from earliest mention; due from
    latest mention with a due phrase, a later dateless mention keeps it (EC-20, both
    examples); raw-only due kept as `due_raw`; status from latest checkbox (EC-21, EC-22);
    manual done sticky and later `[ ]` → `STATUS_CONFLICT` (EC-24); `[x]` then `[ ]` → open
    with "reopened by file:line" (D-2); single open mention stays open (EC-35); result
    independent of input order; source = latest mention file.
  - Done when: `mvn test "-Dtest=ItemProjectorTest"` → green.

---

## M5 — Repositories and the `ingest` command

- [ ] **T-23 Person and MeetingNote repositories** [P]
  - Covers: FR-1.4, FR-1.13, spec §3.2, A-5
  - Files: `main/repository/PersonRepository.java`,
    `main/repository/MeetingNoteRepository.java`,
    `test/repository/PersistenceRepositoriesTest.java`
  - Depends on: T-03
  - Test first: `PersistenceRepositoriesTest#person*` — upsert by `name_key` returns the same
    id; first/last name derived. `#meetingNote*` — upsert by real path; attendees replaced on
    re-upsert in position order; `notes/x.md` and `./notes/x.md` → one row.
  - Done when: `mvn test "-Dtest=PersistenceRepositoriesTest"` → green.

- [ ] **T-24 ActionItem and Mention repositories** [P]
  - Covers: FR-1.12, FR-1.13, EC-23, FR-4.8 (column), spec §3.3, §7.5
  - Files: `main/repository/ActionItemRepository.java`,
    `main/repository/MentionRepository.java`, `test/repository/PersistenceRepositoriesTest.java`
  - Depends on: T-03
  - Test first: `PersistenceRepositoriesTest#item*` — insert returns increasing ids; find by
    `(owner_key, task_key)`; update projected fields; candidates stored and read.
    `#mention*` — upsert on `(note, line, item)`; unchanged mention reports "no change";
    changed `checked`/due reports "changed"; mentions never deleted; one line may hold two
    items.
  - Done when: `mvn test "-Dtest=PersistenceRepositoriesTest"` → green.

- [ ] **T-25 IngestReport repository** [P]
  - Covers: FR-1.14, spec §3.3, §11.3
  - Files: `main/repository/IngestReportRepository.java`,
    `test/repository/PersistenceRepositoriesTest.java`
  - Depends on: T-03
  - Test first: `PersistenceRepositoriesTest#report*` — a report with counts and ordered
    SKIPPED / WARNING / IGNORED entries round-trips; entry codes outside §11.3 are rejected.
  - Done when: `mvn test "-Dtest=PersistenceRepositoriesTest"` → green.

- [ ] **T-26 IngestService: folder listing, skips and ignored files**
  - Covers: FR-1.1, FR-1.2, FR-1.14 (skips, ignored), EC-25, EC-29, NFR-5, NFR-6,
    spec §4.1 rule 5, §7.3 steps 1–3, A-18
  - Files: `main/service/IngestService.java`, `main/service/IngestReport.java`,
    `test/service/IngestServiceTest.java`, `tres/fixtures/four-items/…`
  - Depends on: T-17, T-23, T-25
  - Test first: `IngestServiceTest#listing*` — only direct `.md` children (extension
    case-insensitive) are read; subfolders → `DIRECTORY`, `.txt` → `NOT_MARKDOWN`; malformed
    notes → `SKIPPED` with reason, run continues; a parser that throws → `PARSE_ERROR`;
    missing/unlistable folder → `UsageException`; notes processed in
    `(meeting_date, file_name)` order; a database error is **not** swallowed.
  - Done when: `mvn test "-Dtest=IngestServiceTest"` → green.

- [ ] **T-27 IngestService: items, dedup, mentions, counts**
  - Covers: FR-1.9–FR-1.13, EC-1, EC-3, EC-6, EC-20, EC-21, EC-22, spec §7.3 steps 4–5, §7.5
  - Files: `main/service/IngestService.java`, `test/service/IngestServiceTest.java`,
    `tres/fixtures/open-and-done/…`
  - Depends on: T-15, T-19, T-21, T-22, T-24, T-26
  - Test first: `IngestServiceTest#items*` — `four-items/` → 4 items with distinct ids
    (AC-FR-1.12); `open-and-done/` → a open, b done (AC-FR-1.11); the same item in two notes →
    one item, two mentions; `A & B` → two items sharing one line; counts created / updated /
    marked done are correct; due dates resolved against the meeting date; one transaction per
    note.
  - Done when: `mvn test "-Dtest=IngestServiceTest"` → green.

- [ ] **T-28 IngestService: warnings and status conflicts**
  - Covers: FR-1.14 (warnings), EC-10, EC-11, EC-26, D-2, spec §5.3 (`UNRESOLVED_DUE`), §7.4,
    §11.3
  - Files: `main/service/IngestService.java`, `test/service/IngestServiceTest.java`,
    `tres/fixtures/reopen/…`, `tres/fixtures/invalid-due/…`
  - Depends on: T-27
  - Test first: `IngestServiceTest#warnings*` — `AMBIGUOUS_OWNER` with candidates and item id;
    `UNKNOWN_OWNER`; `MISSING_ATTENDEES` once per note; `DATE_FALLBACK`; `UNRESOLVED_DUE` for
    `by 31 Sep` and table `next sprint` (due NULL, raw kept); `reopen/` → item open with a
    reopened `STATUS_CONFLICT`; warnings sorted by `(file_name, line_no)`.
  - Done when: `mvn test "-Dtest=IngestServiceTest"` → green.

- [ ] **T-29 IngestSummaryRenderer and IngestCommand**
  - Covers: FR-1.14, FR-1.15, FR-1.16, NFR-3, AC-FR-1.15, spec §10.2 (`ingest`)
  - Files: `main/cli/IngestCommand.java`, `main/cli/render/IngestSummaryRenderer.java`,
    `test/cli/IngestCommandTest.java`
  - Depends on: T-04, T-28
  - Test first: `IngestCommandTest` — summary layout as in spec §10.2 (counts line, Skipped,
    Warnings, Ignored, `… : none` when empty); no `--db` → `actiontrack.db` created in the
    temp working dir; `--db <tmp>/x.db` used instead; `--people other.yaml` read; no people
    file → still exit 0; missing folder → exit 2 with a one-line stderr message.
  - Done when: `mvn test "-Dtest=IngestCommandTest,CliLayeringGuardTest"` → green.

- [ ] **T-30 Sample-set smoke ingest**
  - Covers: AC-FR-1.1, AC-FR-1.2, AC-EC-25, AC-EC-29, NFR-5
  - Files: `test/integration/SampleSetSmokeTest.java`
  - Depends on: T-29
  - Test first: `SampleSetSmokeTest` — `ingest notes/` with `people-nine.yaml` into a temp DB:
    exit 0; 35 `.md` read, 3 skipped with reasons `EMPTY`, `NOT_TEXT`, `NO_DATE`;
    `2026-09-19-offsite-draft.txt` ignored and source of no mention.
  - Done when: `mvn test "-Dtest=SampleSetSmokeTest"` → green.

- [ ] **T-31 Idempotent re-ingest and edited notes**
  - Covers: EC-23, FR-1.12, NFR-7, D-7, AC-EC-23
  - Files: `test/integration/ReingestIntegrationTest.java`, `tres/fixtures/edited/2026-09-02-standup.md`
  - Depends on: T-30
  - Test first: `ReingestIntegrationTest` — second ingest of `notes/` → `0 created, 0 updated,
    0 marked done`, same item count and every (owner, task) → same id; a temp copy of `notes/`
    with `2026-09-02-standup.md` replaced by the edited fixture → one new item, the original
    item still exists with its old mention.
  - Done when: `mvn test "-Dtest=ReingestIntegrationTest"` → green.

---

## M6 — `list` and `done`

- [ ] **T-32 ItemQueryService**
  - Covers: FR-2.1–FR-2.8, FR-2.10, EC-12, spec §6.3 (`--owner`), §8
  - Files: `main/service/ItemQueryService.java`, `main/service/ItemView.java`,
    `main/service/ListQuery.java`, `test/service/ItemQueryServiceTest.java`,
    `tres/fixtures/sorting/…`, `tres/fixtures/due-boundary/…`
  - Depends on: T-28, T-02
  - Test first: `ItemQueryServiceTest` — default = open + overdue; `sorting/` → 09-03, 09-04,
    no date (AC-FR-2.2); `due-boundary/` → open on 2026-09-30, overdue on 2026-10-02
    (AC-FR-2.10); `--status open|done|overdue`, `--all`; `--owner` by full name / alias /
    `none` (NONE+GROUP) / `ambiguous` (with candidates); falls back to `person.full_name`
    without a config; unknown owner → empty; `--due-before` strict, excludes no-date items;
    filters AND; dateless items never overdue; source = latest mention; mentions and
    last follow-up included.
  - Done when: `mvn test "-Dtest=ItemQueryServiceTest"` → green.

- [ ] **T-33 ItemTableRenderer and ListCommand** 
  - Covers: FR-2.1, FR-2.3, FR-2.6, FR-2.11, NFR-3, spec §10.2 (`list`)
  - Files: `main/cli/ListCommand.java`, `main/cli/render/ItemTableRenderer.java`,
    `test/cli/ListCommandTest.java`
  - Depends on: T-32, T-04
  - Test first: `ListCommandTest#table*` on the ingested sample set — header `ID STATUS OWNER
    DUE TASK SOURCE`; owner column forms (resolved, `Priya? (Priya Nair | Priya Shah)`,
    `(unknown)`, `(group)`, `(none)`), `-` and `? (<raw>)` due; AC-FR-2.1 (no done rows; Anita's
    "share updated wireframes" source `2026-09-22-quote-portal-weekly.md`); AC-FR-2.3;
    AC-FR-2.11 `No items match.` exit 0; `--status` with `--all` → 2; bad `--today` /
    `--due-before` / `--status` value → 2.
  - Done when: `mvn test "-Dtest=ListCommandTest"` → green.

- [ ] **T-34 ItemJsonRenderer (`list --json`)** [P]
  - Covers: FR-2.9, NFR-7, AC-FR-2.9, spec §10.2 (JSON), A-19
  - Files: `main/cli/render/ItemJsonRenderer.java`, `main/cli/ListCommand.java`,
    `test/cli/ListCommandTest.java`
  - Depends on: T-33
  - Test first: `ListCommandTest#json*` — valid JSON array, same ids in the same order as the
    table; key order exactly as spec §10.2; Priya Nair's Acme-quote item has 3 mentions with
    file, meetingDate, line, checked; `lastFollowup` null until a follow-up; no match → `[]`
    exit 0; output uses `\n` only.
  - Done when: `mvn test "-Dtest=ListCommandTest"` → green.

- [ ] **T-35 DoneService and DoneCommand** [P]
  - Covers: FR-3.1, FR-3.2, EC-30, AC-FR-3.1, AC-FR-3.2, AC-EC-30, spec §10.2 (`done`)
  - Files: `main/service/DoneService.java`, `main/service/DoneResult.java`,
    `main/cli/DoneCommand.java`, `test/service/DoneServiceTest.java`,
    `test/cli/DoneCommandTest.java`
  - Depends on: T-24, T-04, T-02
  - Test first: `DoneServiceTest` — open → `DONE`/`MANUAL` with `manual_done_at` from the
    `Clock`; already done → unchanged, flagged; unknown id → `NotFoundException`.
    `DoneCommandTest` — `Marked #N done: <task>`; `#N is already done: …` exit 0; `done 9999`
    → stderr message, exit 3, nothing changed; `done abc` → exit 2; N then appears in
    `list --status done` and not in default `list`.
  - Done when: `mvn test "-Dtest=DoneServiceTest,DoneCommandTest"` → green.

- [ ] **T-36 Manual done stays sticky on re-ingest**
  - Covers: EC-24, AC-EC-24, A-14
  - Files: `test/integration/ManualDoneConflictIntegrationTest.java`,
    `tres/fixtures/later-open-mention/2026-10-20-billing-followup.md`
  - Depends on: T-35, T-31
  - Test first: `ManualDoneConflictIntegrationTest` — ingest sample set; `done` Rahul Verma's
    "write the migration runbook"; advance the fixed `Clock`; ingest a temp folder containing
    the sample set plus `later-open-mention/` → item still done, summary has `STATUS_CONFLICT`
    for that id; a second ingest reports the conflict again.
  - Done when: `mvn test "-Dtest=ManualDoneConflictIntegrationTest,ReopenIntegrationTest"` →
    green (`ReopenIntegrationTest` covers D-2 end to end with `fixtures/reopen/`; write it in
    this task too).

---

## M7 — `followup` and the Gmail (MCP) drafting step

- [ ] **T-37 MailDraftPort, FileMailDraftAdapter, OwnerSlug, FakeMailDraftPort** [P]
  - Covers: FR-4.2 (file, overwrite), FR-4.6, spec §9.3, §9.4
  - Files: `main/mail/MailDraftPort.java`, `main/mail/Draft.java`, `main/mail/DraftRef.java`,
    `main/mail/OwnerSlug.java`, `main/mail/FileMailDraftAdapter.java`,
    `test/mail/FakeMailDraftPort.java`, `test/mail/OwnerSlugTest.java`,
    `test/mail/FileMailDraftAdapterTest.java`
  - Depends on: T-02
  - Test first: `OwnerSlugTest` — `Rahul Verma` → `rahul-verma`; accents removed; punctuation
    runs → one `-`. `FileMailDraftAdapterTest` — path `drafts/<slug>-<date>.md` under the
    working dir; `drafts/` created; format: `To:`, `Subject:`, blank line, body without final
    newline added; UTF-8 en dash survives; second save overwrites, one file only.
    `MailDraftPort` has exactly one method, `save` (reflection assertion).
  - Done when: `mvn test "-Dtest=OwnerSlugTest,FileMailDraftAdapterTest,NoSendGuardTest"` → green.

- [ ] **T-38 DraftComposer** [P]
  - Covers: FR-4.2 (recipient, subject), FR-4.3, EC-12 (no due date), spec §9.2, A-16
  - Files: `main/mail/DraftComposer.java`, `test/mail/DraftComposerTest.java`
  - Depends on: T-01
  - Test first: `DraftComposerTest` — subject `Open action items – Rahul Verma – 2026-10-15`
    (U+2013); body starts `Hi Rahul,`; intro line; Overdue before Open; empty section omitted
    with its heading; item line `- <task> — due <date>|no due date — <title>, <date>`; items
    sorted like `list`; ends `Thanks,\nJordan Lee`, or `Thanks,` alone with no sender.
  - Done when: `mvn test "-Dtest=DraftComposerTest"` → green.

- [ ] **T-39 FollowupService**
  - Covers: FR-4.1, FR-4.2, FR-4.5, FR-4.8, EC-31, EC-32, EC-33, EC-36, spec §9.1, D-8
  - Files: `main/service/FollowupService.java`, `main/service/FollowupResult.java`,
    `main/repository/ActionItemRepository.java` (set `last_followup_on`),
    `test/service/FollowupServiceTest.java`
  - Depends on: T-18, T-32, T-37, T-38
  - Test first: `FollowupServiceTest` with `FakeMailDraftPort` — only RESOLVED, OPEN items of
    that person (no done, no other owner, no ambiguous/group/none); `last_followup_on = today`
    set only on included items, after the save; fake throws → no DB change; missing config →
    `UsageException` naming the path; unknown / ambiguous / first-name-only → `NotFoundException`
    with candidates; no open items → "nothing to follow up" result, no save (also when email
    is missing); open items but no email → `NotFoundException` naming the person.
  - Done when: `mvn test "-Dtest=FollowupServiceTest"` → green.

- [ ] **T-40 DraftConsoleRenderer and FollowupCommand**
  - Covers: FR-4.1–FR-4.5, FR-4.8, EC-31–EC-33, EC-36, AC-FR-4.1–4.5, AC-FR-4.8,
    AC-EC-31–33, AC-EC-36, AC-EC-12 (follow-up part), spec §10.2 (`followup`)
  - Files: `main/cli/FollowupCommand.java`, `main/cli/render/DraftConsoleRenderer.java`,
    `test/cli/FollowupCommandTest.java`
  - Depends on: T-39, T-04
  - Test first: `FollowupCommandTest` (sample set, `people-nine.yaml`, real
    `FileMailDraftAdapter` in a temp working dir) — `followup "Priya N"` → Priya Nair;
    `followup "Rahul Verma" --today 2026-10-15` → `drafts/rahul-verma-2026-10-15.md` with his
    email and subject, overwritten on re-run, stdout has path + draft; no Rahul Mehta or
    ambiguous "Rahul" items; `list --json` shows `lastFollowup` 2026-10-15 only on included
    items; Sam Okafor's draft shows "share the VPN guide — no due date"; all-done person →
    nothing to follow up, exit 0, no file; `followup Priya` → both names, exit 3; `Zed` → 3;
    `people-lena-no-email.yaml` → 3; no config → 2 naming the path; bad `--today` → 2.
  - Done when: `mvn test "-Dtest=FollowupCommandTest,CliLayeringGuardTest"` → green.

- [ ] **T-41 Gmail drafting runbook and send-tool deny rule** [P]
  - Covers: FR-4.6, FR-4.7, EC-34, AC-FR-4.7, AC-EC-34, spec §9.5, D-1
  - Files: `docs/gmail-drafting.md`, `.claude/settings.json`
  - Depends on: T-37 (file format), and the confirmed Gmail MCP connector tool names
    (**ask the user** — not known yet)
  - Test first: write the manual check script in the runbook before using it: (a) connector on
    → exactly one Gmail draft whose to/subject/body equal the file, no send tool in the
    transcript; (b) connector off → file checksum unchanged, message "no Gmail draft was
    created", no other route tried.
  - Done when: `mvn test "-Dtest=NoSendGuardTest"` → green, `.claude/settings.json` parses as
    JSON with a `deny` entry for every connector send tool, and both manual checks (a) and (b)
    are run on `drafts/rahul-verma-2026-10-15.md` with the result recorded under this task.

---

## M8 — Hardening on the full `notes/` sample set

- [ ] **T-42 Sample-set ingest acceptance**
  - Covers: AC-FR-1.1–AC-FR-1.8, AC-FR-1.13, AC-FR-1.14, AC-EC-25–AC-EC-29
  - Files: `test/integration/SampleSetIngestIntegrationTest.java`
  - Depends on: T-30
  - Test first: `SampleSetIngestIntegrationTest#ingest*` — meeting dates (AC-FR-1.3),
    attendees (1.4), all offsite bullet kinds (1.5), Anita's brand-kit table item due
    2026-10-09 (1.6), Karan's offsite summary due 2026-10-01 (1.7), exactly one Karan refund
    item with no due (1.8), Acme-quote item with three source files and dates (1.13), summary
    content incl. ambiguous-owner, date-fallback and missing-attendees warnings (1.14);
    AC-EC-25–29 (skips, fallback, decoys, CRLF / front matter counts, ignored `.txt`).
  - Done when: `mvn test "-Dtest=SampleSetIngestIntegrationTest"` → green.

- [ ] **T-43 Sample-set dedup reference set** [P]
  - Covers: AC-EC-1, AC-EC-2, AC-EC-3, AC-EC-20, AC-EC-21, AC-EC-22
  - Files: `test/integration/SampleSetDedupIntegrationTest.java`
  - Depends on: T-30
  - Test first: `SampleSetDedupIntegrationTest` — parameterised over the 18 AC-EC-1 rows:
    exactly one item per (owner, normalised task) with the stated mention dates, `[x]` marks,
    status and due; every AC-EC-2 pair is two items; Priya-Nair vs Priya-Shah "Priya to X" →
    two items (AC-EC-3); AC-EC-20/21/22 assertions.
  - Done when: `mvn test "-Dtest=SampleSetDedupIntegrationTest"` → green.

- [ ] **T-44 Sample-set owners and dates; no people config** [P]
  - Covers: AC-EC-4–AC-EC-19, AC-EC-35, AC-FR-1.16, AC-EC-11 (no config)
  - Files: `test/integration/SampleSetOwnersDatesIntegrationTest.java`,
    `test/integration/SampleSetNoPeopleIntegrationTest.java`
  - Depends on: T-30, T-32
  - Test first: `SampleSetOwnersDatesIntegrationTest` — none/group items (AC-EC-4, 5, incl.
    `list --owner none`); `&` and `(with Priya)` (AC-EC-6); `@anita` due 2026-09-21 (AC-EC-7);
    Rahul/Priya resolution (AC-EC-8, 9); the 5 ambiguous items with two candidates and warnings
    (AC-EC-10); 09-23 standup with config (AC-EC-11); due-date examples (AC-EC-12–19);
    runbook open with `--today 2026-12-02` (AC-EC-35). `SampleSetNoPeopleIntegrationTest` —
    ingest + `list` succeed without `people.yaml`; 09-23 Sam and Rahul both unresolved with
    warnings; `--people other.yaml` is read.
  - Done when: `mvn test "-Dtest=SampleSetOwnersDatesIntegrationTest,SampleSetNoPeopleIntegrationTest"`
    → green.

- [ ] **T-45 Error output, determinism, notes untouched** [P]
  - Covers: NFR-4, NFR-6, NFR-7, AC-NFR-3, AC-NFR-4, AC-NFR-6, AC-NFR-7, AC-FR-2.4–2.8
    (sample set)
  - Files: `test/cli/ErrorOutputTest.java`, `test/cli/DeterminismTest.java`,
    `test/cli/NotesUntouchedTest.java`, `test/cli/ListCommandTest.java`
  - Depends on: T-36, T-40
  - Test first: `ErrorOutputTest` — every error case in spec §10.2 prints one or two sentences
    to stderr, nothing on stdout, no stack trace without `--verbose`, one with it.
    `DeterminismTest` — two fresh DBs from the same notes and `--today` → byte-identical
    `list --json`. `NotesUntouchedTest` — SHA-256 of every file in `notes/` equal before and
    after ingest, list, done, followup. `ListCommandTest#sampleSet*` — AC-FR-2.4 to 2.8 with
    `--today 2026-10-15` (Priya Shah filter, none/ambiguous, status counts open + done = all,
    `--due-before` excludes Karan's ledger item, combined Rahul Verma filter).
  - Done when: `mvn test "-Dtest=ErrorOutputTest,DeterminismTest,NotesUntouchedTest,ListCommandTest"`
    → green.

- [ ] **T-46 Packaged-jar test: performance and offline**
  - Covers: NFR-1, NFR-2, AC-NFR-1, AC-NFR-2, AC-FR-4.6, spec §12.6, D-6
  - Files: `test/integration/PackagedJarIT.java`, `pom.xml` (failsafe config),
    `res/application.properties` (start-up tuning, only if needed)
  - Depends on: T-45
  - Test first: `PackagedJarIT` — `java -jar` `ingest notes/` into a temp DB in < 5 s
    wall-clock; `ingest`, `list`, `done`, `followup` all exit 0 with
    `-DsocksProxyHost=127.0.0.1 -DsocksProxyPort=9`.
  - Done when: `mvn verify "-Dit.test=PackagedJarIT"` → `BUILD SUCCESS` with
    `Tests run: …, Failures: 0, Errors: 0` for `PackagedJarIT`.

- [ ] **T-47 Traceability sweep and final build**
  - Covers: requirements §6 (all AC ids), spec §13
  - Files: `docs/tasks.md` (traceability table below), test classes only if a gap is found
  - Depends on: T-41 … T-46
  - Test first: fill the table below; any AC without a passing test gets a test (or a
    spec-change proposal) before this task is ticked.
  - Done when: `mvn clean verify` → `BUILD SUCCESS`; every row below has a test name or
    "manual (T-41, result recorded)"; `git status --porcelain notes/` prints nothing.

### AC → task traceability (completed in T-47)

| AC | Task(s) | Test |
|---|---|---|
| AC-FR-1.1, 1.2 | T-30, T-42 | `SampleSetSmokeTest`, `SampleSetIngestIntegrationTest` |
| AC-FR-1.3–1.8, 1.13, 1.14 | T-17, T-42 | `ParsedNoteSampleTest`, `SampleSetIngestIntegrationTest` |
| AC-FR-1.9, 1.10 | T-16, T-17 | `DuePhraseExtractorTest`, `ParsedNoteSampleTest` |
| AC-FR-1.11, 1.12 | T-27 | `IngestServiceTest` |
| AC-FR-1.15 | T-29 | `IngestCommandTest` |
| AC-FR-1.16 | T-29, T-44 | `IngestCommandTest`, `SampleSetNoPeopleIntegrationTest` |
| AC-FR-2.1, 2.3, 2.11 | T-33 | `ListCommandTest` |
| AC-FR-2.2, 2.10 | T-32 | `ItemQueryServiceTest` |
| AC-FR-2.4–2.8 | T-32, T-45 | `ItemQueryServiceTest`, `ListCommandTest` |
| AC-FR-2.9 | T-34, T-40 | `ListCommandTest`, `FollowupCommandTest` |
| AC-FR-3.1, 3.2 | T-35 | `DoneCommandTest` |
| AC-FR-4.1–4.5, 4.8 | T-40 | `FollowupCommandTest` |
| AC-FR-4.6 | T-05, T-46 | `NoSendGuardTest`, `PackagedJarIT` |
| AC-FR-4.7 | T-41 | manual |
| AC-EC-1–3, 20–22 | T-20, T-43 | `TaskNormalizerTest`, `SampleSetDedupIntegrationTest` |
| AC-EC-4–19, 35 | T-44 | `SampleSetOwnersDatesIntegrationTest` |
| AC-EC-23 | T-31 | `ReingestIntegrationTest` |
| AC-EC-24 | T-36 | `ManualDoneConflictIntegrationTest` |
| AC-EC-25–29 | T-30, T-42 | `SampleSetSmokeTest`, `SampleSetIngestIntegrationTest` |
| AC-EC-30 | T-35 | `DoneCommandTest` |
| AC-EC-31–33, 36 | T-40 | `FollowupCommandTest` |
| AC-EC-34 | T-41 | manual |
| AC-NFR-1, 2 | T-46 | `PackagedJarIT` |
| AC-NFR-3, 4 | T-45 | `ErrorOutputTest`, `*CommandTest` |
| AC-NFR-5 | T-30 | `SampleSetSmokeTest` |
| AC-NFR-6, 7 | T-45 | `NotesUntouchedTest`, `DeterminismTest` |
