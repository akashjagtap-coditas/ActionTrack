---
name: note-format
description: Use when working on parsing meeting notes - NoteReader, MarkdownMasker, front matter/header parsing, action-item scanning, owner or due-phrase extraction, or tests that read notes/. Describes the real note format, its variations and the malformed-note rules from docs/spec.md, with examples copied from notes/.
---

# Meeting-note format

The authority is `docs/spec.md` §4 (parser), §5 (dates) and §6 (owners); this page summarises
it. If this page and the spec differ, the spec wins; fix this page.

`notes/` is **read-only test input** (a hook blocks edits). Read files in place; tests that
need an edited note copy it to a `@TempDir` first.

## Basic format

```
# Meeting: <title>                       first level-1 heading; "Meeting:" prefix optional
Date: <date>                             ISO, "9 September 2026", "Monday, 14 September 2026"
Attendees: <Full Name>, <Full Name>, ...  split on , or ;  drop "(remote)"-style suffixes

## Discussion
free text

## Action items
- [ ] <Owner> to <task> [by|due <date expression>]
- [x] <Owner> to <task>                  [x] or [X] = done
```

Header precedence: YAML front matter, then `Date:` / `Attendees:` lines (`[A-7]`). Title falls
back to the file name without extension. A note with a date but no items, title or attendees
is valid.

## Variations the parser must handle (EC-28)

| Variation | Where |
|---|---|
| YAML front matter (`title`, `date`, `attendees` flow list) instead of header lines | `2026-09-16-standup.md`, `2026-09-30-standup.md` |
| CRLF line endings; `\r` must never reach stored text | `2026-10-02-finance-sync.md` |
| `-`, `*`, `+` bullets; `[X]` upper-case | `2026-10-02-finance-sync.md`, `2026-09-30-q4-offsite.md` |
| Items outside an "Action items" heading; nested checkbox (an independent item) | `2026-09-30-q4-offsite.md` |
| Table with Owner, Action and Due columns | `2026-09-30-q4-offsite.md` |
| `ACTION:` line (upper-case keyword) | `2026-09-30-q4-offsite.md` |
| Date as `9 September 2026` / `Monday, 14 September 2026` | `2026-09-09-qa-standup.md`, `2026-09-14-onboarding-flow-design.md` |
| No attendee list (warn `MISSING_ATTENDEES`) | `2026-09-23-standup.md` |
| Unparsable date, filename date used (warn `DATE_FALLBACK`) | `2026-10-03-sales-pipeline.md` |
| Owner forms: `Priya N.`, `Priya S.`, `@anita:`, `A & B`, `X (with Y)`, `Someone`, `TBD`, `Everyone`, `Team` | `2026-09-18-design-review.md`, `2026-09-29-billing-cutover-planning.md`, `2026-09-10-acme-renewal-prep.md`, `2026-10-01-quote-portal-weekly.md` |
| Decoy checkboxes in blockquote / fenced code / HTML comment (masked, EC-27) | `2026-09-21-incident-review.md`, `2026-10-09-security-review.md` |
| Not a `.md` file: ignored, never parsed (EC-29) | `2026-09-19-offsite-draft.txt` |

## Recognition rules (spec §4.2, §4.4, §4.5)

- **Masked, never scanned**: front matter (line 1 is `---`, until `---` or `...`; unclosed ->
  normal line), fenced code (```` ``` ```` or `~~~`, unclosed masks to EOF), `<!-- ... -->` spans
  only, blockquote lines (first non-space char `>`, that line only).
- **Checkbox**: `^\s*[-*+]\s+\[(?<mark>[ xX])\]\s+(?<body>\S.*?)\s*$`. Any indent, any position.
- **ACTION line**: `^\s*ACTION:\s*(?<body>\S.*?)\s*$` -> open item.
- **Table**: header cells include `owner`, `action`, `due` (any order, case-insensitive), then a
  delimiter row; rows run until a line without `|`. Due phrases inside the Action cell are not
  extracted.
- **Body split**: `@handle: rest` -> owner `handle`; else `OWNERS (with H)? to rest`; else no
  owner. Only `&` splits owners (`A and B` does not, `[A-10]`). Helper is appended to the task
  as ` (with H)`.
- **Due phrase**: rightmost `by|due <EXPR>` followed by a non-letter/digit, or a trailing
  `tomorrow`. `on`, `from`, `for`, `before`, and `by <non-date>` (`by 10%`) are task text, not
  due dates (EC-13). Grammar and resolution: spec §5.1-§5.4.
- **Task cleanup**: collapse whitespace, trim, strip trailing `[\s—–\-,;:]+` and one `.`.

## Malformed-note rules (spec §4.1, EC-25)

Checked in this order; the first that fires is the skip reason. A skipped note never stops the
run (NFR-5).

| # | Check | Code | Sample |
|---|---|---|---|
| 1 | Reading throws `IOException` | `UNREADABLE` | — |
| 2 | 0 bytes, or only whitespace after removing a UTF-8 BOM | `EMPTY` | `2026-09-09-notes-final-v2.md` |
| 3 | Not strict UTF-8, contains U+0000, or > 10 % C0/C1 control chars (except `\t\r\n`) | `NOT_TEXT` | `scratch.md` (starts `00 01 02 FF`) |
| 4 | No parsable front-matter `date` / `Date:` line **and** no valid `YYYY-MM-DD` file-name prefix | `NO_DATE` | `untitled.md` |
| 5 | Any unexpected exception while parsing | `PARSE_ERROR` | — |

A bad or missing date with a dated file name is **not** malformed: use the file-name date and
warn `DATE_FALLBACK` (EC-26, `[A-9]`).

## Examples from notes/

### 1. Canonical note — `2026-09-01-quote-portal-kickoff.md`

```markdown
# Meeting: Quote portal kickoff
Date: 2026-09-01
Attendees: Priya Nair, Rahul Mehta, Anita Desai, Sam Okafor

## Discussion
We agreed to rebuild the quote portal in phases, starting with the customer-facing quote view. Acme is waiting on a revised quote and is our reference customer for the pilot. Cloud spend for staging still needs sign-off.

## Action items
- [ ] Priya to send the revised quote to Acme by Friday
- [ ] Rahul to set up the staging environment by 2026-09-08
- [ ] Anita to share first wireframes by Thursday
- [ ] Sam to confirm cloud budget with finance
```

Expected: 4 open items; `by Friday` -> 2026-09-04 (strictly after the Tuesday meeting);
`by 2026-09-08` -> 2026-09-08; the last item has no due date (EC-12).

### 2. Front matter — `2026-09-16-standup.md`

```markdown
---
title: Team standup
date: 2026-09-16
attendees: [Anita Desai, Lena Fischer, Meera Iyer]
---

## Discussion
Case study draft is next. Pipeline sheet needs an update before the sales review.

## Action items
- [ ] Lena to draft the case study outline by 2026-09-21
- [ ] Meera to update the pipeline sheet by Friday
```

Expected: title, date and attendees come from the YAML; the `---` lines are never scanned.
SnakeYAML may load the unquoted `date` as a `Date`/`LocalDate`, not a string.

### 3. Owner variants — `2026-09-18-design-review.md` (action items)

```markdown
## Action items
- [ ] @anita: audit colour contrast on the dashboard by Mon
- [ ] Anita & Rahul to agree on the component API by Wednesday
- [ ] Lena (with Priya) to collect user feedback on the prototype by 2026-09-25
- [ ] Everyone to review the prototype before the next review
- [ ] TBD to write the design-system changelog
```

Expected: `@anita` -> Anita Desai (EC-7); `Anita & Rahul` -> **two** items (EC-6); task
`collect user feedback on the prototype (with Priya)`; `Everyone` -> GROUP (EC-5), and
`before the next review` is task text, not a due date (EC-13); `TBD` -> NONE (EC-4).

### 4. Items anywhere, nested, bullets, table, ACTION — `2026-09-30-q4-offsite.md` (excerpt)

```markdown
Meera walked through the pipeline. Orbit Labs is the biggest new opportunity, Acme the biggest renewal. She needs final Q4 targets before she can brief her team.
- [ ] Meera to finalise the Q4 sales targets by Oct 3rd
  - [ ] Karan to validate targets against the budget by Oct 5th
* [ ] Lena to run the customer survey, results due 15 October
+ [ ] Sam to propose the on-call rotation by mid-October

## Afternoon: people and process
Hiring: both Priyas were in the room when this came up and both nodded. Architecture: Rahul said an overview doc would stop the repeated questions in standups; it is unclear which Rahul meant.
- [ ] Priya to own the hiring plan for the two QA roles
- [ ] Rahul to prepare the architecture overview by Friday
- [ ] Everyone to submit their Q4 goals by 7 Oct

| Owner | Action | Due |
|-------|--------|-----|
| Anita | Refresh the brand kit | 2026-10-09 |

ACTION: Karan to circulate the offsite summary tomorrow
```

Expected: no "Action items" heading needed; the nested Karan item is independent; `*` and `+`
bullets count; `due 15 October` -> 2026-10-15; `mid-October` -> 2026-10-15; `Priya` and `Rahul`
are AMBIGUOUS (two attendees each, EC-10); the table row gives Anita / `Refresh the brand kit` /
2026-10-09; the `ACTION:` line gives Karan, due `tomorrow` -> 2026-10-01.

### 5. Decoys that must be masked — `2026-10-09-security-review.md` (excerpt)

~~~markdown
```
# example from the auditor's template
- [ ] Owner to remediate finding by <date>
```

<!-- - [ ] Sam to buy hardware tokens for everyone by Friday  (cut from the agenda, not agreed) -->
~~~

and from `2026-09-21-incident-review.md`:

```markdown
> Please make sure someone owns refunds this time.
> - [ ] Karan to refund affected customers by Friday
```

Expected: none of these lines creates an item (EC-27). The `# example ...` line inside the
fence is not the note's title either. The real `- [ ] Karan to refund affected customers` below
the quote in the incident review **is** an item (no due date).

### 6. Irregular and malformed headers

`2026-10-03-sales-pipeline.md` — unparsable date, filename fallback (EC-26):

```markdown
# Meeting: Sales pipeline
Date: sometime last week
Attendees: Meera Iyer, Lena Fischer

## Action items
- [ ] Meera to chase Orbit Labs by Friday
- [ ] Lena to clean up duplicate leads
```

Expected: meeting date 2026-10-03 with a `DATE_FALLBACK` warning; `by Friday` -> 2026-10-09.

`untitled.md` — skipped as `NO_DATE` (no header, no date line, no date in the file name):

```markdown
- [ ] Sam to chase the vendor
- [ ] Priya to send the slides by Friday

no header, no date, no attendees
```

`2026-09-09-notes-final-v2.md` is 0 bytes -> `EMPTY`. `scratch.md` is binary -> `NOT_TEXT`.
