# actiontrack — Requirements

Status: draft for review · Date: 2026-12-02

This document says **what** actiontrack does. How it does it belongs in `docs/spec.md`.
Example files are referenced as `notes/<file>`. That folder holds the sample notes, which
are fixed test input and are never edited.

## 1. Purpose and scope

Meeting notes pile up as markdown files. Action items get lost, and follow-up emails are
written late or not at all. actiontrack is a command-line tool that:

- reads a folder of markdown meeting notes and extracts the action items,
- keeps track of those items (owner, task, due date, status, source) across meetings,
- lets the user list items and mark them done,
- prepares a follow-up email per owner, which is then saved as a **Gmail draft** for a
  human to review and send.

The system has two parts:

1. **The actiontrack CLI**, with the commands `ingest`, `list`, `done` and `followup`.
   It writes each follow-up as a local draft file.
2. **The Gmail drafting step.** Claude reads a draft file and creates a Gmail draft from it
   through the Gmail MCP connector.

### Non-goals

- **No sending.** Nothing in the system ever sends an email. It only creates drafts.
- No web UI, desktop UI, server or multi-user mode.
- No editing of the source notes. In particular, `done` does not tick boxes in note files.
- No email providers other than Gmail. No calendar, CRM or task-tracker integration.
- No reminders, scheduling or background processes.
- No AI or LLM interpretation of the note text. Extraction follows the fixed rules in this
  document.
- No commands beyond the four listed in this version. A command to reassign the owner of
  an ambiguous item (`assign <id> <person>`) is a candidate for a later version.

## 2. Glossary

| Term | Meaning |
|---|---|
| **Meeting note** | A `.md` file in the ingested folder that describes one meeting. |
| **Meeting date** | The date of the meeting a note describes. All relative due dates are resolved against it. |
| **Attendees** | The people listed in a note's attendee line or front matter, as full names. |
| **People config** | A user-maintained file, `./people.yaml` by default, listing known people. Each person has a full name, optional aliases and an email address. The file also holds the sender name used in follow-ups. |
| **Action item** | A task extracted from a note, with an owner, task text, an optional due date, a status and its source note(s). |
| **Mention** | One occurrence of an action item in one note. A single item can have several mentions. |
| **Owner** | The person responsible for an item. An item's owner is in exactly one of four states: **resolved** (a single known person); **ambiguous** (a first name that matches more than one attendee); **group** (`Everyone`, `Team`); or **none** (`Someone`, `TBD`, or no name). |
| **Due date** | A calendar date by which the item should be done. It may be absent. |
| **Today** | The local system date, unless overridden with `--today <YYYY-MM-DD>`. |
| **Open** | An item that is not done. |
| **Done** | An item ticked `[x]`/`[X]` in a note, or marked with `actiontrack done`. |
| **Overdue** | An open item whose due date is strictly before today. Items without a due date are never overdue. |
| **Duplicate** | A mention with the same resolved owner and similar task text as an existing item. It updates that item instead of creating a new one. |
| **Malformed note** | A `.md` file that cannot be ingested: it is empty, is not readable text, or has no usable meeting date. It is skipped and reported, and the run continues. |
| **Draft** | A follow-up email for one owner: recipient, subject and body. It is written to a local file and later saved to Gmail as an unsent draft. |

## 3. Functional requirements

### FR-1 `actiontrack ingest <folder>`

- **FR-1.1** WHEN the user runs `ingest <folder>` THE SYSTEM SHALL read every file with
  the `.md` extension directly inside `<folder>`, without descending into subfolders.
- **FR-1.2** WHEN `<folder>` contains files without the `.md` extension, or subfolders,
  THE SYSTEM SHALL list them as "ignored" in the run summary and not parse them.
- **FR-1.3** WHEN a note has a `Date:` line or a front-matter `date:` field THE SYSTEM
  SHALL take the meeting date from it. It SHALL accept ISO (`2026-09-01`), day-month-year
  (`9 September 2026`) and weekday-prefixed (`Monday, 14 September 2026`) forms.
- **FR-1.4** WHEN a note has an `Attendees:` line or a front-matter `attendees:` list THE
  SYSTEM SHALL record those people as the meeting's attendees.
- **FR-1.5** WHEN a line anywhere in a note is a checkbox list item THE SYSTEM SHALL
  treat it as an action item. A checkbox list item uses a `-`, `*` or `+` bullet, any
  indentation, and `[ ]`, `[x]` or `[X]`.
- **FR-1.6** WHEN a note contains a table whose header includes Owner, Action and Due
  columns THE SYSTEM SHALL treat each data row as an open action item, taking the due
  date from the Due column.
- **FR-1.7** WHEN a line starts with `ACTION:` THE SYSTEM SHALL treat the rest of the line
  as an open action item.
- **FR-1.8** WHEN a would-be action item is inside a blockquote, a fenced code block or an
  HTML comment THE SYSTEM SHALL ignore it.
- **FR-1.9** WHEN an action item is recognised THE SYSTEM SHALL extract three things:
  - the **owner phrase**: the leading name(s) before `to`, or an `@name:` handle, with an
    optional initial such as `Priya N.`;
  - the **due phrase** (see FR-1.10);
  - the **task text**: the rest of the line, with the owner phrase and the due phrase
    removed.
- **FR-1.10** WHEN an action item contains `by <date expression>`, `due <date
  expression>` or a trailing `tomorrow`, or comes from a table row with a Due value, THE
  SYSTEM SHALL resolve that expression to a calendar date as described in EC-16 to EC-20.
  No other phrase sets a due date.
- **FR-1.11** WHEN an action item is marked `[ ]` THE SYSTEM SHALL record it as open. WHEN
  it is marked `[x]` or `[X]` THE SYSTEM SHALL record it as done.
- **FR-1.12** WHEN an action item is not a duplicate of an existing item THE SYSTEM SHALL
  store it as a new item with a numeric id. The id never changes once assigned.
- **FR-1.13** WHEN an item is stored or updated THE SYSTEM SHALL keep its owner, task text,
  due date, status, and the source file and meeting date of every mention.
- **FR-1.14** WHEN an ingest run finishes THE SYSTEM SHALL print a summary with:
  - the number of notes read;
  - the number of items created, updated and marked done;
  - each skipped malformed note, with its reason;
  - each warning (ambiguous owner, meeting-date fallback, missing attendees, status
    conflict);
  - each ignored file.
- **FR-1.15** WHEN no `--db <path>` option is given THE SYSTEM SHALL store its data in
  `./actiontrack.db`. Otherwise it SHALL use the given path. This applies to every
  command.
- **FR-1.16** WHEN no `--people <path>` option is given THE SYSTEM SHALL read the people
  config from `./people.yaml`. WHEN the people config is absent THE SYSTEM SHALL still
  ingest and list, resolving owners from attendee lists only.

### FR-2 `actiontrack list`

- **FR-2.1** WHEN the user runs `list` with no `--status` or `--all` option THE SYSTEM
  SHALL print a table of open items, including overdue ones. The columns are id, status,
  owner, due, task and source file. For an item with several mentions, the source file is
  the most recent one.
- **FR-2.2** WHEN items are listed THE SYSTEM SHALL sort them by due date ascending, put
  items without a due date last, and break ties by id.
- **FR-2.3** WHEN an open item's due date is before today THE SYSTEM SHALL show its status
  as `overdue`. Other items show `open` or `done`.
- **FR-2.4** WHEN `--owner <name-or-alias>` is given THE SYSTEM SHALL show only items
  owned by that resolved person.
- **FR-2.5** WHEN `--owner none` is given THE SYSTEM SHALL show only items whose owner is
  in the "none" or "group" state. WHEN `--owner ambiguous` is given it SHALL show only
  items whose owner is ambiguous, with their candidate names.
- **FR-2.6** WHEN `--status open` is given THE SYSTEM SHALL show open items, including
  overdue ones. `--status done` SHALL show done items, `--status overdue` only overdue
  items, and `--all` every item regardless of status.
- **FR-2.7** WHEN `--due-before <YYYY-MM-DD>` is given THE SYSTEM SHALL show only items
  whose due date is strictly before that date. Items without a due date are excluded.
- **FR-2.8** WHEN several filters are given THE SYSTEM SHALL show only items that match
  all of them.
- **FR-2.9** WHEN `--json` is given THE SYSTEM SHALL print the same items, in the same
  order, as a JSON array instead of a table. Each element has the table's fields, plus
  every mention (source file and meeting date) and the last follow-up date, if any.
- **FR-2.10** WHEN `--today <YYYY-MM-DD>` is given THE SYSTEM SHALL use that date as today
  for overdue status. This applies to `list` and `followup`.
- **FR-2.11** WHEN no items match THE SYSTEM SHALL print `No items match.` and exit
  successfully.

### FR-3 `actiontrack done <id>`

- **FR-3.1** WHEN the user runs `done <id>` for an open item THE SYSTEM SHALL mark it done,
  record that it was closed manually, and print the id and task text.
- **FR-3.2** WHEN the item is already done THE SYSTEM SHALL leave it unchanged, print that
  it is already done, and exit successfully.

### FR-4 `actiontrack followup <owner>`

- **FR-4.1** WHEN the user runs `followup <owner>` THE SYSTEM SHALL identify the person by
  full name or by a unique alias from the people config.
- **FR-4.2** WHEN the person has at least one open item THE SYSTEM SHALL write one draft
  to `drafts/<owner-slug>-<today>.md`. The draft contains:
  - the recipient: the person's email from the people config;
  - the subject: `Open action items – <Full Name> – <today>`;
  - a plain-text body.

  If a draft for that person and day already exists, it SHALL be overwritten.
- **FR-4.3** WHEN the draft body is written THE SYSTEM SHALL use this layout:
  - it opens with `Hi <first name>,`;
  - an "Overdue" section, then an "Open" section; a section with no items is left out;
  - each item shows its task text, its due date (or "no due date") and its source meeting
    (title and date);
  - it closes with `Thanks,` followed by the sender name from the people config, or
    `Thanks,` alone if none is configured.
- **FR-4.4** WHEN the draft is written THE SYSTEM SHALL also print it to standard output,
  along with the path of the draft file.
- **FR-4.5** WHEN the draft is built THE SYSTEM SHALL leave out done items, items owned by
  anyone else, and items whose owner is ambiguous, group or none.
- **FR-4.6** THE SYSTEM SHALL NOT send email, and the CLI SHALL NOT contact Gmail or any
  other email service.
- **FR-4.7** WHEN Claude is asked to create the Gmail draft from a draft file THE SYSTEM
  SHALL create a Gmail draft with exactly that file's recipient, subject and body, through
  the Gmail MCP connector's draft-creation tool. It SHALL NOT call any send tool.
- **FR-4.8** WHEN a draft is written THE SYSTEM SHALL record today as the last follow-up
  date of every item included in it.

## 4. Edge-case requirements

### Duplicates

- **EC-1 Repeated items merge.** WHEN a mention has the same resolved owner and similar
  task text as an existing item THE SYSTEM SHALL add the mention to that item instead of
  creating a new one. Text differences that SHALL be treated as similar: case,
  punctuation (including `—`), articles, the owner's initial, and the due phrase.
  - Examples:
    - `notes/2026-09-01-quote-portal-kickoff.md` has "Priya to send the revised quote to
      Acme by Friday".
    - `notes/2026-09-08-quote-portal-weekly.md` has "Priya N. to send revised quote to
      Acme — by Friday".
    - `notes/2026-09-15-quote-portal-weekly.md` has "[x] Priya to send the revised quote
      to Acme".
    - All three are one item.
  - Also: Rahul Verma's "estimate the SSO work" and "estimate SSO work by Monday", in the
    14 Sep and 24 Sep onboarding notes.
- **EC-2 Different tasks stay separate.** WHEN two mentions have the same owner but name
  different deliverables THE SYSTEM SHALL keep them as separate items. Examples:
  - "share first wireframes" (`notes/2026-09-01-quote-portal-kickoff.md`) vs "share
    updated wireframes" (`notes/2026-09-15-quote-portal-weekly.md`);
  - "ask Acme for their procurement contact" (09-08) vs "send Acme the procurement form"
    (09-22);
  - "pull Acme's usage report" (09-10) vs "share the usage report with Meera" (09-28).
- **EC-3 Different owners never merge.** WHEN two mentions have similar text but different
  resolved owners THE SYSTEM SHALL keep them as separate items.

### Owners

- **EC-4 No owner.** WHEN the owner phrase is `Someone`, `TBD` or missing THE SYSTEM SHALL
  store the item with owner state "none". It SHALL show the item in `list` and leave it
  out of every follow-up. Examples:
  - "Someone to update the CRM notes" (`notes/2026-09-10-acme-renewal-prep.md`);
  - "TBD to write the design-system changelog" (`notes/2026-09-18-design-review.md`).
- **EC-5 Group owner.** WHEN the owner phrase is `Everyone` or `Team` THE SYSTEM SHALL
  store the item with owner state "group" and treat it like a no-owner item for listing
  and follow-up. Examples:
  - "Everyone to review the prototype…" (`notes/2026-09-18-design-review.md`);
  - "Team to decide on the launch date" (`notes/2026-10-01-quote-portal-weekly.md`).
- **EC-6 Several owners and helpers.** WHEN the owner phrase is `A & B` THE SYSTEM SHALL
  create one item per person. WHEN it is `A (with B)` THE SYSTEM SHALL make A the only
  owner and keep "with B" in the task text. Examples, both from
  `notes/2026-09-18-design-review.md`:
  - "Anita & Rahul to agree on the component API by Wednesday";
  - "Lena (with Priya) to collect user feedback…".
- **EC-7 `@handle` owners.** WHEN the item starts with `@name:` THE SYSTEM SHALL treat
  `name` as the owner phrase, ignoring case. Example: "@anita: audit colour contrast…"
  (`notes/2026-09-18-design-review.md`) belongs to Anita Desai.
- **EC-8 Same first name, resolved by attendees.** WHEN an owner's first name matches
  exactly one attendee of that meeting THE SYSTEM SHALL resolve the owner to that
  attendee. Examples:
  - "Rahul" is Rahul Mehta in `notes/2026-09-02-standup.md` and Rahul Verma in
    `notes/2026-09-03-billing-migration-sync.md`;
  - "Priya" is Priya Nair in `notes/2026-09-01-quote-portal-kickoff.md` and Priya Shah in
    `notes/2026-09-09-qa-standup.md`.
- **EC-9 Same first name, resolved by initial.** WHEN the owner phrase includes a surname
  initial (`Priya N.`, `Priya S.`) THE SYSTEM SHALL use it to pick the matching attendee.
  Example: `notes/2026-09-29-billing-cutover-planning.md`.
- **EC-10 Same first name, unresolved.** WHEN the first name matches more than one
  attendee and no initial settles it THE SYSTEM SHALL store the item with owner state
  "ambiguous" and the candidate names, and SHALL warn in the ingest summary. Examples:
  - "Priya to sign off the cutover checklist"
    (`notes/2026-09-17-billing-migration-sync.md`);
  - "Priya to own the hiring plan" and "Rahul to prepare the architecture overview"
    (`notes/2026-09-30-q4-offsite.md`);
  - "Rahul to review Anita's PR" (`notes/2026-10-07-standup.md`);
  - "Priya to circulate the go/no-go summary" (`notes/2026-10-08-billing-go-no-go.md`).
- **EC-11 No attendee list, or owner not among attendees.** WHEN a note has no attendees
  THE SYSTEM SHALL ingest it and warn "missing attendees". WHEN a note has no attendees,
  or the owner's first name matches no attendee, THE SYSTEM SHALL resolve the owner
  against the people config: if the first name (plus initial, if given) matches exactly
  one person there, that person is the owner; otherwise the owner is ambiguous. Example:
  in `notes/2026-09-23-standup.md`, "Sam" becomes Sam Okafor, and "Rahul" stays
  ambiguous between Rahul Mehta and Rahul Verma.

### Due dates

- **EC-12 Missing due date.** WHEN an item has no due phrase THE SYSTEM SHALL store it
  without a due date. Such an item is never overdue, sorts last in `list`, and appears in
  its owner's follow-up as "no due date". Example: "Sam to share the VPN guide"
  (`notes/2026-09-02-standup.md`).
- **EC-13 Phrases that are not due dates.** WHEN a date appears after `on`, `from`, `for`
  or `before`, or `by` is followed by something that is not a date expression, THE SYSTEM
  SHALL keep that text in the task and SHALL NOT set a due date from it. Examples:
  - "demo the portal to Acme on 2026-10-14" (`notes/2026-10-06-quote-portal-weekly.md`);
  - "freeze invoice edits from 9 Oct" and "schedule cutover for Saturday 10 Oct"
    (`notes/2026-09-29-billing-cutover-planning.md`);
  - "schedule the quarterly business review for November"
    (`notes/2026-10-14-acme-renewal-wrapup.md`);
  - "cut cloud costs by 10% — proposal by 2026-10-09": its due date is 2026-10-09, not
    from "by 10%" (`notes/2026-10-02-finance-sync.md`).
- **EC-14 Absolute dates.** WHEN the due expression is an absolute date (`2026-09-08`,
  `10 Sep`, `2 Oct`, `Oct 3rd`, `15 October`, `Wed 16 Sep`) THE SYSTEM SHALL use that
  date.
- **EC-15 Dates without a year.** WHEN an absolute date has no year THE SYSTEM SHALL use
  the meeting's year. If that date would fall before the meeting date, it SHALL use the
  following year instead.
- **EC-16 Weekday names.** WHEN the due expression is a weekday (`Friday`, `Wed`, `Mon`)
  THE SYSTEM SHALL resolve it to the first such weekday strictly after the meeting date.
  A Friday meeting saying "by Friday" therefore means the following Friday.
  - Example: "by Friday" in `notes/2026-09-01-quote-portal-kickoff.md` (a Tuesday) is
    2026-09-04.
  - Example: "by Mon" in `notes/2026-09-18-design-review.md` (a Friday) is 2026-09-21.
- **EC-17 `next <weekday>`.** WHEN the due expression is `next <weekday>` THE SYSTEM SHALL
  resolve it to that weekday in the calendar week after the meeting's week (weeks run
  Monday to Sunday). Example: "by next Tuesday" in `notes/2026-10-05-onboarding-retro.md`
  (a Monday) is 2026-10-13.
- **EC-18 Tomorrow and EOD.** WHEN the due expression is `tomorrow` THE SYSTEM SHALL use
  the meeting date plus one day. `EOD` SHALL mean the meeting date, and `EOD tomorrow`
  the meeting date plus one day. Examples:
  - "by EOD tomorrow" (`notes/2026-09-21-incident-review.md`) is 2026-09-22;
  - "by EOD" (`notes/2026-10-08-billing-go-no-go.md`) is 2026-10-08;
  - "circulate the offsite summary tomorrow" (`notes/2026-09-30-q4-offsite.md`) is
    2026-10-01.
- **EC-19 Vague periods.** WHEN the due expression is `end of next week` THE SYSTEM SHALL
  use the Friday of the calendar week after the meeting's week. `end of month` SHALL be
  the last calendar day of the meeting's month, and `mid-<month>` the 15th of that month.
  Examples:
  - "by end of next week" (`notes/2026-09-03-billing-migration-sync.md`) is 2026-09-11;
  - "by end of month" (`notes/2026-09-14-onboarding-flow-design.md`) is 2026-09-30;
  - "by mid-October" (`notes/2026-09-30-q4-offsite.md`) is 2026-10-15.
- **EC-20 Due date changes across mentions.** WHEN a duplicate mention from a later
  meeting has a due date THE SYSTEM SHALL replace the item's due date with it. WHEN the
  later mention has no due date THE SYSTEM SHALL keep the existing due date. Examples:
  - Lena's customer quotes are due 2026-09-30, then 2026-10-02
    (`notes/2026-09-14-onboarding-flow-design.md`, then
    `notes/2026-09-24-onboarding-flow-design.md`);
  - Rahul Verma's schema review keeps 2026-09-07 after the dateless mention in
    `notes/2026-09-17-billing-migration-sync.md`.

### Status and re-ingest

- **EC-21 Ticked in a later meeting.** WHEN a `[x]`/`[X]` mention matches an existing open
  item THE SYSTEM SHALL mark that item done. Examples:
  - `notes/2026-09-17-billing-migration-sync.md` closes Karan's invoice export;
  - `[X]` in `notes/2026-10-02-finance-sync.md` closes Karan's cloud-spend approval.
- **EC-22 First seen already ticked.** WHEN a `[x]` mention matches no existing item THE
  SYSTEM SHALL store it as a new done item. Examples:
  - "Karan to revoke access…" (`notes/2026-10-09-security-review.md`);
  - "Lena to update the Acme account notes" (`notes/2026-10-10-sales-weekly.md`).
- **EC-23 Re-ingest is idempotent.** WHEN the same notes are ingested again THE SYSTEM
  SHALL create no new items and SHALL keep every existing id. The summary SHALL report 0
  new items. WHEN a previously ingested note has been edited THE SYSTEM SHALL apply the
  normal duplicate rules (EC-1 to EC-3) to its mentions. An edited item that is no longer
  similar becomes a new item, and the old item stays.
- **EC-24 Manual done is sticky.** WHEN an item closed with `actiontrack done` gets a later
  `[ ]` mention THE SYSTEM SHALL keep it done and report a status conflict in the ingest
  summary.
- **EC-35 Items that stop being mentioned.** WHEN an open item is not mentioned in later
  notes THE SYSTEM SHALL keep it open until it is ticked in a note or closed with `done`.
  Example: Rahul Verma's "write the migration runbook"
  (`notes/2026-10-12-billing-post-cutover.md`) stays open.

### Malformed and irregular notes

- **EC-25 Malformed notes are skipped.** WHEN a `.md` file is empty, is not readable text,
  or has no usable meeting date THE SYSTEM SHALL skip it, report the file and the reason,
  and continue with the remaining notes. Examples:
  - `notes/2026-09-09-notes-final-v2.md` is empty;
  - `notes/scratch.md` is binary content;
  - `notes/untitled.md` has no header and no date in its filename.
- **EC-26 Meeting-date fallback.** WHEN the date line cannot be parsed but the filename
  starts with `YYYY-MM-DD` THE SYSTEM SHALL use the filename date and warn. Example:
  `notes/2026-10-03-sales-pipeline.md` ("Date: sometime last week") gets 2026-10-03, so
  "by Friday" there is 2026-10-09.
- **EC-27 Decoy checkboxes.** WHEN checkbox-like text is inside a blockquote, a fenced
  code block or an HTML comment THE SYSTEM SHALL not create an item from it. Examples:
  - the quoted refund request in `notes/2026-09-21-incident-review.md`;
  - the auditor template and the commented-out hardware-token line in
    `notes/2026-10-09-security-review.md`.
- **EC-28 Formatting variants.** THE SYSTEM SHALL ingest notes regardless of:
  - CRLF line endings (`notes/2026-10-02-finance-sync.md`);
  - YAML front matter (`notes/2026-09-16-standup.md`, `notes/2026-09-30-standup.md`);
  - items outside an "Action items" section, nested items, `*`/`+` bullets, a table row
    and an `ACTION:` line (`notes/2026-09-30-q4-offsite.md`).
- **EC-29 Non-markdown files.** WHEN the folder contains a file that is not `.md` THE
  SYSTEM SHALL list it as ignored and SHALL NOT parse it. Example:
  `notes/2026-09-19-offsite-draft.txt`.

### Commands given bad input

- **EC-30 Unknown id for done.** WHEN `done <id>` names an id that does not exist, or is
  not a number, THE SYSTEM SHALL print a readable error, change nothing, and exit with the
  not-found or usage exit code respectively.
- **EC-31 Owner with no open items.** WHEN `followup <owner>` names a person with no open
  items THE SYSTEM SHALL print that there is nothing to follow up, write no draft, and
  exit successfully.
- **EC-32 Unknown or ambiguous owner for followup.** WHEN `followup <owner>` matches no
  person, or matches more than one (for example `followup Priya`), THE SYSTEM SHALL print
  an error listing any candidates, write no draft, and exit with the not-found code.
- **EC-33 Owner without an email.** WHEN the person has open items but no email in the
  people config THE SYSTEM SHALL print an error naming the person, write no draft, and
  exit with the not-found code.
- **EC-34 Gmail MCP unavailable.** WHEN the Gmail MCP connector is unavailable during the
  drafting step THE SYSTEM SHALL keep the draft file unchanged, report that no Gmail draft
  was created, and SHALL NOT try any other way of reaching Gmail, including any send
  tool. The draft can be pushed to Gmail later from the same file.
- **EC-36 People config missing for followup.** WHEN `followup` runs and the people config
  file does not exist or cannot be read THE SYSTEM SHALL print an error naming the
  expected path, write no draft, and exit with the usage code.

## 5. Non-functional requirements

- **NFR-1 Offline.** Every CLI command, including `followup`, SHALL work without network
  access. Only the Gmail drafting step (FR-4.7) needs the network.
- **NFR-2 Performance.** `ingest` of the 36-file `notes/` folder SHALL finish in under 5
  seconds of wall-clock time on a typical developer laptop, including program start-up.
- **NFR-3 Exit codes.** Every command SHALL exit with one of these codes:

  | Code | Meaning |
  |---|---|
  | 0 | Success. This includes ingest runs that skipped malformed notes, and "nothing to do" results. |
  | 1 | Unexpected internal error, such as an unreadable database. |
  | 2 | Usage error: unknown option, bad date format, non-numeric id, missing folder. |
  | 3 | Not found: unknown id, or an unknown, ambiguous or email-less owner. |

- **NFR-4 Readable errors.** Errors SHALL be printed to standard error as one or two plain
  sentences that name the bad input and say what to do next. Stack traces SHALL appear
  only when `--verbose` is given.
- **NFR-5 Never crash on input.** No note content SHALL cause a non-zero exit from
  `ingest`, other than an unreadable folder.
- **NFR-6 Source notes untouched.** No command SHALL modify, move or delete any file in the
  ingested folder.
- **NFR-7 Deterministic.** Given the same notes, people config, database and `--today`,
  every command SHALL produce the same output.

## 6. Acceptance criteria

Each criterion maps to at least one automated test. Unless stated otherwise, "the sample
set" means the `notes/` folder ingested into an empty database. For deterministic overdue
results, `--today 2026-10-15` is used.

### Ingest

- **AC-FR-1.1** Given the sample set, when `ingest notes/` runs, then the summary reports
  35 `.md` files read, of which 3 are skipped as malformed.
- **AC-FR-1.2** Given the sample set, when ingest runs, then
  `2026-09-19-offsite-draft.txt` appears under "ignored" and no item has it as its source.
- **AC-FR-1.3** Given `2026-09-09-qa-standup.md` and
  `2026-09-14-onboarding-flow-design.md`, when ingested, then their meeting dates are
  2026-09-09 and 2026-09-14.
- **AC-FR-1.4** Given `2026-09-16-standup.md`, when ingested, then its attendees are Anita
  Desai, Lena Fischer and Meera Iyer.
- **AC-FR-1.5** Given `2026-09-30-q4-offsite.md`, when ingested, then the items from the
  `-`, `*` and `+` bullets and from the indented sub-item are all stored.
- **AC-FR-1.6** Given the offsite note, when ingested, then an open item for Anita Desai,
  "Refresh the brand kit", due 2026-10-09, exists.
- **AC-FR-1.7** Given the offsite note, when ingested, then an open item for Karan Joshi,
  "circulate the offsite summary", due 2026-10-01, exists.
- **AC-FR-1.8** Given `2026-09-21-incident-review.md`, when ingested, then exactly one
  Karan Joshi refund item exists, and it has no due date.
- **AC-FR-1.9** Given "Priya to send the revised quote to Acme by Friday", when parsed,
  then the owner phrase is "Priya", the task is "send the revised quote to Acme", and the
  due phrase is "Friday".
- **AC-FR-1.10** Given "Rahul to set up the staging environment by 2026-09-08", when
  parsed, then the due date is 2026-09-08.
- **AC-FR-1.11** Given `- [ ] X to a` and `- [x] X to b` in one note, when ingested, then
  item a is open and item b is done.
- **AC-FR-1.12** Given an empty database, when a note with 4 distinct items is ingested,
  then 4 items with distinct numeric ids exist.
- **AC-FR-1.13** Given the three Acme-quote mentions (EC-1), when ingested, then the item
  lists all three source files with their meeting dates.
- **AC-FR-1.14** Given the sample set, when ingest runs, then the summary shows: the
  counts; the 3 malformed files with reasons; warnings for ambiguous owners, for the
  date fallback in `2026-10-03-sales-pipeline.md`, and for missing attendees in
  `2026-09-23-standup.md`; and the ignored `.txt` file.
- **AC-FR-1.15** Given no `--db`, when ingest runs in an empty directory, then
  `./actiontrack.db` is created. Given `--db /tmp/x.db`, then that file is used instead.
- **AC-FR-1.16** Given no `people.yaml`, when ingest and then `list` run, then both
  succeed, and owners are resolved from attendee lists only. Given
  `--people other.yaml`, then that file is read instead.

### List

- **AC-FR-2.1** Given an ingested sample set, when `list` runs with no options, then:
  - the output has the columns id, status, owner, due, task and source;
  - no done item appears;
  - Anita Desai's "share updated wireframes" shows
    `2026-09-22-quote-portal-weekly.md`, its latest mention, as its source.
- **AC-FR-2.2** Given items due 2026-09-04, 2026-09-03 and none, when listed, then the
  order is 09-03, 09-04, then the item with no date.
- **AC-FR-2.3** Given `--today 2026-10-15`, when listed, then Rahul Verma's "patch the
  outdated express dependency" (due 2026-10-12) shows `overdue`, and Sam Okafor's "enable
  MFA" (due 2026-10-16) shows `open`.
- **AC-FR-2.4** Given `--owner "Priya Shah"`, when listed, then every row's owner is Priya
  Shah, and no Priya Nair or ambiguous rows appear.
- **AC-FR-2.5** Given `--owner none`, when listed, then the Someone, TBD, Everyone and Team
  items appear and no item with a resolved owner does. Given `--owner ambiguous`, then
  only the ambiguous items appear, each showing both candidate names.
- **AC-FR-2.6** Given `--today 2026-10-15`, when listed with each of `--status open`,
  `done` and `overdue`, then: open includes the overdue items; done shows only done
  items; overdue shows only open items due before 2026-10-15. Given `--all`, then the
  number of rows equals open plus done.
- **AC-FR-2.7** Given `--due-before 2026-10-15`, when listed, then no item due on or after
  2026-10-15, and no item without a due date, appears. Karan Joshi's ledger item, due
  2026-10-15, is excluded.
- **AC-FR-2.8** Given `--owner "Rahul Verma" --status overdue --today 2026-10-15`, when
  listed, then only Rahul Verma's open items due before 2026-10-15 appear.
- **AC-FR-2.9** Given `--json`, when listed, then:
  - the output is a valid JSON array with the same items, in the same order, as the
    table;
  - Priya Nair's Acme-quote item carries 3 mentions;
  - an item included in a follow-up carries its last follow-up date.
- **AC-FR-2.10** Given an item due 2026-10-01, when listed with `--today 2026-09-30` and
  then with `--today 2026-10-02`, then it shows `open` the first time and `overdue` the
  second.
- **AC-FR-2.11** Given `--owner "Nobody Known"`, when listed, then the output is `No items
  match.` and the exit code is 0.

### Done

- **AC-FR-3.1** Given an open item with id N, when `done N` runs, then:
  - the output contains N and its task text;
  - N appears in `list --status done`;
  - N no longer appears in the default `list`.
- **AC-FR-3.2** Given a done item N, when `done N` runs, then the output says it is already
  done, nothing changes, and the exit code is 0.

### Followup

- **AC-FR-4.1** Given a people config where Priya Nair has the alias "Priya N", when
  `followup "Priya N"` runs, then the draft is for Priya Nair.
- **AC-FR-4.2** Given Rahul Verma has open items, when `followup "Rahul Verma" --today
  2026-10-15` runs, then `drafts/rahul-verma-2026-10-15.md` exists with:
  - his email as the recipient;
  - the subject `Open action items – Rahul Verma – 2026-10-15`.

  When the command runs a second time, then the same file is overwritten and no second
  file appears.
- **AC-FR-4.3** Given that draft, then:
  - the body starts with `Hi Rahul,`;
  - the "Overdue" section comes before the "Open" section;
  - each item line shows its task, its due date or "no due date", and its source meeting
    title and date;
  - the body ends with `Thanks,` and the configured sender name.

  Given a person with only non-overdue items, then the draft has no "Overdue" section.
  Given no sender name is configured, then the body ends with `Thanks,` alone.
- **AC-FR-4.4** Given the same run, then standard output contains the draft text and the
  draft file path.
- **AC-FR-4.5** Given that draft, then it contains no done item, no item owned by Rahul
  Mehta, and none of the ambiguous "Rahul" items.
- **AC-FR-4.6** Given any `followup` run with network access disabled, then it succeeds,
  and no email is sent or contacted.
- **AC-FR-4.7** Given a draft file and a working Gmail MCP connector, when Claude creates
  the Gmail draft, then exactly one draft exists in Gmail with the file's recipient,
  subject and body, and no send tool was called. This is checked manually or by
  reviewing the transcript.
- **AC-FR-4.8** Given `followup "Rahul Verma" --today 2026-10-15`, then every item in the
  draft has last follow-up date 2026-10-15 in `list --json`. Items not in the draft have
  none.

### Edge cases

- **AC-EC-1** Given the sample set, when ingested, then each repeated item below exists
  exactly once, with the stated mentions, status and due date. This table, together with
  AC-EC-2, is the reference set that defines "similar" task text.

  | # | Owner | Task (normalised) | Mentions (meeting dates) | Status | Due |
  |---|---|---|---|---|---|
  | 1 | Priya Nair | send revised quote to Acme | 09-01, 09-08, 09-15 [x] | done | 2026-09-11 |
  | 2 | Anita Desai | share updated wireframes | 09-15, 09-22 | open | 2026-09-24 |
  | 3 | Sam Okafor | confirm cloud budget with finance | 09-01, 09-15, 09-22 [x] | done | 2026-09-18 |
  | 4 | Rahul Mehta | set up staging environment | 09-01, 09-08 [x] | done | 2026-09-08 |
  | 5 | Rahul Mehta | fix pagination bug | 09-15, 09-22 | open | 2026-09-23 |
  | 6 | Karan Joshi | export last quarter invoices | 09-03, 09-17 [x] | done | 2026-09-10 |
  | 7 | Rahul Verma | review schema mapping doc | 09-03, 09-17 | open | 2026-09-07 |
  | 8 | Meera Iyer | send Acme procurement form | 09-22, 10-01 [x] | done | 2026-09-25 |
  | 9 | Meera Iyer | book renewal call with Acme's CTO | 09-10, 09-28, 10-14 [x] | done | 2026-09-30 |
  | 10 | Anita Desai | finalise welcome-email copy | 09-14, 09-24, 10-05 [x] | done | 2026-09-25 |
  | 11 | Priya Shah | write acceptance tests for signup flow | 09-14, 09-24 [x] | done | 2026-09-18 |
  | 12 | Lena Fischer | collect 5 customer quotes for landing page | 09-14, 09-24 | open | 2026-10-02 |
  | 13 | Rahul Verma | estimate SSO work | 09-14, 09-24 | open | 2026-09-28 |
  | 14 | Karan Joshi | approve Q4 cloud spend | 09-30, 10-02 [X] | done | 2026-10-02 |
  | 15 | Karan Joshi | freeze invoice edits from 9 Oct | 09-29, 10-08 | open | none |
  | 16 | Priya Nair | notify customers about maintenance window | 09-29, 10-08 [x] | done | 2026-10-05 |
  | 17 | Rahul Mehta | deploy beta to staging | 10-01, 10-06, 10-13 [x] | done | 2026-10-07 |
  | 18 | Priya Nair | prepare renewal one-pager | 09-28, 10-14 | open | 2026-10-02 |
- **AC-EC-2** Given the sample set, when ingested, then Anita Desai has separate items for
  "share first wireframes" and "share updated wireframes". Likewise Meera Iyer for
  "procurement contact" and "procurement form", and Lena Fischer for "pull … usage
  report" and "share the usage report". The following are also separate items:
  - Lena Fischer's "collect 5 customer quotes" and "publish the customer quotes";
  - Rahul Verma's "estimate SSO work" and "start SSO spike";
  - Meera Iyer's "demo the portal to Acme" and "follow up on the demo".
- **AC-EC-3** Given two notes with "Priya to X" where Priya resolves to Nair in one and
  Shah in the other, when ingested, then there are two items.
- **AC-EC-4** Given `2026-09-10-acme-renewal-prep.md`, when ingested, then "update the CRM
  notes" has owner state "none", appears in `list --owner none`, and appears in no
  follow-up.
- **AC-EC-5** Given `2026-10-01-quote-portal-weekly.md`, when ingested, then "decide on
  the launch date" has owner state "group".
- **AC-EC-6** Given `2026-09-18-design-review.md`, when ingested, then the following
  exist:
  - "agree on the component API", due 2026-09-23, once for Anita Desai and once for Rahul
    Mehta;
  - "collect user feedback on the prototype (with Priya)", owned only by Lena Fischer.
- **AC-EC-7** Given the same note, then "audit colour contrast on the dashboard" belongs
  to Anita Desai and is due 2026-09-21.
- **AC-EC-8** Given the sample set, then "open the repo access request" belongs to Rahul
  Mehta and "review the schema mapping doc" to Rahul Verma.
- **AC-EC-9** Given `2026-09-29-billing-cutover-planning.md`, then "run the invoice
  rounding tests" belongs to Priya Shah and "notify customers about the maintenance
  window" to Priya Nair.
- **AC-EC-10** Given the sample set, then the 5 items named in EC-10 have owner state
  "ambiguous" with the correct two candidates, and each produces a warning.
- **AC-EC-11** Given `2026-09-23-standup.md` and a people config listing all nine people
  in the sample set, then:
  - the note is ingested with a missing-attendees warning;
  - "rotate the staging credentials" belongs to Sam Okafor;
  - "rebase the feature branch" is ambiguous between Rahul Mehta and Rahul Verma.

  Given no people config, then both items are ambiguous or unresolved, and both are
  warned about.
- **AC-EC-12** Given "Sam to share the VPN guide", then it has no due date, never shows
  `overdue` for any `--today`, sorts after dated items, and appears in Sam Okafor's
  follow-up as "no due date".
- **AC-EC-13** Given the examples in EC-13, then the four on/from/for items have no due
  date, and "cut cloud costs by 10%" is due 2026-10-09 with "10%" kept in its task text.
- **AC-EC-14** Given "by Wed 16 Sep" (2026-09-14 note), "by Oct 3rd" and "results due 15
  October" (offsite), then the due dates are 2026-09-16, 2026-10-03 and 2026-10-15.
- **AC-EC-15** Given a synthetic note dated 2026-12-20 with "by 5 Jan", then the due date
  is 2027-01-05. Given "by 10 Sep" in the 2026-09-03 note, then it is 2026-09-10.
- **AC-EC-16** Given "by Friday" on 2026-09-01, then the due date is 2026-09-04. Given "by
  Mon" on 2026-09-18, then 2026-09-21. Given a synthetic Friday note with "by Friday",
  then the due date is 7 days after the meeting.
- **AC-EC-17** Given "by next Tuesday" on 2026-10-05, then the due date is 2026-10-13.
- **AC-EC-18** Given the three examples in EC-18, then the due dates are 2026-09-22,
  2026-10-08 and 2026-10-01.
- **AC-EC-19** Given the three examples in EC-19, then the due dates are 2026-09-11,
  2026-09-30 and 2026-10-15.
- **AC-EC-20** Given the sample set, then Lena Fischer's "collect 5 customer quotes" is due
  2026-10-02, and Rahul Verma's "review the schema mapping doc" is due 2026-09-07.
- **AC-EC-21** Given the sample set, then Karan Joshi's "export last quarter invoices" and
  "approve the Q4 cloud spend" are both done.
- **AC-EC-22** Given the sample set, then "revoke access for the two ex-contractors" and
  "update the Acme account notes" exist as done items.
- **AC-EC-23** Given an ingested sample set, when `ingest notes/` runs again, then the item
  count and every id are unchanged, and the summary reports 0 new items. Given a copy of
  an ingested note where one item's text was changed to an unrelated task, when the copy
  is ingested in place of the original, then a new item is created and the original item
  still exists.
- **AC-EC-24** Given item N closed with `done N`, when a later note containing it as
  `[ ]` is ingested, then N is still done and the summary reports a conflict for N.
- **AC-EC-25** Given the sample set, then the empty file, `scratch.md` and `untitled.md`
  are reported as skipped with distinct reasons, the run exits 0, and the other notes'
  items are stored.
- **AC-EC-26** Given `2026-10-03-sales-pipeline.md`, then its meeting date is 2026-10-03
  with a warning, and "chase Orbit Labs" is due 2026-10-09.
- **AC-EC-27** Given the sample set, then no item exists for "buy hardware tokens", and
  none for "Owner to remediate finding".
- **AC-EC-28** Given `2026-10-02-finance-sync.md`, then 4 items are stored with no
  carriage-return characters in their text. Given `2026-09-16-standup.md`, then 2 items
  are stored with meeting date 2026-09-16.
- **AC-EC-29** Covered by AC-FR-1.2.
- **AC-EC-30** Given no item 9999, when `done 9999` runs, then a readable error is shown,
  nothing changes, and the exit code is 3. When `done abc` runs, then the exit code is 2.
- **AC-EC-31** Given a person in the people config whose items are all done, when
  `followup` runs for them, then the output says there is nothing to follow up, no draft
  file is written, and the exit code is 0.
- **AC-EC-32** Given `followup Priya`, then the error lists Priya Nair and Priya Shah, no
  draft is written, and the exit code is 3. Given `followup Zed`, then the exit code is 3.
- **AC-EC-33** Given a person with open items but no email in the people config, when
  `followup` runs, then the error names the person, no draft is written, and the exit
  code is 3.
- **AC-EC-34** Given a draft file and the Gmail MCP connector unavailable, when the
  drafting step runs, then the draft file is unchanged, the user is told no Gmail draft
  was created, and no send tool or other route was attempted.
- **AC-EC-35** Given the sample set and `--today 2026-12-02`, then Rahul Verma's "write
  the migration runbook" is open, even though no later note mentions it.
- **AC-EC-36** Given no people config at the expected path, when `followup "Sam Okafor"`
  runs, then the error names the missing path, no draft is written, and the exit code
  is 2.

### Non-functional

- **AC-NFR-1** Covered by AC-FR-4.6, plus `ingest`, `list` and `done` all run with
  network access disabled.
- **AC-NFR-2** Given the sample set, when `ingest notes/` is timed end to end, then it
  takes less than 5 s.
- **AC-NFR-3** Covered by AC-FR-2.11, AC-FR-3.2, AC-EC-25, AC-EC-30, AC-EC-31 and
  AC-EC-32.
- **AC-NFR-4** Given any error case above, then standard error contains no stack trace
  unless `--verbose` is given.
- **AC-NFR-5** Covered by AC-EC-25.
- **AC-NFR-6** Given the sample set, when every command has run, then the checksums of the
  files in `notes/` are unchanged.
- **AC-NFR-7** Given the same inputs and `--today`, when `list --json` runs twice, then
  both outputs are byte-identical.

## 7. Open questions

None at the moment. The questions raised in the first draft were resolved on 2026-12-02:

| Question | Decision | Where it is captured |
|---|---|---|
| Owner when a note has no attendees, or the owner isn't an attendee | Fall back to the people config when the name is unique there | EC-11 |
| Items that stop being mentioned | Stay open | EC-35 |
| Default `list` filter | Open and overdue only; `--all` shows everything | FR-2.1, FR-2.6 |
| Fixing ambiguous owners | `--owner ambiguous` filter now; `assign` command later | FR-2.5, §1 Non-goals |
| Definition of "similar" | The reference table in AC-EC-1 plus the pairs in AC-EC-2 | AC-EC-1, AC-EC-2 |
| Edited notes | Normal duplicate rules | EC-23 |
| Re-running `followup` the same day; follow-up tracking | Overwrite the file; record the last follow-up date | FR-4.2, FR-4.8 |
| Email template | Short, neutral template | FR-4.2, FR-4.3 |
| Exit codes; people config | Codes confirmed; `./people.yaml`, optional for ingest | NFR-3, FR-1.16, EC-36 |
| Source file shown for merged items | Latest mention | FR-2.1 |
