---
name: spec-sync
description: Use when code and spec disagree - a test or implementation needs behaviour that differs from docs/spec.md, or a task in docs/tasks.md no longer matches the spec. Shows the difference, proposes a spec edit, waits for the user's approval, then updates the tasks.
---

# Sync code and spec

CLAUDE.md: "If the code needs to differ from the spec, stop and propose a spec change first."
The order of authority is `docs/requirements.md` -> `docs/spec.md` -> `docs/plan.md` ->
`docs/tasks.md`. This skill never changes `docs/requirements.md`.

## 1. Stop and gather facts

Do not keep coding around the disagreement. Collect:

- the spec text involved, with section number (`spec §5.3`) and its decision/assumption tags
  (`[D-n]`, `[A-n]`) if any;
- the requirement(s) it implements (FR/EC/NFR/AC ids) and their text from
  `docs/requirements.md`;
- the actual or needed behaviour: the code, the failing test, or a concrete example input and
  output (prefer a real line from `notes/`);
- the tasks in `docs/tasks.md` that cite that section or requirement.

## 2. Show the difference

Present it to the user as:

```
Spec says (§x.y):   <quote>
Behaviour is/needs: <what the code does or must do>
Example:            <input> -> spec: <A>, code: <B>
Requirement:        <FR/EC id>: <quote>  -> spec | code is the one that matches it
```

Then say which side is right:

- **Spec is wrong or incomplete** (the code matches the requirement, or the spec missed a
  case) -> propose a spec edit.
- **Code is wrong** -> no spec change; fix the code and say so.
- **Requirement itself is unclear or conflicts** -> do not edit anything; ask the user and,
  if they decide, record it as a new `D-n` row in the spec's decisions log (§0).

## 3. Propose the edit to docs/spec.md

Show the exact change as a before/after block for each touched section, including:

- the tables or examples that must change with it (§4.5 examples, §5.4 phrase table, §12
  test tables, §12.7 fixtures, §13 traceability);
- a new `[A-n]` assumption (§14) or `[D-n]` decision (§0) if the change makes one;
- which tasks in `docs/tasks.md` would change and how (`Covers`, `Files`, `Test first`,
  `Done when`), and whether any **ticked** task would need re-opening.

## 4. Wait for approval

Ask the user to approve, amend or reject the proposal, and **end your turn**. Do not edit
`docs/spec.md`, `docs/tasks.md` or the code until the user clearly says yes in chat. A yes to
one proposal does not cover a later one.

## 5. After approval

1. Apply exactly the approved edit to `docs/spec.md`.
2. Update `docs/tasks.md`: adjust affected tasks; add a new task if new work is needed (same
   format: `Covers`, `Files`, `Depends on`, `Test first`, `Done when`); untick a ticked task
   only if its tests no longer prove the new behaviour, and say so.
3. Resume the code or test change that triggered this, now matching the spec.
4. Summarise: the spec sections changed, the tasks changed, and what is left to do.

If the user rejects the proposal, change the code to match the current spec instead.
