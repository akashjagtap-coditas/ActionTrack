# actiontrack

A command-line tool that reads markdown meeting notes, keeps track of the action items in them,
and writes follow-up email **drafts** for the people who own open items.

- `ingest` reads a folder of notes into a local SQLite database. The same item mentioned in
  several meetings becomes one item, and a ticked checkbox in a later meeting closes it.
- `list` shows open, overdue and done items, as a table or as JSON.
- `done` closes an item by hand.
- `followup` writes a plain-text email draft to `drafts/` for one person.

The tool never sends email and never goes on the network. Turning a draft into a Gmail draft is a
separate, manual step (see [Gmail drafts](#gmail-drafts)).

## Requirements

- Java 21
- Maven 3.9 or newer

Nothing else to install: SQLite is embedded through `sqlite-jdbc`, and the schema is created
automatically by Flyway the first time a database is opened.

## Build

```powershell
mvn clean verify
```

This compiles the code, runs all tests (unit tests, sample-set integration tests and a test of the
packaged jar) and checks formatting. The runnable jar is
`target/actiontrack-0.1.0-SNAPSHOT.jar`.

To build the jar without running the tests:

```powershell
mvn package -DskipTests
```

## Quick start

The repository ships with a sample set of meeting notes in `notes/` and a people config in
`src/test/resources/people/people-nine.yaml`.

```powershell
Copy-Item src/test/resources/people/people-nine.yaml people.yaml
java -jar target/actiontrack-0.1.0-SNAPSHOT.jar ingest notes/
java -jar target/actiontrack-0.1.0-SNAPSHOT.jar list --today 2026-10-15
java -jar target/actiontrack-0.1.0-SNAPSHOT.jar followup "Rahul Verma" --today 2026-10-15
```

This creates `./actiontrack.db` and `./drafts/rahul-verma-2026-10-15.md` in the current
directory. Both are git-ignored.

You can also run the CLI from source:

```powershell
mvn spring-boot:run -Dspring-boot.run.arguments="list --today 2026-10-15"
```

## Usage

```
actiontrack [--db=<path>] [--people=<path>] [--verbose] <command> [options]
```

Global options can go before or after the command.

| Option | Default | Meaning |
|---|---|---|
| `--db=<path>` | `./actiontrack.db` | SQLite database file. Created if missing. |
| `--people=<path>` | `./people.yaml` | People config (see below). |
| `--verbose` | off | Debug logging and stack traces on stderr. |
| `-h`, `--help` / `-V`, `--version` | | Help and version. |

### `ingest <folder>`

Reads every `*.md` file directly inside `<folder>` (not subfolders) and prints a summary:

```
Ingested notes/ into ./actiontrack.db
  .md files read: 35 (32 ingested, 3 skipped)
  Items:          95 created, 0 updated, 0 marked done

Skipped (3):
  2026-09-09-notes-final-v2.md   empty file
  scratch.md                     not readable text (binary or non-UTF-8 content)
  untitled.md                    no usable meeting date (no parsable Date line and no date in the file name)

Warnings (8):
  2026-09-17-billing-migration-sync.md:9   ambiguous owner "Priya": Priya Shah, Priya Nair (item #27)
  ...
```

- A malformed note is skipped and reported; it never stops the run.
- Running `ingest` again on the same notes changes nothing. Edited notes are picked up.
- Files that are not `.md` are listed under "Ignored".

### `list`

```powershell
actiontrack list                                   # open items, including overdue
actiontrack list --all                             # open and done
actiontrack list --status overdue --today 2026-10-15
actiontrack list --owner "Priya Shah"              # full name or alias
actiontrack list --owner none                      # Someone / TBD / Everyone / Team items
actiontrack list --owner ambiguous                 # owner could not be decided
actiontrack list --due-before 2026-10-15
actiontrack list --json
```

| Option | Meaning |
|---|---|
| `--status=open\|done\|overdue` | Filter by status. `open` includes overdue items. Can't be combined with `--all`. |
| `--all` | Open and done items. |
| `--owner=<name>` | Full name or alias from the people config, or `none`, or `ambiguous`. |
| `--due-before=YYYY-MM-DD` | Only items due strictly before that date (items with no due date are left out). |
| `--today=YYYY-MM-DD` | Date used to decide what is overdue (default: the real date). |
| `--json` | JSON array instead of the table. |

Filters combine with AND. Items are sorted by due date (no due date last), then by id. Example
table:

```
ID  STATUS   OWNER                              DUE         TASK                              SOURCE
 8  overdue  Rahul Verma                        2026-09-07  review the schema mapping doc     2026-09-17-billing-migration-sync.md
27  overdue  Priya? (Priya Nair | Priya Shah)   2026-09-21  sign off the cutover checklist    2026-09-17-billing-migration-sync.md
90  open     Rahul Verma                        -           write the migration runbook       2026-10-12-billing-post-cutover.md
```

### `done <id>`

```powershell
actiontrack done 90
# Marked #90 done: write the migration runbook
```

An item closed by hand stays closed, even if a later note still shows it open. The next `ingest`
reports that as a status conflict.

### `followup <owner>`

```powershell
actiontrack followup "Rahul Verma" --today 2026-10-15
```

Writes `drafts/<owner-slug>-<date>.md` (overwriting an earlier draft for the same day) and prints
its path and text. The draft lists the person's open items, overdue first:

```
To: rahul.verma@example.com
Subject: Open action items – Rahul Verma – 2026-10-15

Hi Rahul,

These action items are still open as of 2026-10-15.

Overdue
- review the schema mapping doc — due 2026-09-07 — Billing migration sync, 2026-09-17
...

Open
- write the migration runbook — no due date — Billing migration post-cutover, 2026-10-12

Thanks,
Jordan Lee
```

`<owner>` must be a full name or an alias from the people config. A first name shared by two
people (for example `Priya`) is rejected with the list of matching names. Only items whose owner
was resolved to that person are included.

## People config (`people.yaml`)

```yaml
sender: Jordan Lee            # optional; signs the drafts
people:
  - name: Priya Nair
    email: priya.nair@example.com
    aliases: [Priya N]        # optional
  - name: Rahul Verma
    email: rahul.verma@example.com
  - name: Lena Fischer        # email is optional, but followup needs it
```

- `ingest` and `list` work without a people config. Owners are then resolved from each note's
  attendee list only.
- `followup` requires it, and needs an email for the person.

## Writing meeting notes

```markdown
# Meeting: Billing migration sync
Date: 2026-09-17
Attendees: Priya Nair, Rahul Verma, Karan Joshi

## Action items
- [ ] Rahul to review the schema mapping doc by Friday
- [x] Karan to export last quarter invoices
ACTION: Priya to circulate the summary tomorrow

| Owner | Action | Due |
|-------|--------|-----|
| Anita | Refresh the brand kit | 2026-10-09 |
```

- **Meeting date:** a `Date:` line (or `date:` in YAML front matter). If there is none, the date
  in the file name (`2026-09-17-....md`) is used. A note with neither is skipped.
- **Action items:** checkboxes (`-`, `*` or `+`, any indentation), `ACTION:` lines, and tables
  with Owner / Action / Due columns. Text in code blocks, HTML comments and quotes is ignored.
- **Owners:** `<Name> to <task>`, `@handle:`, `Priya N.`, `A & B` (two items),
  `Someone` / `TBD` (no owner), `Everyone` / `Team` (group). First names are matched against
  the note's attendees, then the people config. When two people match, the item is stored as
  ambiguous with both candidates.
- **Due dates:** resolved against the meeting date. For example `by 2026-09-08`, `by 10 Sep`,
  `by Friday`, `by next Tuesday`, `tomorrow`, `EOD`, `end of next week`, `end of month` and
  `mid-October`. Dates after `on`, `from` or `for` are not due dates and stay in the task text.

The full rules are in [docs/spec.md](docs/spec.md).

## Exit codes

| Code | Meaning |
|---|---|
| 0 | Success, including "nothing to follow up" and skipped notes |
| 1 | Unexpected error (for example an unreadable database) |
| 2 | Usage error: bad option or date, missing folder, missing or invalid people config |
| 3 | Not found: unknown item id, unknown or ambiguous person, person without an email |

Errors are one or two sentences on stderr, for example
`actiontrack: no item with id 9999. Run 'actiontrack list --all' to see item ids.` Add
`--verbose` for a stack trace.

## Gmail drafts

The CLI has no email or Gmail code at all. A guard test enforces this. To turn a draft file into
a Gmail draft, ask Claude Code to create it through the Gmail MCP connector, following
[docs/gmail-drafting.md](docs/gmail-drafting.md). The connector's send tools are denied in
`.claude/settings.json`, so only drafts can be created.

## Development

| Command | Purpose |
|---|---|
| `mvn test` | All unit and integration tests |
| `mvn test -Dtest=ClassName#method` | One test |
| `mvn verify` | Tests, the packaged-jar test (`PackagedJarIT`) and the formatting check |
| `mvn spotless:apply` | Format the code (google-java-format) |

Stack: Java 21, Spring Boot 3.5 (non-web), picocli, SQLite with Flyway, JUnit 5 and AssertJ.

```
src/main/java/com/example/actiontrack/
  cli/         picocli commands (delegate only) and output renderers
  service/     use cases: ingest, list, done, followup
  parser/      note parsing: masking, header, checkboxes, tables, owner and due phrases
  resolver/    meeting and due dates, people config, owner resolution
  dedup/       task normalisation, dedup keys, item projection
  repository/  SQLite access and Flyway migrations
  mail/        draft composition and the drafts/ file writer
```

Work is spec-driven: [docs/requirements.md](docs/requirements.md) →
[docs/spec.md](docs/spec.md) → [docs/plan.md](docs/plan.md) → [docs/tasks.md](docs/tasks.md).
The notes in `notes/` are test input and must not be edited. Contributor and Claude Code
guidance is in [CLAUDE.md](CLAUDE.md).
