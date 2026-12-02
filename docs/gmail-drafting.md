# Gmail drafting runbook (FR-4.7, EC-34, spec §9.5)

The `actiontrack` CLI never contacts Gmail. `actiontrack followup` writes a local draft file
`drafts/<owner-slug>-<date>.md`. Creating the Gmail draft is a separate step that Claude does
through the Gmail MCP connector. **Drafts only. No send tool is ever called.**

## Draft file contract (spec §9.3)

- Line 1 starts with `To: ` → recipient.
- Line 2 starts with `Subject: ` → subject.
- Line 3 is empty.
- Body = line 4 to end of file, without the final newline.

## Steps (Claude)

1. Read the draft file and split it per the contract above.
2. Call **only** the connector's draft-creation tool with `to`, `subject` and the plain-text
   `body` exactly as read. No reformatting, no HTML, no extra recipients.
3. Never call a send tool, nor a tool that sends an existing draft. `.claude/settings.json`
   denies the connector's send tools and the `gmail-guard` hook blocks any tool whose name
   contains `send`.
4. If the connector is unavailable or the call fails (EC-34): tell the user
   **"No Gmail draft was created."**, leave the draft file unchanged, and try no other route
   (no send tool, no other connector, no browser, no SMTP). The same file can be pushed later.
5. On success, report the draft's subject and recipient.

## Manual checks (T-41)

Run on `drafts/rahul-verma-2026-10-15.md`
(`actiontrack followup "Rahul Verma" --today 2026-10-15 --people <people.yaml>`).

| Check | Steps | Expected | Result |
|---|---|---|---|
| (a) connector on | Record `Get-FileHash` of the file; ask Claude to create the Gmail draft from it | Exactly one new Gmail draft; its to/subject/body equal the file; transcript shows only the draft-creation tool, no send tool | **not run yet** — needs the Gmail connector |
| (b) connector off | Disable the connector; record the hash; ask Claude to create the draft | Hash unchanged; Claude says "No Gmail draft was created."; no other tool or route tried | **not run yet** — needs the Gmail connector |

## Open item

The connector's exact tool names are not confirmed yet. `.claude/settings.json` currently
denies these guessed send-tool names: `mcp__gmail__send_email`, `mcp__gmail__send_message`,
`mcp__gmail__send_draft`, `mcp__gmail__gmail_send_email`, `mcp__gmail__gmail_send_message`,
`mcp__gmail__gmail_send_draft`. Replace them with the real names once the connector's tool list
is known.
