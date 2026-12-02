# actiontrack — Specification

Status: draft for review · Date: 2026-12-02 · Implements: `docs/requirements.md` (draft of 2026-12-02)

This document says **how** actiontrack is built. `docs/requirements.md` says what it does and
wins on any conflict. Requirement ids (FR-x, EC-x, NFR-x, AC-x) refer to that document.

Decisions confirmed by the product owner on 2026-12-02 are marked **[D-n]**.
Assumptions are marked **[A-n]** and collected in §14; all were accepted on 2026-12-02.

---

## 0. Decisions log

| Id | Question | Decision |
|---|---|---|
| D-1 | Should the CLI call Gmail through the MCP Java SDK? | **No.** Follow the requirements: the CLI is offline and never contacts Gmail (FR-4.6, NFR-1). `MailDraftPort`'s production adapter writes the local draft file. Claude creates the Gmail draft from that file through its own Gmail MCP connector (FR-4.7), following the runbook in §9.5. There is no MCP Java SDK dependency. |
| D-2 | An item ticked `[x]` in one note appears as `[ ]` in a later note | **Latest mention wins**: the later `[ ]` reopens it. A manual `done` stays sticky (EC-24). |
| D-3 | Owner matches no attendee and nobody in the people config | Owner state **ambiguous with zero candidates**. The raw name is kept and an "unknown owner" warning is reported. The four owner states stay as they are. |
| D-4 | Persistence style | Plain JDBC through Spring's `JdbcClient`. No JPA or Hibernate. |
| D-5 | JSON writer for `list --json` | Jackson (`jackson-databind`) as a direct dependency. |
| D-6 | How NFR-2 is checked | `maven-failsafe-plugin` runs `PackagedJarIT` against the packaged jar in `mvn verify`. |
| D-7 | Mentions from an edited note's old version | Kept. Mentions are never deleted (§7.5). |
| D-8 | `followup <unique first name>` | Not found (exit 3), with the matching full name suggested. Only a full name or a unique alias selects a person. |

---

## 1. Architecture

### 1.1 Layers

```
cli  ──►  service  ──►  parser | resolver | dedup | repository | mail (port)
                                                    │                │
                                                 SQLite        drafts/*.md file
```

- **cli**: picocli command classes. They parse arguments, call one service method, and render
  the result. No business logic (CLAUDE.md hard rule). Rendering (tables, JSON, summaries)
  sits in `cli.render` and only formats values it is given.
- **service**: the use cases (`ingest`, `list`, `done`, `followup`). It coordinates the
  other packages, owns transactions and returns plain result records.
- **parser**: turns a file's bytes into a `ParsedNote` (or a `Malformed` result). It is pure:
  no database, no clock, no people config.
- **resolver**: due-date resolution (`DueDateResolver`), meeting-date parsing, owner identity
  resolution (`IdentityResolver`) and loading the people config (`PeopleDirectory`).
- **dedup**: task-text normalisation, dedup keys and the item projection (how an item's
  fields are derived from its mentions).
- **repository**: SQLite access through `JdbcClient`. One repository per aggregate. Opens the
  database file given by `--db` and runs Flyway.
- **mail**: `MailDraftPort` and its adapters, plus the draft template.
- **config**: Spring wiring: `Clock`, paths, the database provider.

### 1.2 Packages

Base package `com.example.actiontrack` **[A-1: groupId/base package is a placeholder]**.

| Package | Main types |
|---|---|
| `…` | `ActionTrackApplication` (Spring Boot entry point, sets the process exit code) |
| `….cli` | `RootCommand` (global options), `IngestCommand`, `ListCommand`, `DoneCommand`, `FollowupCommand`, `GlobalOptions` (mixin), `ExitCodes`, `CliExceptionHandler` |
| `….cli.render` | `IngestSummaryRenderer`, `ItemTableRenderer`, `ItemJsonRenderer`, `DraftConsoleRenderer` |
| `….service` | `IngestService`, `ItemQueryService`, `DoneService`, `FollowupService`, `TodayProvider`, result records (`IngestReport`, `ItemView`, `FollowupResult`, …), exceptions (`UsageException`, `NotFoundException`) |
| `….parser` | `NoteReader`, `MarkdownMasker`, `FrontMatterParser`, `NoteHeaderParser`, `ActionItemScanner`, `TableParser`, `OwnerPhraseParser`, `DuePhraseExtractor`, `ParsedNote`, `RawActionItem`, `NoteReadResult` |
| `….resolver` | `MeetingDateParser`, `DateExpressionGrammar`, `DueDateResolver`, `IdentityResolver`, `OwnerResolution`, `PeopleDirectory`, `PeopleConfigLoader` |
| `….dedup` | `TaskNormalizer`, `DedupKey`, `ItemProjector` |
| `….repository` | `DatabaseProvider`, `PersonRepository`, `MeetingNoteRepository`, `ActionItemRepository`, `MentionRepository`, `IngestReportRepository` |
| `….mail` | `MailDraftPort`, `Draft`, `DraftRef`, `FileMailDraftAdapter`, `DraftComposer`, `OwnerSlug` |
| `….config` | `ClockConfig`, `AppPaths` |
| `src/test/…mail` | `FakeMailDraftPort` |

### 1.3 Component diagram

```mermaid
flowchart LR
    user([User / shell]) --> cli

    subgraph cli["cli (picocli)"]
        RootCommand --> IngestCommand & ListCommand & DoneCommand & FollowupCommand
        render["cli.render<br/>table / JSON / summary"]
    end

    subgraph service
        IngestService
        ItemQueryService
        DoneService
        FollowupService
        TodayProvider
    end

    subgraph parser
        NoteReader --> MarkdownMasker --> NoteHeaderParser
        MarkdownMasker --> ActionItemScanner --> OwnerPhraseParser & DuePhraseExtractor
        ActionItemScanner --> TableParser
    end

    subgraph resolver
        MeetingDateParser
        DueDateResolver
        IdentityResolver --> PeopleDirectory
    end

    subgraph dedup
        TaskNormalizer
        ItemProjector
    end

    subgraph repository
        DatabaseProvider[("SQLite<br/>actiontrack.db<br/>Flyway V1")]
        Repos["Person / MeetingNote / ActionItem /<br/>Mention / IngestReport repositories"] --> DatabaseProvider
    end

    subgraph mail
        MailDraftPort{{"MailDraftPort"}}
        FileMailDraftAdapter -. implements .-> MailDraftPort
        DraftComposer
    end

    IngestCommand --> IngestService
    ListCommand --> ItemQueryService
    DoneCommand --> DoneService
    FollowupCommand --> FollowupService

    IngestService --> parser & resolver & dedup & Repos
    ItemQueryService --> Repos & TodayProvider & PeopleDirectory
    DoneService --> Repos
    FollowupService --> PeopleDirectory & Repos & DraftComposer & MailDraftPort & TodayProvider

    FileMailDraftAdapter --> drafts[/"drafts/&lt;slug&gt;-&lt;today&gt;.md"/]
    drafts -. "read by Claude (runbook §9.5)" .-> gmail[["Gmail MCP connector<br/>draft-creation tool only"]]
    TodayProvider --> Clock[(Clock bean)]
```

The dotted edge to Gmail is **outside the codebase**: it is Claude acting on a draft file.
No class in `src/main` depends on Gmail, MCP or the network.

---

## 2. Stack

The stack proposed in CLAUDE.md is **confirmed unchanged**. Details:

| Choice | Reason |
|---|---|
| Java 21, Maven | LTS; records, sealed types and pattern matching suit the parser's result types. Maven is what CLAUDE.md's commands assume. |
| Spring Boot 3.x, non-web (`spring-boot-starter`) | Dependency injection and config for a small CLI; makes swapping the `Clock` and `MailDraftPort` in tests trivial. `spring.main.web-application-type=none`, banner off, lazy initialisation on to keep start-up within NFR-2. |
| picocli via `picocli-spring-boot-starter` | Subcommands, typed options, usage help and exit-code mapping. Commands are Spring beans, so services are injected into them. |
| SQLite through JDBC (`org.xerial:sqlite-jdbc`) | A single local file (`./actiontrack.db`, FR-1.15), no server, works offline (NFR-1). The xerial driver is the JDBC driver that "SQLite through JDBC" implies. |
| Spring `JdbcClient` (from `spring-jdbc`) **[D-4]** | Explicit SQL; no ORM start-up cost; no SQLite dialect issues. |
| Flyway | Versioned schema (`V1__init.sql`, §3.3). Run programmatically by `DatabaseProvider` once `--db` is known (Spring's Flyway auto-configuration is disabled). Depending on the Flyway version, SQLite support may need the separate `flyway-database-…` module; this is checked when the build is set up. |
| SnakeYAML | Front matter and `people.yaml`. Already on the classpath through `spring-boot-starter`; no new dependency. |
| Jackson (`jackson-databind`) **[D-5]** | `list --json` output (§10.2): correct escaping, explicit key order. Not in the plain `spring-boot-starter`, so it is a direct dependency. |
| JUnit 5 + AssertJ | As proposed. `spring-boot-starter-test` brings both. |
| `maven-failsafe-plugin` **[D-6]** | Runs `PackagedJarIT` against the built jar in `mvn verify` (NFR-2 timing, NFR-1 smoke). Build plugin only. |
| Spotless + google-java-format | As proposed. Runs in `mvn verify`. |

Architecture rules (commands only call services; no send/network code) are enforced with
plain JUnit source-scanning tests (§12.5), not ArchUnit.

---

## 3. Data model

### 3.1 Tables

The brief named four tables (`action_item`, `person`, `meeting_note`, `ingest_report`).
Four helper tables are added because the requirements need one-to-many data **[A-4]**:

| Table | Why it exists |
|---|---|
| `person` | Every known person: from attendee lists and from the people config. Email and aliases are **not** stored; the people config is their single source (FR-4.2). |
| `meeting_note` | One row per ingested `.md` file: path, title, meeting date and how the date was found. |
| `meeting_attendee` | The attendees of a note (FR-1.4). Replaced on every re-ingest of that note. |
| `action_item` | One row per item. Holds the item's **projected** fields (§7.4) and the manual-done flag. |
| `action_item_candidate` | Candidate persons of an ambiguous item (EC-10, FR-2.5). |
| `mention` | One occurrence of an item in a note: source note, line, checkbox state, due phrase (FR-1.13). |
| `ingest_report` | One row per `ingest` run with its counts (FR-1.14). |
| `ingest_report_entry` | The skipped notes, warnings and ignored files of a run. |

Conventions:

- Dates are `TEXT` in ISO `yyyy-MM-dd`; timestamps are ISO-8601 UTC instants, taken from the
  injected `Clock`.
- Enumerations are `TEXT` with a `CHECK` constraint.
- Foreign keys are enforced by opening connections with `SQLiteConfig.enforceForeignKeys(true)`
  (a `PRAGMA` inside a Flyway migration would not persist).
- `busy_timeout` is 5000 ms; `synchronous=NORMAL`.

### 3.2 How source file and line are stored

- `meeting_note.path` is the note's absolute, normalised path (`toRealPath()`), and is the
  note's identity: ingesting `notes/` and `./notes/` hits the same rows. **[A-5]**
- `meeting_note.file_name` is the bare file name; it is what `list` prints as the source.
- `mention.line_no` is the 1-based physical line in the file (front matter lines count;
  a UTF-8 BOM does not change numbering). For a table row it is the row's line; for a
  nested item it is the sub-item's own line.
- `mention.raw_line` is the original line without its line terminator (so never contains
  `\r`, AC-EC-28).
- An item's "source file" in `list` is the file of its **latest** mention: highest
  `(meeting_date, file_name, line_no)` (FR-2.1).

### 3.3 Flyway migration `V1__init.sql`

Location: `src/main/resources/db/migration/V1__init.sql`.

```sql
CREATE TABLE person (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    full_name   TEXT    NOT NULL,                 -- as first written, e.g. 'Priya Nair'
    name_key    TEXT    NOT NULL UNIQUE,          -- lower-case, single-spaced full name
    first_name  TEXT    NOT NULL,                 -- first token of full_name
    last_name   TEXT,                             -- last token, NULL for single-token names
    created_at  TEXT    NOT NULL
);

CREATE TABLE meeting_note (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    path              TEXT    NOT NULL UNIQUE,    -- absolute normalised path
    file_name         TEXT    NOT NULL,
    title             TEXT    NOT NULL,           -- header title, or file stem if none
    meeting_date      TEXT    NOT NULL,           -- yyyy-MM-dd
    date_source       TEXT    NOT NULL CHECK (date_source IN ('FRONT_MATTER','DATE_LINE','FILENAME')),
    has_attendees     INTEGER NOT NULL CHECK (has_attendees IN (0,1)),
    content_sha256    TEXT    NOT NULL,
    first_ingested_at TEXT    NOT NULL,
    last_ingested_at  TEXT    NOT NULL
);

CREATE TABLE meeting_attendee (
    meeting_note_id INTEGER NOT NULL REFERENCES meeting_note(id),
    person_id       INTEGER NOT NULL REFERENCES person(id),
    position        INTEGER NOT NULL,             -- order in the attendee list
    PRIMARY KEY (meeting_note_id, person_id)
);

CREATE TABLE action_item (
    id               INTEGER PRIMARY KEY AUTOINCREMENT,   -- never reused, never changed (FR-1.12)
    owner_state      TEXT    NOT NULL CHECK (owner_state IN ('RESOLVED','AMBIGUOUS','GROUP','NONE')),
    owner_person_id  INTEGER REFERENCES person(id),
    owner_raw        TEXT,                        -- 'Priya N.', '@anita', 'Everyone'; NULL if missing
    owner_key        TEXT    NOT NULL,            -- dedup component, §7.2
    task_text        TEXT    NOT NULL,            -- projected, §7.4
    task_key         TEXT    NOT NULL,            -- normalised task, §7.1
    due_date         TEXT,                        -- projected; NULL = no due date
    due_raw          TEXT,                        -- raw due text when it could not be resolved
    status           TEXT    NOT NULL CHECK (status IN ('OPEN','DONE')),   -- never 'OVERDUE' (§8)
    done_source      TEXT    CHECK (done_source IN ('NOTE','MANUAL')),
    manual_done_at   TEXT,                        -- set only by `actiontrack done`
    last_followup_on TEXT,                        -- yyyy-MM-dd (FR-4.8)
    created_at       TEXT    NOT NULL,
    updated_at       TEXT    NOT NULL,
    UNIQUE (owner_key, task_key),
    CHECK ((owner_state = 'RESOLVED') = (owner_person_id IS NOT NULL)),
    CHECK ((status = 'DONE') = (done_source IS NOT NULL)),
    CHECK (manual_done_at IS NULL OR done_source = 'MANUAL')
);

CREATE TABLE action_item_candidate (
    item_id   INTEGER NOT NULL REFERENCES action_item(id),
    person_id INTEGER NOT NULL REFERENCES person(id),
    PRIMARY KEY (item_id, person_id)
);

CREATE TABLE mention (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    item_id         INTEGER NOT NULL REFERENCES action_item(id),
    meeting_note_id INTEGER NOT NULL REFERENCES meeting_note(id),
    line_no         INTEGER NOT NULL CHECK (line_no >= 1),
    kind            TEXT    NOT NULL CHECK (kind IN ('CHECKBOX','TABLE_ROW','ACTION_LINE')),
    raw_line        TEXT    NOT NULL,
    task_text       TEXT    NOT NULL,             -- task text as written in this mention
    checked         INTEGER NOT NULL CHECK (checked IN (0,1)),
    due_date        TEXT,                         -- resolved due of this mention, if any
    due_raw         TEXT,                         -- raw due expression of this mention, if any
    first_seen_at   TEXT    NOT NULL,
    UNIQUE (meeting_note_id, line_no, item_id)
);

CREATE INDEX ix_mention_item ON mention(item_id);
CREATE INDEX ix_item_owner_person ON action_item(owner_person_id);
CREATE INDEX ix_item_due ON action_item(due_date);

CREATE TABLE ingest_report (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    started_at        TEXT    NOT NULL,
    finished_at       TEXT    NOT NULL,
    folder            TEXT    NOT NULL,
    md_files_read     INTEGER NOT NULL,
    notes_ingested    INTEGER NOT NULL,
    notes_skipped     INTEGER NOT NULL,
    files_ignored     INTEGER NOT NULL,
    items_created     INTEGER NOT NULL,
    items_updated     INTEGER NOT NULL,
    items_marked_done INTEGER NOT NULL
);

CREATE TABLE ingest_report_entry (
    id        INTEGER PRIMARY KEY AUTOINCREMENT,
    report_id INTEGER NOT NULL REFERENCES ingest_report(id),
    seq       INTEGER NOT NULL,                   -- print order
    kind      TEXT    NOT NULL CHECK (kind IN ('SKIPPED','WARNING','IGNORED')),
    code      TEXT    NOT NULL,                   -- see §11.3
    file_name TEXT    NOT NULL,
    line_no   INTEGER,
    item_id   INTEGER REFERENCES action_item(id),
    message   TEXT    NOT NULL
);
```

Key points:

- `UNIQUE (owner_key, task_key)` is the dedup invariant (§7).
- The `mention` key `(meeting_note_id, line_no, item_id)` makes re-ingest an upsert. It includes
  `item_id` because `A & B to …` produces two items from one line (EC-6).
- There is no `overdue` column (§8).

---

## 4. Note parser

### 4.1 Reading and malformed-note detection (`NoteReader`)

Exact rules, applied in this order; the first that fires decides the reason (EC-25, AC-EC-25):

| # | Check | Skip reason code | Message |
|---|---|---|---|
| 1 | Reading the bytes throws `IOException` | `UNREADABLE` | `could not be read: <OS message>` |
| 2 | Size is 0, or the content is only whitespace after removing a UTF-8 BOM | `EMPTY` | `empty file` |
| 3 | Strict UTF-8 decoding fails (`CodingErrorAction.REPORT`), **or** the text contains U+0000, **or** more than 10 % of characters are C0/C1 control characters other than `\t`, `\r`, `\n` | `NOT_TEXT` | `not readable text (binary or non-UTF-8 content)` |
| 4 | No usable meeting date: no front-matter `date`, no `Date:` line, or neither parses, **and** the file name does not start with a valid `YYYY-MM-DD` | `NO_DATE` | `no usable meeting date (no parsable Date line and no date in the file name)` |
| 5 | Any unexpected exception while parsing this file | `PARSE_ERROR` | `could not be parsed (internal error); run with --verbose for details` |

Rule 5 is the safety net for NFR-5: a single note can never fail the run.

Sample set: `2026-09-09-notes-final-v2.md` → `EMPTY`; `scratch.md` → `NOT_TEXT` (it starts with
`00 01 02 FF`); `untitled.md` → `NO_DATE`.

Only UTF-8 is accepted **[A-6]**. Line terminators `\r\n`, `\n` and `\r` are all accepted;
`\r` never reaches stored text.

A note with a usable date but no items, no title or no attendees is **not** malformed.

### 4.2 Masking regions (`MarkdownMasker`)

The masker walks the lines once and marks each line (or part of a line) as **live** or
**masked**. Only live text is scanned for headers and items (FR-1.8, EC-27).

| Region | Start | End | Notes |
|---|---|---|---|
| Front matter | Line 1 is exactly `---` | Next line that is exactly `---` or `...` | Handed to `FrontMatterParser`; never scanned for items. If no closing line exists, line 1 is treated as a normal line (thematic break). |
| Fenced code | Line matching `^ {0,3}(```+\|~~~+)` | Line with a fence of the same character and at least the same length | An unclosed fence masks to end of file (CommonMark). |
| HTML comment | `<!--` in live text | Next `-->` (same or later line) | Only the commented span is masked; text outside it on the same line stays live. |
| Blockquote | Line whose first non-space character is `>` | That line only | Any nesting depth. Lazy continuation lines (no `>`) are live. |

Sample set: the quoted refund line in `2026-09-21-incident-review.md`, the auditor template in a
``` fence and the commented hardware-token line in `2026-10-09-security-review.md` are all
masked (AC-EC-27).

### 4.3 Header: title, date, attendees (`FrontMatterParser`, `NoteHeaderParser`)

Front matter is parsed with SnakeYAML (safe loader). Recognised keys, case-insensitive:
`title`, `date`, `attendees`. `date` may load as a `java.util.Date`/`LocalDate` (unquoted ISO)
or as a string. `attendees` may be a flow list, a block list or a comma-separated string.

Live-line patterns (case-insensitive keys, first match wins):

| Field | Regex |
|---|---|
| Title | `^#\s+(?:Meeting:\s*)?(?<title>.+?)\s*#*\s*$` (first level-1 heading) |
| Date line | `^\s*Date:\s*(?<value>.+?)\s*$` |
| Attendees line | `^\s*Attendees:\s*(?<value>.+?)\s*$` |

Precedence **[A-7]**: front matter first, then the live lines. Title falls back to the file
name without extension.

Attendees: split the value on `,` or `;`, trim, drop empty entries, drop a trailing
parenthetical such as `(remote)`, collapse whitespace. Each entry is a full name; the first
token is the first name, the last token is the surname.

Meeting date (`MeetingDateParser`), year required:

| Form | Regex (case-insensitive) | Example |
|---|---|---|
| ISO | `^(\d{4})-(\d{2})-(\d{2})$` | `2026-09-01` |
| Day month year | `^(?:WEEKDAY,?\s+)?(DAY)\s+(MONTH)\s+(\d{4})$` | `9 September 2026`, `Monday, 14 September 2026` |

`WEEKDAY`, `DAY` and `MONTH` are defined in §5.1. A weekday prefix is not checked against the
date **[A-8]**.

Fallback (EC-26): if the date value is missing or does not parse, and the file name starts with
`^(\d{4}-\d{2}-\d{2})` that forms a valid date, use it and warn `DATE_FALLBACK`. If the note has
**no** Date line at all but the file name has a date, the same fallback and warning apply
**[A-9]**. Otherwise the note is malformed (`NO_DATE`).

### 4.4 Action-item recognition (`ActionItemScanner`, `TableParser`)

On live text only:

| Source | Regex / rule | Status |
|---|---|---|
| Checkbox (FR-1.5) | `^\s*[-*+]\s+\[(?<mark>[ xX])\]\s+(?<body>\S.*?)\s*$` | `[ ]` open, `[x]`/`[X]` done (FR-1.11) |
| `ACTION:` line (FR-1.7) | `^\s*ACTION:\s*(?<body>\S.*?)\s*$` (upper-case keyword, as written in FR-1.7) | open |
| Table row (FR-1.6) | See below | open |

Any indentation and any position in the file are accepted; there is no need for an
"Action items" heading (EC-28). A nested checkbox is an independent item.

Tables: a header row is a live line containing `|` whose cells (split on unescaped `|`,
trimmed, case-insensitive) include `owner`, `action` and `due`; the next line must be a
delimiter row (`^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$`). Data rows follow until the first
line without `|`. Rows whose cells are all empty are skipped. Extra columns are ignored.
For each row: the Owner cell is parsed as an owner phrase on its own (§4.5, without `to`), the
Action cell is the task text, and the Due cell is the due expression (§5). Due phrases inside
the Action cell are not extracted.

### 4.5 Splitting an item into owner phrase, due phrase and task (FR-1.9)

Grammar of the item body (checkbox body or `ACTION:` text):

```
NAME      = [A-Z][\p{L}'’-]*                      first name, capitalised
INITIAL   = [A-Z]\.?                              surname initial: "N." or "N"
SURNAME   = [A-Z][\p{L}'’-]+
PERSON    = NAME ( \s+ (SURNAME | INITIAL) )?
KEYWORD   = (?i:Someone|TBD|Everyone|Team)
OWNERS    = (KEYWORD | PERSON ( \s*&\s* PERSON )*)
HELPER    = \s*\(\s*with\s+(?<helper>[^)]+?)\s*\)
TO_FORM   = ^ OWNERS HELPER? \s+ to \s+ (?<rest>.+) $
HANDLE    = ^ @(?<handle>[A-Za-z][\w.-]*) \s*:\s* (?<rest>.+) $
```

1. If `HANDLE` matches, the owner phrase is `handle` (case-insensitive, EC-7).
2. Else if `TO_FORM` matches, the owner phrase is `OWNERS` (and `helper`, if present).
3. Else there is no owner phrase (owner state NONE, EC-4); `rest` is the whole body.
4. Extract the due phrase from `rest` (§5.2) and remove it.
5. If there was a helper, append ` (with <helper>)` to the task (EC-6, AC-EC-6).
6. Clean the task: collapse whitespace, trim, strip trailing `[\s—–\-,;:]+` and one trailing `.`.

Only `&` splits owners (FR/EC-6 names only `A & B`); `A and B` is not split **[A-10]**.

Examples:

| Body | Owner phrase | Due phrase | Task |
|---|---|---|---|
| `Priya to send the revised quote to Acme by Friday` | `Priya` | `Friday` | `send the revised quote to Acme` |
| `Priya N. to send revised quote to Acme — by Friday` | `Priya N.` | `Friday` | `send revised quote to Acme` |
| `@anita: audit colour contrast on the dashboard by Mon` | `anita` | `Mon` | `audit colour contrast on the dashboard` |
| `Anita & Rahul to agree on the component API by Wednesday` | `Anita`, `Rahul` | `Wednesday` | `agree on the component API` (×2 items) |
| `Lena (with Priya) to collect user feedback on the prototype by 2026-09-25` | `Lena` | `2026-09-25` | `collect user feedback on the prototype (with Priya)` |
| `Sam to cut cloud costs by 10% — proposal by 2026-10-09` | `Sam` | `2026-10-09` | `cut cloud costs by 10% — proposal` |
| `Lena to run the customer survey, results due 15 October` | `Lena` | `15 October` | `run the customer survey, results` |
| `Karan to circulate the offsite summary tomorrow` | `Karan` | `tomorrow` | `circulate the offsite summary` |
| `Meera to demo the portal to Acme on 2026-10-14` | `Meera` | — | `demo the portal to Acme on 2026-10-14` |
| `Book the venue` | — | — | `Book the venue` |

---

## 5. Date resolver

### 5.1 Date-expression grammar (`DateExpressionGrammar`)

All case-insensitive. Alternatives are tried **in the order listed**; the first match wins.

```
MONTH    = Jan(?:uary)? | Feb(?:ruary)? | Mar(?:ch)? | Apr(?:il)? | May | June? | July?
         | Aug(?:ust)? | Sep(?:t(?:ember)?)? | Oct(?:ober)? | Nov(?:ember)? | Dec(?:ember)?   (optional trailing ".")
WEEKDAY  = Mon(?:day)? | Tue(?:s(?:day)?)? | Wed(?:nesday|s)? | Thu(?:r(?:s(?:day)?)?)?
         | Fri(?:day)? | Sat(?:urday)? | Sun(?:day)?
DAY      = \d{1,2}(?:st|nd|rd|th)?
EXPR     = ISO          \d{4}-\d{2}-\d{2}
         | DMY          (?:WEEKDAY,?\s+)?DAY\s+MONTH(?:\s+\d{4})?
         | MDY          (?:WEEKDAY,?\s+)?MONTH\s+DAY(?:,?\s+\d{4})?
         | NEXT_WD      next\s+WEEKDAY
         | EOD_TMRW     EOD\s+tomorrow
         | EOD          EOD
         | TOMORROW     tomorrow
         | END_NEXT_WK  end\s+of\s+next\s+week
         | END_MONTH    end\s+of\s+(?:the\s+)?month
         | MID_MONTH    mid-?\s?MONTH
         | WD           WEEKDAY
```

Every `EXPR` must be followed by a non-letter, non-digit character or end of text
(`(?![\p{L}\d])`), so `by Fridays` or `by 10%` do not match.

### 5.2 Finding the due phrase (`DuePhraseExtractor`, FR-1.10, EC-13)

1. Find every match of `\b(?i:by|due)\s+(?<expr>EXPR)(?![\p{L}\d])` in the task text. If there
   are several, take the **rightmost** one. (`by 10% — proposal by 2026-10-09` picks
   `2026-10-09`; `by 10%` is never a match.)
2. If none, look for a trailing `(?<![\p{L}])tomorrow\s*[.!]?\s*$`.
3. Otherwise there is no due phrase. `on`, `from`, `for`, `before`, and `by` followed by a non-date,
   never set a due date; their text stays in the task (EC-13).
4. Remove the matched span (trigger word plus expression) from the task.

### 5.3 Resolution algorithm (`DueDateResolver`)

Input: the expression (or a table Due cell) and the meeting date `M`. Output:
`Resolved(LocalDate)` or `Unresolvable(raw)`.

```
monday(M)  = M with previous-or-same Monday           (weeks run Monday–Sunday)
rollYear(month, day):                                 (EC-15)
    d = LocalDate.of(M.year, month, day)               -- invalid (e.g. 31 Sep) → Unresolvable
    return d.isBefore(M) ? d.plusYears(1) : d         -- 29 Feb re-validated for the new year

ISO            → LocalDate.parse; invalid → Unresolvable
DMY/MDY        → with explicit year: LocalDate.of(y, m, d); without: rollYear(m, d)
                 (a weekday prefix is ignored)
WD             → M with next(weekday)                 -- strictly after M (EC-16)
NEXT_WD        → monday(M) + 7 days + (weekday − Monday)   (EC-17)
TOMORROW       → M + 1
EOD            → M
EOD_TMRW       → M + 1                                 (EC-18)
END_NEXT_WK    → monday(M) + 11 days  (Friday of next week)   (EC-19)
END_MONTH      → last day of M's month
MID_MONTH      → 15th of that month; year = M.year, or M.year + 1 if the month is before M's month
```

`MID_MONTH` rolls by **month**, not by day: "mid-September" in a 20 September meeting is
2026-09-15 (already past, so it will show as overdue) rather than a year later **[A-11]**.

A table Due cell is matched against `EXPR` on its whole trimmed content (an optional leading
`by`/`due` is allowed). An empty cell or one of `-`, `—`, `n/a` means no due date.

**Unparseable dates are stored as null plus the raw text.** That happens when:

- the expression matches the grammar but is not a calendar date (`by 31 Sep`, `by 2026-02-30`):
  the phrase is removed from the task, `due_date = NULL`, `due_raw = '31 Sep'`, warning
  `UNRESOLVED_DUE`;
- a table Due cell is non-empty and does not match the grammar (`next sprint`): `due_date = NULL`,
  `due_raw = 'next sprint'`, warning `UNRESOLVED_DUE`.

`by <non-date>` in free text is **not** an unparseable date; per EC-13 it is ordinary task text
and sets no `due_raw`.

### 5.4 Supported phrases → resolved date

Relative to the meeting date shown. Weekdays: 2026-09-01 Tue, 2026-09-03 Thu, 2026-09-14 Mon,
2026-09-18 Fri, 2026-09-21 Mon, 2026-09-30 Wed, 2026-10-03 Sat, 2026-10-05 Mon, 2026-10-08 Thu,
2026-10-09 Fri.

| Phrase | Rule | Meeting date | Resolved | Source |
|---|---|---|---|---|
| `by 2026-09-08` | ISO as written | 2026-09-01 | 2026-09-08 | AC-FR-1.10 |
| `by 10 Sep` | D Mon, meeting year | 2026-09-03 | 2026-09-10 | AC-EC-15 |
| `by 5 Jan` | D Mon, before meeting → next year | 2026-12-20 | 2027-01-05 | AC-EC-15 (synthetic) |
| `by 18 Sep` | D Mon | 2026-09-14 | 2026-09-18 | fixture |
| `by Wed 16 Sep` | weekday prefix ignored | 2026-09-14 | 2026-09-16 | AC-EC-14 |
| `by Oct 3rd` | Mon D + ordinal | 2026-09-30 | 2026-10-03 | AC-EC-14 |
| `due 15 October` | full month name, `due` trigger | 2026-09-30 | 2026-10-15 | AC-EC-14 |
| `by 16 September 2026` | explicit year | any | 2026-09-16 | grammar |
| `by Friday` | first Friday strictly after | 2026-09-01 | 2026-09-04 | AC-EC-16 |
| `by Mon` | abbreviation | 2026-09-18 | 2026-09-21 | AC-EC-16 |
| `by Friday` | Friday meeting → next Friday (+7) | 2026-10-09 | 2026-10-16 | AC-EC-16 (synthetic) |
| `by Friday` | filename-fallback date | 2026-10-03 | 2026-10-09 | AC-EC-26 |
| `by next Tuesday` | next calendar week | 2026-10-05 | 2026-10-13 | AC-EC-17 |
| `tomorrow` (trailing) | M + 1 | 2026-09-30 | 2026-10-01 | AC-EC-18 |
| `by tomorrow` | M + 1 | 2026-09-02 | 2026-09-03 | fixture |
| `by EOD` | M | 2026-10-08 | 2026-10-08 | AC-EC-18 |
| `by EOD tomorrow` | M + 1 | 2026-09-21 | 2026-09-22 | AC-EC-18 |
| `by end of next week` | Friday of next week | 2026-09-03 | 2026-09-11 | AC-EC-19 |
| `by end of month` | last day of month | 2026-09-14 | 2026-09-30 | AC-EC-19 |
| `by mid-October` | 15th | 2026-09-30 | 2026-10-15 | AC-EC-19 |
| Table Due `2026-10-09` | ISO | 2026-09-30 | 2026-10-09 | AC-FR-1.6 |
| `by 31 Sep` | invalid calendar date | any | NULL, raw `31 Sep` | §5.3 |
| `on 2026-10-14` / `from 9 Oct` / `for November` / `before the next review` | not a trigger | — | no due | AC-EC-13 |
| `by 10%` | not an expression | — | no due | AC-EC-13 |

---

## 6. Identity resolution (`IdentityResolver`)

### 6.1 Inputs

- The owner phrase, parsed into `first` (required), and optionally `initial` or `surname`.
- The note's attendees (full names).
- The `PeopleDirectory` from the people config (may be empty when the file is absent).

### 6.2 Algorithm (EC-4 to EC-11)

```
if phrase is missing, "Someone" or "TBD"      → NONE  (owner_raw = phrase or NULL)
if phrase is "Everyone" or "Team"             → GROUP (owner_raw = phrase)

match(person) := person.first equalsIgnoreCase first
              && (no initial  || person.last startsWithIgnoreCase initial)
              && (no surname  || person.last equalsIgnoreCase surname)

1. A = attendees filtered by match
   |A| = 1 → RESOLVED(A[0])                                      (EC-8, EC-9)
   |A| > 1 → AMBIGUOUS(candidates = A), warn AMBIGUOUS_OWNER     (EC-10)
2. |A| = 0 (no attendees, or nobody matches) → C = people config persons filtered by match,
   plus any person whose alias equalsIgnoreCase the whole phrase      (EC-11)
   |C| = 1 → RESOLVED(C[0])
   |C| > 1 → AMBIGUOUS(candidates = C), warn AMBIGUOUS_OWNER
   |C| = 0 → AMBIGUOUS(candidates = []), warn UNKNOWN_OWNER      [D-3]
```

- Name comparison uses `Locale.ROOT` lower-casing after NFC normalisation; accents are significant.
- A resolved person is upserted into `person` by `name_key`; every attendee is also upserted.
- Shared first names are disambiguated **only** by the meeting's attendee list and the
  initial/surname. Attendee lists of other meetings are never consulted, so the result is
  independent of ingest order (NFR-7) **[A-12]**.
- A note without attendees warns `MISSING_ATTENDEES` once per note (EC-11).

Sample outcomes: `Rahul` → Rahul Mehta in 09-02 and Rahul Verma in 09-03 (EC-8); `Priya S.` →
Priya Shah and `Priya N.` → Priya Nair in 09-29 (EC-9); `Priya` in 09-17, `Priya`/`Rahul` in the
offsite, `Rahul` in 10-07 and `Priya` in 10-08 → ambiguous with two candidates (EC-10);
`@anita` → Anita Desai (EC-7). In `2026-09-23-standup.md` (no attendees) with the nine-person
config: `Sam` → Sam Okafor, `Rahul` → ambiguous Mehta/Verma. Without a config: both ambiguous
with zero candidates and `UNKNOWN_OWNER` warnings (AC-EC-11).

### 6.3 Owner lookup for commands

`followup <owner>` and `list --owner <name>` use `PeopleDirectory.lookup(text)`:

1. exact full-name match (case-insensitive) in the people config;
2. else exact alias match; an alias shared by several people is ambiguous;
3. `followup` only: if nothing matched, people whose **first name** equals the text are listed as
   candidates in the error (`followup Priya` → Priya Nair, Priya Shah; EC-32). A first name alone
   never selects a person, even when it is unique (FR-4.1 says full name or unique alias):
   `followup Sam` exits 3 with `Did you mean: Sam Okafor?` **[D-8]**.

`list --owner` additionally falls back to `person.full_name` in the database when there is no
people config (FR-1.16). If nothing matches, `list` prints `No items match.` and exits 0
(AC-FR-2.11). The values `none` and `ambiguous` are reserved filter keywords.

---

## 7. Deduplication

### 7.1 Task normalisation (`TaskNormalizer`)

Applied to the cleaned task text (owner and due phrases already removed, §4.5):

1. Unicode NFKC; replace `’` and `‘` with `'`.
2. Lower-case with `Locale.ROOT`.
3. Replace every character that is not a letter, digit or whitespace with a space. This removes
   punctuation, `—`, `–`, hyphens, apostrophes and `%`.
4. Split on whitespace; drop the tokens `a`, `an`, `the`.
5. Join with single spaces → `task_key`.

Matching is **exact equality of `task_key`**, not fuzzy. Checked against the reference set:
every pair in AC-EC-1 normalises to the same key (for example `send the revised quote to Acme`
and `send revised quote to Acme —` → `send revised quote to acme`; `estimate the SSO work` and
`estimate SSO work` → `estimate sso work`). Every pair in AC-EC-2 normalises to different keys.
The owner's initial and the due phrase never reach the key because §4.5 removes them.

### 7.2 Dedup key

`(owner_key, task_key)`, unique in `action_item`.

| Owner state | `owner_key` |
|---|---|
| RESOLVED | `P:<person_id>` |
| AMBIGUOUS | `A:<lower first>[.<lower initial or surname>]:<sorted candidate ids, comma-separated>` (empty list allowed) |
| GROUP | `G` |
| NONE | `N` |

So different resolved owners never merge (EC-3), and `A & B` gives two keys (EC-6).

### 7.3 Ingest order and id assignment

1. List the folder's direct children; sort by file name.
2. Read and parse every `.md` file; skip malformed ones (§4.1).
3. Sort the parsed notes by `(meeting_date, file_name)`.
4. For each note, in one transaction: upsert `meeting_note` and attendees, then process items in
   line order (owners of an `A & B` item in written order).
5. For each (item, owner): compute the key; find the item or insert a new one (new id); upsert
   the mention; re-project the item (§7.4).

This order makes ids deterministic for a given folder (FR-1.12, NFR-7).

### 7.4 Item projection: which occurrence wins (`ItemProjector`)

After any mention change, the item's fields are recomputed from **all** its mentions. Mentions
are ordered by `(meeting_date, file_name, line_no)`.

| Field | Rule | Requirement |
|---|---|---|
| `task_text`, `owner_raw` | From the **earliest** mention | stable display text |
| `due_date`, `due_raw` | From the **latest** mention that has a due phrase (resolved or raw); a later dateless mention keeps the earlier due date | EC-20 |
| `status` | `DONE`/`MANUAL` if `manual_done_at` is set; else the **latest** mention's checkbox: `[x]` → `DONE`/`NOTE`, `[ ]` → `OPEN` | EC-21, EC-22, EC-24, D-2 |
| source file (query-time) | File of the latest mention | FR-2.1 |

Because the projection depends only on the set of mentions, it gives the same result whatever
order notes arrive in, and re-ingest cannot change it.

Status conflicts (reported in the summary as `STATUS_CONFLICT`):

- **Manual done vs. later `[ ]`** (EC-24): the item is `MANUAL` done and has an unchecked mention
  whose `first_seen_at` is after `manual_done_at`. The item stays done. The conflict is reported
  on every ingest run that processes that mention **[A-14]**.
- **Reopened** (D-2): the latest mention is `[ ]` while an earlier mention is `[x]`. The item is
  open; the summary says it was reopened by `<file>:<line>`.

### 7.5 Source references and idempotent re-ingest (EC-23)

- A mention is upserted on `(meeting_note_id, line_no, item_id)`. If it exists and `checked`,
  `due_date`, `due_raw`, `task_text` and `raw_line` are unchanged, nothing is written.
- Mentions are **never deleted**. If a note is edited so a line now names an unrelated task, the
  new text gets a new item and a new mention; the old item keeps its old mention and stays
  (EC-23). Consequently an edited note can leave historical mentions whose line no longer
  matches the file **[D-7]**.
- Counts in the summary:
  - **created**: items inserted in this run (including items first seen already done, EC-22);
  - **updated**: existing items where a mention was inserted or changed, or a projected field
    changed;
  - **marked done**: updated items whose status went from `OPEN` to `DONE` in this run.
- Re-ingesting unchanged notes therefore reports `0 created, 0 updated, 0 marked done` and every
  id is unchanged (AC-EC-23). Warnings are recomputed and printed again on every run.

---

## 8. Status rules

- `action_item.status` stores only `OPEN` or `DONE`.
- **Overdue is computed at query time and never stored**: an item is overdue when
  `status = 'OPEN' AND due_date IS NOT NULL AND due_date < :today`. Items without a due date are
  never overdue (EC-12).
- `ItemQueryService` builds the SQL with `:today` bound as a parameter:

  ```sql
  CASE WHEN i.status = 'DONE' THEN 'done'
       WHEN i.due_date IS NOT NULL AND i.due_date < :today THEN 'overdue'
       ELSE 'open' END AS display_status
  ```

- **Clock**: `ClockConfig` declares `@Bean Clock clock()` returning `Clock.systemDefaultZone()`.
  `TodayProvider.today(Optional<LocalDate> override)` returns the `--today` value if given, else
  `LocalDate.now(clock)`. Nothing else calls `LocalDate.now()` or `Instant.now()`; timestamps
  for `created_at`, `manual_done_at`, etc. also come from the `Clock`.
- Tests replace the bean with `Clock.fixed(Instant.parse("2026-10-15T09:00:00Z"), ZoneOffset.UTC)`
  in a `@TestConfiguration`, or pass `--today`.

---

## 9. Follow-up

### 9.1 Flow (`FollowupService`)

1. Load the people config. Missing or unreadable → `UsageException` naming the expected path,
   exit 2 (EC-36).
2. Look up the person (§6.3). No match or ambiguous → `NotFoundException` listing candidates,
   exit 3 (EC-32).
3. Select the person's items: `owner_state = 'RESOLVED'`, `owner_person_id` = that person's row
   (matched by `name_key`), `status = 'OPEN'` (FR-4.5).
4. No items → print `Nothing to follow up for <Full Name>: no open items.`, write no draft, exit 0
   (EC-31).
5. No email in the config → `NotFoundException` `"<Full Name> has open items but no email in
   <path>. Add an email and run followup again."`, exit 3 (EC-33). This check comes after step 4,
   so a person with no open items and no email still gets "nothing to follow up".
6. Compose the draft (§9.2), save it through `MailDraftPort`, set `last_followup_on = today` on
   every included item (FR-4.8), in one transaction after the file is written.
7. Print the path and the draft (FR-4.4).

### 9.2 Template (`DraftComposer`)

- **Recipient**: the person's email from the people config.
- **Subject**: `Open action items – <Full Name> – <today>` (U+2013 en dash, `today` as
  `yyyy-MM-dd`).
- **Body** (plain text, `\n` line endings):

```
Hi <first name>,

These action items are still open as of <today>.

Overdue
- <task> — due <yyyy-MM-dd> — <meeting title>, <meeting date>
...

Open
- <task> — <due yyyy-MM-dd | no due date> — <meeting title>, <meeting date>
...

Thanks,
<sender name>
```

Rules:

- **Overdue** = open items with `due_date < today`; **Open** = the rest. A section with no items
  is omitted with its heading (FR-4.3).
- Within a section: due date ascending, no due date last, then id (same as `list`).
- The meeting shown is the item's latest mention (consistent with `list`).
- If no `sender` is configured, the body ends with `Thanks,` alone.
- The intro line "These action items are still open as of …" is part of the "short, neutral
  template" **[A-16]**.

### 9.3 Draft file format

Path: `drafts/<owner-slug>-<today>.md`, relative to the working directory; `drafts/` is created
if missing. `owner-slug` = full name → NFKD, accents removed, lower-case, runs of
non-alphanumerics → `-`, trimmed of `-` (`Rahul Verma` → `rahul-verma`). An existing file is
overwritten (write to a temp file in `drafts/`, then `ATOMIC_MOVE`/`REPLACE_EXISTING`). UTF-8.

```
To: rahul.verma@example.com
Subject: Open action items – Rahul Verma – 2026-10-15

Hi Rahul,
...
Thanks,
Jordan Lee
```

Parsing contract (used by the Gmail runbook): line 1 starts with `To: `, line 2 starts with
`Subject: `, line 3 is empty, and **the body is everything from line 4 to the end of the file,
without the final newline**.

### 9.4 `MailDraftPort`

```text
interface MailDraftPort {
    DraftRef save(Draft draft);          // Draft(to, subject, body, ownerSlug, date)
}
```

| Implementation | Where | Behaviour |
|---|---|---|
| `FileMailDraftAdapter` | `src/main` (the production bean) | Writes the draft file in §9.3 and returns its path. |
| `FakeMailDraftPort` | `src/test` | Keeps drafts in memory for assertions; can be told to throw, to test error paths. |

There is deliberately no Gmail or MCP adapter in the codebase **[D-1]**.

**No send call exists anywhere in the codebase.** There is no method, class, dependency or
string that sends email or calls a Gmail/MCP tool. `MailDraftPort` has a single `save` method
and no `send`. This is enforced by `NoSendGuardTest` (§12.5).

### 9.5 Gmail drafting step (Claude, outside the CLI) — FR-4.7, EC-34

Kept as a runbook in `docs/gmail-drafting.md` (written with the tasks). Claude:

1. Reads the draft file and splits it per the parsing contract in §9.3.
2. Calls **only** the Gmail MCP connector's draft-creation tool, with `to`, `subject` and the
   plain-text `body` exactly as read. No reformatting, no HTML, no extra recipients.
3. Never calls any send tool, nor a tool that sends an existing draft. The project's
   `.claude/settings.json` gets a `deny` rule for the connector's send tool(s); exact tool names
   are filled in once the connector's tool list is confirmed.
4. If the connector is unavailable or the call fails (EC-34): tells the user that **no Gmail draft
   was created**, leaves the draft file unchanged, and does not try any other route (no send tool,
   no other connector, no browser, no SMTP). The same file can be pushed later.
5. On success, reports the draft's subject and recipient.

AC-FR-4.7 and AC-EC-34 are verified manually or by reviewing the transcript.

---

## 10. CLI contract

### 10.1 Global

```
actiontrack [--db=<path>] [--people=<path>] [--verbose] [-h] [-V] <command> [<args>]
```

| Option | Default | Notes |
|---|---|---|
| `--db <path>` | `./actiontrack.db` | Created (and migrated) if missing. All commands (FR-1.15). |
| `--people <path>` | `./people.yaml` | Optional for `ingest` and `list`; required for `followup` (FR-1.16, EC-36). |
| `--verbose` | off | DEBUG logging and stack traces on stderr (NFR-4). |
| `-h`, `--help` / `-V`, `--version` | | Exit 0. |

Global options are picocli `ScopeType.INHERIT`, so they may also follow the subcommand
(`actiontrack list --db x.db`). Defaults are resolved against `AppPaths.workingDir()`
(property `actiontrack.working-dir`, default `user.dir`) so tests can point them at a temp folder.
No command → usage on stderr, exit 2.

`people.yaml` format:

```yaml
sender: Jordan Lee            # optional
people:
  - name: Priya Nair          # full name, required
    email: priya.nair@example.com   # optional
    aliases: [Priya N, PN]    # optional
```

A people config that exists but is not valid YAML or has the wrong shape → usage error, exit 2,
for every command **[A-17]**.

### 10.2 Commands

#### `ingest <folder>`

Reads `*.md` (extension case-insensitive) directly in `<folder>`. Exit codes: 0 (including when
notes are skipped), 2 when the folder is missing, not a directory or cannot be listed **[A-18]**,
1 on a database error.

Output (illustrative counts; sample set with the nine-person config):

```
Ingested notes/ into ./actiontrack.db
  .md files read: 35 (32 ingested, 3 skipped)
  Items:          71 created, 0 updated, 0 marked done

Skipped (3):
  2026-09-09-notes-final-v2.md   empty file
  scratch.md                     not readable text (binary or non-UTF-8 content)
  untitled.md                    no usable meeting date (no parsable Date line and no date in the file name)

Warnings (8):
  2026-09-17-billing-migration-sync.md:9   ambiguous owner "Priya": Priya Nair, Priya Shah (item #23)
  2026-09-23-standup.md                    missing attendees
  2026-09-23-standup.md:8                  ambiguous owner "Rahul": Rahul Mehta, Rahul Verma (item #31)
  2026-09-30-q4-offsite.md:16              ambiguous owner "Priya": Priya Nair, Priya Shah (item #45)
  ...
  2026-10-03-sales-pipeline.md:2           meeting date "sometime last week" not understood; used 2026-10-03 from the file name

Ignored (1):
  2026-09-19-offsite-draft.txt
```

Sections with nothing in them print `Skipped: none`, etc. Order: skipped and ignored by file
name; warnings by `(file_name, line_no)`. Note-level warnings have no line.

#### `list`

```
actiontrack list [--status=open|done|overdue | --all] [--owner=<name>|none|ambiguous]
                 [--due-before=YYYY-MM-DD] [--today=YYYY-MM-DD] [--json]
```

- Default: open items including overdue (FR-2.1). `--status` and `--all` are mutually exclusive
  (usage error, exit 2).
- Filters combine with AND (FR-2.8). Sort: `due_date IS NULL, due_date, id` (FR-2.2).
- Bad date format or `--status` value → exit 2. No match → `No items match.`, exit 0.

Table (columns separated by two spaces, widths fitted to content, no truncation):

```
ID  STATUS   OWNER                              DUE         TASK                                   SOURCE
14  overdue  Rahul Verma                        2026-09-07  review the schema mapping doc          2026-09-17-billing-migration-sync.md
23  overdue  Priya? (Priya Nair | Priya Shah)   2026-09-21  sign off the cutover checklist         2026-09-17-billing-migration-sync.md
58  open     Sam Okafor                         2026-10-16  enable MFA on all admin accounts       2026-10-09-security-review.md
 9  open     Someone (none)                     -           update the CRM notes                   2026-09-10-acme-renewal-prep.md
```

Owner column: resolved → full name; ambiguous → `<raw>? (<A> | <B>)`, or `<raw>? (unknown)` with
no candidates; group → `<raw> (group)`; none → `<raw> (none)` or `- (none)`. A due date that
could not be resolved shows as `? (<raw>)`.

JSON (`--json`), same items and order, pretty-printed, keys in this order, dates as ISO strings or
`null`:

```json
[
  {
    "id": 1,
    "status": "done",
    "owner": { "state": "resolved", "name": "Priya Nair", "raw": "Priya", "candidates": [] },
    "due": "2026-09-11",
    "dueRaw": null,
    "task": "send the revised quote to Acme",
    "source": "2026-09-15-quote-portal-weekly.md",
    "closedManually": false,
    "lastFollowup": null,
    "mentions": [
      { "file": "2026-09-01-quote-portal-kickoff.md", "meetingDate": "2026-09-01", "line": 9,  "checked": false },
      { "file": "2026-09-08-quote-portal-weekly.md",  "meetingDate": "2026-09-08", "line": 9,  "checked": false },
      { "file": "2026-09-15-quote-portal-weekly.md",  "meetingDate": "2026-09-15", "line": 9,  "checked": true }
    ]
  }
]
```

No match with `--json` prints `[]` and exits 0 **[A-19]**.

#### `done <id>`

| Case | stdout / stderr | Exit |
|---|---|---|
| Open item | `Marked #12 done: send the revised quote to Acme` | 0 |
| Already done | `#12 is already done: send the revised quote to Acme` (nothing changes) | 0 |
| Unknown id | stderr `actiontrack: no item with id 9999. Run 'actiontrack list --all' to see item ids.` | 3 |
| Non-numeric id | stderr `actiontrack: 'abc' is not a valid item id; use the number shown in 'actiontrack list'.` | 2 |

Marking done sets `status='DONE'`, `done_source='MANUAL'`, `manual_done_at=now(clock)`.

#### `followup <owner> [--today=YYYY-MM-DD]`

Success (stdout):

```
Draft written to drafts/rahul-verma-2026-10-15.md

To: rahul.verma@example.com
Subject: Open action items – Rahul Verma – 2026-10-15

Hi Rahul,

These action items are still open as of 2026-10-15.

Overdue
- review the schema mapping doc — due 2026-09-07 — Billing migration sync, 2026-09-17
- estimate the SSO work — due 2026-09-28 — Onboarding flow design, 2026-09-24
...

Open
- write the migration runbook — no due date — Billing migration post-cutover, 2026-10-12

Thanks,
Jordan Lee
```

| Case | Output | Exit |
|---|---|---|
| Draft written | as above | 0 |
| No open items | `Nothing to follow up for Sam Okafor: no open items.` | 0 |
| Unknown | stderr `actiontrack: no person named 'Zed' in ./people.yaml. Use a full name or alias from that file.` | 3 |
| Ambiguous | stderr `actiontrack: 'Priya' matches more than one person: Priya Nair, Priya Shah. Use the full name.` | 3 |
| No email | stderr `actiontrack: Lena Fischer has open items but no email in ./people.yaml. Add an email and run followup again.` | 3 |
| Config missing | stderr `actiontrack: people config not found at ./people.yaml. Create it or pass --people <path>.` | 2 |
| Bad `--today` | stderr `actiontrack: '15-10-2026' is not a date; use YYYY-MM-DD.` | 2 |

### 10.3 Exit codes (NFR-3)

| Code | Constant | Raised by |
|---|---|---|
| 0 | `OK` | success, nothing to do, skipped notes |
| 1 | `INTERNAL` | any other exception (database unreadable, I/O on `drafts/`) |
| 2 | `USAGE` | picocli `ParameterException`, `UsageException` (bad date, non-numeric id, missing folder, missing/invalid people config, conflicting options) |
| 3 | `NOT_FOUND` | `NotFoundException` (unknown id, unknown/ambiguous/email-less owner) |

`ActionTrackApplication` runs `System.exit(SpringApplication.exit(ctx, () -> exitCode))`.

---

## 11. Error handling and logging

### 11.1 Exceptions

```
ActionTrackException (abstract, carries exitCode, user message)
 ├─ UsageException     → 2
 └─ NotFoundException  → 3
any other Throwable    → 1, message "actiontrack: unexpected error: <one line>. Run with --verbose for details."
```

`CliExceptionHandler` implements picocli's `IExecutionExceptionHandler` and
`IParameterExceptionHandler`. It prints `actiontrack: <message>` to **stderr** (one or two
sentences naming the bad input and the next step, NFR-4), plus the stack trace only with
`--verbose`, and returns the exit code. Parameter errors also print the command's short usage.

### 11.2 Never crash on note content (NFR-5)

- `IngestService` wraps each note's read and parse in a catch-all; failures become `SKIPPED`
  entries (§4.1 rule 5).
- Parser and resolver signal problems with result types (`Malformed`, `Unresolvable`,
  `OwnerResolution.Ambiguous`), not exceptions.
- Database errors are not note content: they abort the run with exit 1. Notes already committed
  stay committed; re-running is safe (§7.5).

### 11.3 Report entry codes

| Kind | Codes |
|---|---|
| SKIPPED | `UNREADABLE`, `EMPTY`, `NOT_TEXT`, `NO_DATE`, `PARSE_ERROR` |
| WARNING | `AMBIGUOUS_OWNER`, `UNKNOWN_OWNER`, `MISSING_ATTENDEES`, `DATE_FALLBACK`, `STATUS_CONFLICT`, `UNRESOLVED_DUE` |
| IGNORED | `NOT_MARKDOWN`, `DIRECTORY` |

### 11.4 Logging

- SLF4J with Spring Boot's Logback. `logback-spring.xml` sends **all** log output to **stderr**,
  so `stdout` holds only command output (needed for `--json`).
- Default level `WARN`; `--verbose` sets `com.example.actiontrack` to `DEBUG`. Banner and
  start-up info logging are off.
- User-facing output (summaries, tables, drafts) goes through a `PrintWriter` on stdout encoded as
  UTF-8 (the subject's en dash must survive a Windows console); it never goes through the logger.
- DEBUG logs: each file read and its classification, each item's owner/due resolution, SQL timing
  per note. Log lines never include email addresses.

---

## 12. Test strategy

TDD per CLAUDE.md. Every acceptance criterion maps to at least one test (§13).

### 12.1 Unit tests (no Spring, no database)

| Test class | Covers |
|---|---|
| `NoteReaderTest` | empty, whitespace-only, BOM, binary/non-UTF-8, CRLF/CR/LF → reasons and line numbering |
| `MarkdownMaskerTest` | fences (``` and ~~~, unclosed), blockquotes, multi-line and inline HTML comments, front matter |
| `FrontMatterParserTest` | flow/block/string attendee lists; unquoted YAML dates |
| `NoteHeaderParserTest` | title, Date line, Attendees line, precedence, title fallback |
| `MeetingDateParserTest` | the three FR-1.3 forms; invalid values; filename fallback |
| `ActionItemScannerTest` | `-`/`*`/`+` bullets, indentation, `[ ]`/`[x]`/`[X]`, `ACTION:`, masked lines ignored |
| `TableParserTest` | Owner/Action/Due detection, column order, extra columns, empty rows, escaped pipes |
| `OwnerPhraseParserTest` | `to` form, initials, surnames, `&`, `(with B)`, `@handle:`, keywords, no owner |
| `DuePhraseExtractorTest` | triggers, rightmost match, `by 10%`, non-triggers (`on`/`from`/`for`/`before`), trailing `tomorrow`, task cleanup |
| `DueDateResolverTest` | parameterised over every row of §5.4, plus invalid dates and year roll-over |
| `IdentityResolverTest` | §6.2 for all four states, attendee vs config fallback, aliases, zero candidates |
| `PeopleDirectoryTest` | lookup by full name / alias / ambiguous alias / first-name candidates; missing and invalid YAML |
| `TaskNormalizerTest` | parameterised: every AC-EC-1 pair equal, every AC-EC-2 pair different |
| `DedupKeyTest` | owner keys per state; different owners differ |
| `ItemProjectorTest` | earliest text, latest due (EC-20), latest status, manual sticky, both conflict types |
| `DraftComposerTest` | subject, greeting, section order and omission, "no due date", sender/no sender |
| `OwnerSlugTest` | spaces, accents, punctuation |

### 12.2 Service and repository tests (temp SQLite, Spring context slice)

| Test class | Covers |
|---|---|
| `SchemaMigrationTest` | V1 applies to an empty file; constraints reject invalid rows; migration is re-runnable |
| `IngestServiceTest` | synthetic fixtures (§12.4), counts, report entries, transactions per note |
| `ItemQueryServiceTest` | every filter, sort order, overdue at a fixed `Clock`, `--today` override |
| `DoneServiceTest` | open → done (manual), already done, unknown id |
| `FollowupServiceTest` | with `FakeMailDraftPort`: item selection, sections, `last_followup_on`, all error cases |
| `FileMailDraftAdapterTest` | file name, format contract §9.3, overwrite, directory creation |

### 12.3 Integration tests (in-process, whole app, `notes/` into a temp DB)

`notes/` is read in place, never copied for writing; tests that need edits copy it to a
`@TempDir` first. The `Clock` is fixed and `--today 2026-10-15` is used unless stated.

| Test class | Covers |
|---|---|
| `SampleSetIngestIntegrationTest` | AC-FR-1.1–1.8, 1.13, 1.14, AC-EC-1–EC-22, EC-25–EC-29, EC-35 against the sample set with `people-nine.yaml` |
| `SampleSetNoPeopleIntegrationTest` | AC-FR-1.16, AC-EC-11 (no config) |
| `ReingestIntegrationTest` | AC-EC-23 (identical re-run; edited copy of a note) |
| `ManualDoneConflictIntegrationTest` | AC-EC-24 |
| `ReopenIntegrationTest` | D-2: `[x]` then later `[ ]` reopens, with warning |

### 12.4 Fixtures

- **Sample set**: `notes/` (read-only).
- **People configs** in `src/test/resources/people/`:
  - `people-nine.yaml`: the nine people of the sample set, each with an `@example.com` email; Priya
    Nair has alias `Priya N`; `sender: Jordan Lee`.
  - `people-no-sender.yaml`: same without `sender`.
  - `people-lena-no-email.yaml`: Lena Fischer without an email.
- **Synthetic notes** in `src/test/resources/fixtures/<case>/`:
  - `four-items/` — one note, 4 distinct items (AC-FR-1.12);
  - `open-and-done/` — `- [ ] X to a`, `- [x] X to b` (AC-FR-1.11);
  - `year-rollover/2026-12-20-planning.md` — `by 5 Jan` (AC-EC-15);
  - `friday-meeting/2026-10-09-friday.md` — `by Friday` → 2026-10-16 (AC-EC-16);
  - `sorting/` — items due 2026-09-04, 2026-09-03 and none (AC-FR-2.2);
  - `due-boundary/` — an item due 2026-10-01 (AC-FR-2.10);
  - `later-open-mention/2026-10-20-billing-followup.md` — `[ ] Rahul to write the migration runbook` with Rahul Verma attending (AC-EC-24);
  - `reopen/` — two notes, `[x]` then `[ ]` (D-2);
  - `edited/2026-09-02-standup.md` — copy with one item changed to an unrelated task (AC-EC-23);
  - `invalid-due/` — `by 31 Sep` and a table Due cell `next sprint` (§5.3).

### 12.5 CLI and guard tests

| Test class | Covers |
|---|---|
| `IngestCommandTest` | summary layout, `--db` default and override (AC-FR-1.15), `--people` override, missing folder → 2 |
| `ListCommandTest` | table columns, JSON shape and order (AC-FR-2.9), `No items match.`, option conflicts → 2 |
| `DoneCommandTest` | AC-FR-3.1, AC-FR-3.2, AC-EC-30 |
| `FollowupCommandTest` | AC-FR-4.1–4.5, 4.8, AC-EC-31–33, AC-EC-36 (uses `FileMailDraftAdapter` in a temp working dir) |
| `ErrorOutputTest` | NFR-4: no stack trace without `--verbose`, one with it; messages go to stderr |
| `DeterminismTest` | AC-NFR-7: `list --json` twice → byte-identical |
| `NotesUntouchedTest` | AC-NFR-6: SHA-256 of every file in `notes/` before and after all commands |
| `NoSendGuardTest` | scans `src/main/**` for `send` tool names (`(?i)send_?(email\|message\|draft)`, `drafts\.send`, `gmail`), MCP SDK imports (`io.modelcontextprotocol`) and network APIs (`java.net.http`, `HttpURLConnection`, `java.net.Socket`); fails on any hit (FR-4.6, NFR-1) |
| `CliLayeringGuardTest` | classes in `cli` import only `cli`, `service`, picocli and `java.*` |

CLI tests get the `CommandLine` from the Spring context, run `execute(args)` with `StringWriter`s
for out/err, and assert on exit code, stdout and stderr.

### 12.6 Packaged-jar test

`PackagedJarIT` (failsafe, after `package`, **[D-6]**): runs `java -jar` on the sample set and
asserts wall-clock < 5 s (AC-NFR-2). It also runs `ingest`, `list`, `done` and `followup` with
`-DsocksProxyHost=127.0.0.1 -DsocksProxyPort=9` (any socket attempt would fail) and expects exit 0
(AC-NFR-1, AC-FR-4.6).

### 12.7 Fixtures per edge case

| EC | Fixture(s) |
|---|---|
| EC-1 | `2026-09-01-quote-portal-kickoff.md`, `2026-09-08-…weekly.md`, `2026-09-15-…weekly.md`; onboarding 09-14 / 09-24; full AC-EC-1 table from the sample set |
| EC-2 | quote-portal 09-01 / 09-15; 09-08 / 09-22; acme 09-10 / 09-28; onboarding 09-14 / 10-05; quote-portal 10-06 / 10-13 |
| EC-3 | `2026-09-01-quote-portal-kickoff.md` + `2026-09-09-qa-standup.md` (and sample set) |
| EC-4 | `2026-09-10-acme-renewal-prep.md`, `2026-09-18-design-review.md` |
| EC-5 | `2026-09-18-design-review.md`, `2026-10-01-quote-portal-weekly.md` |
| EC-6, EC-7 | `2026-09-18-design-review.md` |
| EC-8 | `2026-09-02-standup.md`, `2026-09-03-billing-migration-sync.md`, `2026-09-01-…`, `2026-09-09-qa-standup.md` |
| EC-9 | `2026-09-29-billing-cutover-planning.md` |
| EC-10 | `2026-09-17-…`, `2026-09-30-q4-offsite.md`, `2026-10-07-standup.md`, `2026-10-08-billing-go-no-go.md` |
| EC-11 | `2026-09-23-standup.md` with `people-nine.yaml` and with no config |
| EC-12 | `2026-09-02-standup.md` |
| EC-13 | `2026-10-06-…`, `2026-09-29-…`, `2026-10-14-acme-renewal-wrapup.md`, `2026-10-02-finance-sync.md` |
| EC-14 | `2026-09-14-onboarding-flow-design.md`, `2026-09-30-q4-offsite.md` |
| EC-15 | `fixtures/year-rollover/`, `2026-09-03-billing-migration-sync.md` |
| EC-16 | `2026-09-01-…`, `2026-09-18-design-review.md`, `fixtures/friday-meeting/` |
| EC-17 | `2026-10-05-onboarding-retro.md` |
| EC-18 | `2026-09-21-incident-review.md`, `2026-10-08-…`, `2026-09-30-q4-offsite.md` |
| EC-19 | `2026-09-03-…`, `2026-09-14-…`, `2026-09-30-q4-offsite.md` |
| EC-20 | onboarding 09-14 / 09-24; billing 09-03 / 09-17 |
| EC-21 | billing 09-03 / 09-17; `2026-09-30-standup.md` / `2026-10-02-finance-sync.md` |
| EC-22 | `2026-10-09-security-review.md`, `2026-10-10-sales-weekly.md` |
| EC-23 | sample set twice; `fixtures/edited/` |
| EC-24 | sample set + `fixtures/later-open-mention/` |
| EC-25 | `2026-09-09-notes-final-v2.md`, `scratch.md`, `untitled.md` |
| EC-26 | `2026-10-03-sales-pipeline.md` |
| EC-27 | `2026-09-21-incident-review.md`, `2026-10-09-security-review.md` |
| EC-28 | `2026-10-02-finance-sync.md`, `2026-09-16-standup.md`, `2026-09-30-standup.md`, `2026-09-30-q4-offsite.md` |
| EC-29 | `2026-09-19-offsite-draft.txt` |
| EC-30–EC-33, EC-36 | sample set + people configs in §12.4 |
| EC-34 | manual (runbook §9.5) |
| EC-35 | `2026-10-12-billing-post-cutover.md`, `--today 2026-12-02` |

---

## 13. Traceability

| Id | Component(s) | Test class(es) |
|---|---|---|
| FR-1.1, FR-1.2, EC-29 | `IngestService` (folder listing) | `IngestServiceTest`, `SampleSetIngestIntegrationTest`, `IngestCommandTest` |
| FR-1.3 | `NoteHeaderParser`, `FrontMatterParser`, `MeetingDateParser` | `MeetingDateParserTest`, `NoteHeaderParserTest`, `SampleSetIngestIntegrationTest` |
| FR-1.4 | `NoteHeaderParser`, `FrontMatterParser`, `MeetingNoteRepository` | `FrontMatterParserTest`, `SampleSetIngestIntegrationTest` |
| FR-1.5 | `ActionItemScanner` | `ActionItemScannerTest`, `SampleSetIngestIntegrationTest` |
| FR-1.6 | `TableParser` | `TableParserTest`, `SampleSetIngestIntegrationTest` |
| FR-1.7 | `ActionItemScanner` | `ActionItemScannerTest`, `SampleSetIngestIntegrationTest` |
| FR-1.8, EC-27 | `MarkdownMasker` | `MarkdownMaskerTest`, `SampleSetIngestIntegrationTest` |
| FR-1.9 | `OwnerPhraseParser`, `DuePhraseExtractor` | `OwnerPhraseParserTest`, `DuePhraseExtractorTest` |
| FR-1.10, EC-13–EC-19 | `DuePhraseExtractor`, `DateExpressionGrammar`, `DueDateResolver` | `DuePhraseExtractorTest`, `DueDateResolverTest`, `SampleSetIngestIntegrationTest` |
| FR-1.11 | `ActionItemScanner`, `ItemProjector` | `ActionItemScannerTest`, `IngestServiceTest` (open-and-done) |
| FR-1.12 | `ActionItemRepository`, `IngestService` | `IngestServiceTest` (four-items), `ReingestIntegrationTest` |
| FR-1.13 | `MentionRepository`, `ItemProjector` | `SampleSetIngestIntegrationTest` |
| FR-1.14 | `IngestService`, `IngestReportRepository`, `IngestSummaryRenderer` | `IngestServiceTest`, `IngestCommandTest`, `SampleSetIngestIntegrationTest` |
| FR-1.15 | `AppPaths`, `DatabaseProvider`, `GlobalOptions` | `IngestCommandTest` |
| FR-1.16 | `PeopleConfigLoader`, `IdentityResolver` | `SampleSetNoPeopleIntegrationTest`, `IngestCommandTest` |
| FR-2.1, FR-2.2, FR-2.3 | `ItemQueryService`, `ItemTableRenderer` | `ItemQueryServiceTest`, `ListCommandTest` |
| FR-2.4, FR-2.5 | `ItemQueryService`, `PeopleDirectory` | `ItemQueryServiceTest`, `ListCommandTest` |
| FR-2.6, FR-2.7, FR-2.8 | `ItemQueryService` | `ItemQueryServiceTest`, `ListCommandTest` |
| FR-2.9 | `ItemJsonRenderer` | `ListCommandTest`, `DeterminismTest` |
| FR-2.10 | `TodayProvider`, `ClockConfig` | `ItemQueryServiceTest`, `ListCommandTest`, `FollowupCommandTest` |
| FR-2.11 | `ListCommand` | `ListCommandTest` |
| FR-3.1, FR-3.2 | `DoneService` | `DoneServiceTest`, `DoneCommandTest` |
| FR-4.1 | `PeopleDirectory` | `PeopleDirectoryTest`, `FollowupCommandTest` |
| FR-4.2, FR-4.3, FR-4.4 | `FollowupService`, `DraftComposer`, `FileMailDraftAdapter`, `DraftConsoleRenderer` | `DraftComposerTest`, `FileMailDraftAdapterTest`, `FollowupCommandTest` |
| FR-4.5 | `FollowupService` | `FollowupServiceTest`, `FollowupCommandTest` |
| FR-4.6 | `MailDraftPort` (no send), whole `src/main` | `NoSendGuardTest`, `PackagedJarIT` |
| FR-4.7, EC-34 | runbook `docs/gmail-drafting.md` (outside the CLI) | manual / transcript review |
| FR-4.8 | `FollowupService`, `ActionItemRepository` | `FollowupServiceTest`, `FollowupCommandTest` |
| EC-1, EC-2, EC-3 | `TaskNormalizer`, `DedupKey` | `TaskNormalizerTest`, `DedupKeyTest`, `SampleSetIngestIntegrationTest` |
| EC-4, EC-5 | `OwnerPhraseParser`, `IdentityResolver` | `OwnerPhraseParserTest`, `IdentityResolverTest`, `SampleSetIngestIntegrationTest` |
| EC-6, EC-7 | `OwnerPhraseParser` | `OwnerPhraseParserTest`, `SampleSetIngestIntegrationTest` |
| EC-8–EC-11 | `IdentityResolver`, `PeopleDirectory` | `IdentityResolverTest`, `SampleSetIngestIntegrationTest`, `SampleSetNoPeopleIntegrationTest` |
| EC-12 | `DuePhraseExtractor`, `ItemQueryService`, `DraftComposer` | `DuePhraseExtractorTest`, `ItemQueryServiceTest`, `DraftComposerTest` |
| EC-20 | `ItemProjector` | `ItemProjectorTest`, `SampleSetIngestIntegrationTest` |
| EC-21, EC-22 | `ItemProjector` | `ItemProjectorTest`, `SampleSetIngestIntegrationTest` |
| EC-23 | `IngestService`, `MentionRepository` | `ReingestIntegrationTest` |
| EC-24 | `ItemProjector`, `DoneService` | `ItemProjectorTest`, `ManualDoneConflictIntegrationTest` |
| EC-25 | `NoteReader`, `IngestService` | `NoteReaderTest`, `SampleSetIngestIntegrationTest` |
| EC-26 | `MeetingDateParser` | `MeetingDateParserTest`, `SampleSetIngestIntegrationTest` |
| EC-28 | `NoteReader`, `FrontMatterParser`, `ActionItemScanner`, `TableParser` | `NoteReaderTest`, `SampleSetIngestIntegrationTest` |
| EC-30 | `DoneService`, `CliExceptionHandler` | `DoneCommandTest` |
| EC-31, EC-32, EC-33, EC-36 | `FollowupService`, `PeopleDirectory`, `CliExceptionHandler` | `FollowupServiceTest`, `FollowupCommandTest` |
| EC-35 | `ItemProjector` | `SampleSetIngestIntegrationTest` |
| D-2 (reopen) | `ItemProjector` | `ItemProjectorTest`, `ReopenIntegrationTest` |
| NFR-1 | no network code | `NoSendGuardTest`, `PackagedJarIT` |
| NFR-2 | lazy init, per-note transactions | `PackagedJarIT` |
| NFR-3 | `ExitCodes`, `CliExceptionHandler` | `*CommandTest` |
| NFR-4 | `CliExceptionHandler`, logging config | `ErrorOutputTest` |
| NFR-5 | `IngestService` per-note catch-all | `SampleSetIngestIntegrationTest`, `IngestServiceTest` |
| NFR-6 | read-only file access | `NotesUntouchedTest` |
| NFR-7 | ordering rules §7.3, §7.4, SQL `ORDER BY` | `DeterminismTest`, `ReingestIntegrationTest` |

---

## 14. Assumptions (all accepted by the product owner on 2026-12-02)

| Id | Assumption | Section |
|---|---|---|
| A-1 | Base package `com.example.actiontrack` is a placeholder until you give the real groupId. | §1.2 |
| A-4 | Extra tables `meeting_attendee`, `action_item_candidate`, `mention`, `ingest_report_entry` beyond the four named. | §3.1 |
| A-5 | A note's identity is its absolute real path; the same file in two folders is two notes. | §3.2 |
| A-6 | Notes must be UTF-8; other encodings are "not readable text". | §4.1 |
| A-7 | Front matter takes precedence over `Date:`/`Attendees:` lines when both exist. | §4.3 |
| A-8 | A weekday prefix on a date (`Wed 16 Sep`) is not checked against the date. | §4.3, §5.3 |
| A-9 | A note with **no** Date line but a dated file name uses the file-name date with a warning (EC-26 only names an unparsable line). | §4.3 |
| A-10 | Only `&` splits owners; `A and B` is one (unresolvable) owner phrase. | §4.5 |
| A-11 | `mid-<month>` rolls to next year only when the month is before the meeting's month. | §5.3 |
| A-12 | Shared first names are never resolved using attendee lists of other meetings. | §6.2 |
| A-14 | The EC-24 conflict is "an unchecked mention first seen after the manual done", repeated on every ingest that processes it. | §7.4 |
| A-16 | The draft body has one intro line ("These action items are still open as of …"). | §9.2 |
| A-17 | A people config that exists but is invalid is a usage error (exit 2) for every command. | §10.1 |
| A-18 | A folder that exists but cannot be listed is a usage error (exit 2), like a missing folder. | §10.2 |
| A-19 | `list --json` with no matches prints `[]`, not `No items match.` | §10.2 |
