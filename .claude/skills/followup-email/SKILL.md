---
name: followup-email
description: Use when generating follow-up email content - DraftComposer, FollowupService, FileMailDraftAdapter, the `followup` command output, or creating a Gmail draft from a drafts/*.md file. Covers tone, subject format, body template, the Overdue vs Open sections, and the rule that email is only ever drafted, never sent.
---

# Follow-up email drafts

Authority: `docs/requirements.md` FR-4.x, EC-31..EC-34, EC-36 and `docs/spec.md` §9. If this
page and the spec differ, the spec wins.

## The rule: draft only, never send

- **Never call any Gmail send tool**, nor any tool that sends an existing draft. This is a
  CLAUDE.md hard rule and is enforced by `permissions.deny` and the `gmail-guard` hook.
- The CLI never contacts Gmail or the network (FR-4.6, NFR-1). `MailDraftPort` has one method,
  `save(Draft)`, and no `send`. Do not add a send method, a Gmail/MCP client, an SMTP or HTTP
  dependency, or even a string such as `send_email` to `src/main`; `NoSendGuardTest` fails on it.
- Do not "improve" an item by sending, scheduling or auto-replying. If the user asks to send,
  say this project only drafts and they can send from Gmail themselves.

## Tone

Short, neutral and factual (spec `[A-16]`). One greeting, one intro line, the item lists, a
sign-off. No blame, no urgency words, no exclamation marks, no extra paragraphs, no HTML, no
signature beyond the sender name. The template is fixed; do not reword it per person.

## Subject

```
Open action items – <Full Name> – <today>
```

The separators are **U+2013 en dashes** with spaces, not hyphens. `today` is `yyyy-MM-dd`
(from `TodayProvider`: `--today` or the injected `Clock`).

## Body template (plain text, `\n` line endings)

```
Hi <first name>,

These action items are still open as of <today>.

Overdue
- <task> — due <yyyy-MM-dd> — <meeting title>, <meeting date>

Open
- <task> — <due yyyy-MM-dd | no due date> — <meeting title>, <meeting date>

Thanks,
<sender name>
```

- Item separators are **U+2014 em dashes** with spaces.
- `<first name>` is the first token of the person's full name.
- If no `sender` is configured, the body ends with `Thanks,` alone.

## Overdue vs Open

- Only items with `owner_state = RESOLVED` to this person and `status = OPEN` are included.
  Done items, other people's items, and AMBIGUOUS / GROUP / NONE items are left out (FR-4.5).
- **Overdue** = `due_date < today`. **Open** = everything else, including items with no due
  date (those are never overdue, EC-12) and items due today.
- Overdue comes first. A section with no items is omitted together with its heading.
- Within a section: due date ascending, no due date last, then item id.
- The meeting shown is the item's **latest** mention (same as `list`).

## Draft file

Path: `drafts/<owner-slug>-<today>.md` (slug: NFKD, accents removed, lower-case, non-alphanumeric
runs -> `-`; `Rahul Verma` -> `rahul-verma`). Overwritten if it exists, written atomically, UTF-8.

```
To: rahul.verma@example.com
Subject: Open action items – Rahul Verma – 2026-10-15

Hi Rahul,

These action items are still open as of 2026-10-15.

Overdue
- review the schema mapping doc — due 2026-09-07 — Billing migration sync, 2026-09-17
- estimate the SSO work — due 2026-09-28 — Onboarding flow design, 2026-09-24

Open
- write the migration runbook — no due date — Billing migration post-cutover, 2026-10-12

Thanks,
Jordan Lee
```

Parsing contract: line 1 starts `To: `, line 2 starts `Subject: `, line 3 is empty, the body is
line 4 to end of file without the final newline. After writing, set `last_followup_on = today`
on every included item (FR-4.8).

## Cases that write no draft

| Case | Output | Exit |
|---|---|---|
| No open items (EC-31) | `Nothing to follow up for <Full Name>: no open items.` | 0 |
| Unknown / ambiguous owner, or a bare first name (EC-32, `[D-8]`) | error listing candidates | 3 |
| Open items but no email (EC-33) | `<Full Name> has open items but no email in <path>. Add an email and run followup again.` | 3 |
| People config missing or unreadable (EC-36) | error naming the expected path | 2 |

Exact messages: spec §10.2.

## Creating the Gmail draft (Claude, outside the CLI — FR-4.7, EC-34)

1. Read the draft file and split it per the parsing contract above.
2. Call **only** the Gmail connector's draft-creation tool with `to`, `subject` and the plain-text
   `body` exactly as read: no reformatting, no HTML, no extra recipients.
3. If the connector is unavailable or the call fails: tell the user **no Gmail draft was
   created**, leave the file unchanged, and try no other route (no send tool, no other
   connector, no browser, no SMTP).
4. On success, report the draft's subject and recipient.
