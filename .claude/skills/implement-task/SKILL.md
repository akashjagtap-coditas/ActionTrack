---
name: implement-task
description: Use when implementing the next task from docs/tasks.md (or a specific task id such as T-07). Runs the TDD loop for one task - failing test, code, mvn test, tick - then reports changed files and any spec drift.
---

# Implement one task from docs/tasks.md

Source of truth, in order: `docs/requirements.md` -> `docs/spec.md` -> `docs/plan.md` ->
`docs/tasks.md`. Requirements win on any conflict. Never write production code that no task
covers.

## 1. Pick the task

- If the user named a task id (`T-07`, `t7`, "task 7"), use that task.
- Otherwise take the **first unticked** task (`- [ ] **T-xx ...**`) in `docs/tasks.md` whose
  "Depends on" tasks are all ticked (`- [x]`). If the first unticked task has an unticked
  dependency, say so and take the dependency instead.
- Say which task you picked and why before writing anything.

## 2. Re-read what the task cites

Every task has `Covers:`, `Files:`, `Depends on:`, `Test first:`, `Notes:` and `Done when:`.

- For each FR-x / EC-x / NFR-x id in `Covers:`, read that requirement **and** its AC-x
  acceptance criterion in `docs/requirements.md` (section 6).
- For each `spec §n` reference, read that section of `docs/spec.md`, plus the matching rows
  of §12 (test strategy), §12.7 (fixtures per edge case) and §13 (traceability).
- Path shorthands: `main/` = `src/main/java/com/example/actiontrack/`,
  `test/` = `src/test/java/com/example/actiontrack/`, `res/` = `src/main/resources/`,
  `tres/` = `src/test/resources/`.
- If the task, spec and requirements disagree, or the task is ambiguous, **stop** and use the
  `spec-sync` skill (or ask). Do not guess.

## 3. Write the failing test

- Write exactly the tests named under `Test first:`, in the test classes named under `Files:`.
- Use the fixtures the spec names (§12.4, §12.7). `notes/` is read-only test input: read it in
  place; if a test needs an edited note, copy it to a `@TempDir` first.
- Use a fixed `Clock` (`2026-10-15T09:00:00Z`, UTC) or `--today`; never `LocalDate.now()`.

## 4. See it fail

Run only the new tests, e.g. (PowerShell, quote `-D` args):

```powershell
mvn -q test "-Dtest=TodayProviderTest"
```

Confirm it fails **for the right reason** (an assertion or a missing class/method), not a
typo or a broken fixture. Quote the failure line in your progress note.

## 5. Implement

- Touch only the files listed under `Files:` unless the code really needs another; mention
  every extra file in the summary.
- Follow the layering in CLAUDE.md: `cli -> service -> parser | resolver | dedup | repository |
  mail`. No business logic in picocli command classes. No send method, no Gmail/MCP/network code.
- Formatting is applied by the PostToolUse hook (`mvn spotless:apply`); do not hand-format.

## 6. Run the tests

1. The task's `Done when:` command (for example `mvn test "-Dtest=A,B"`) -> green.
2. `mvn -q test` -> the whole suite is still green.
3. `mvn spotless:check` -> `BUILD SUCCESS` (required for every task).

"Green" means `BUILD SUCCESS`, `Failures: 0, Errors: 0`, and the named test classes actually
ran (none skipped). If anything is red, fix it before going on.

## 7. Tick the task

Only once step 6 is fully green: change `- [ ] **T-xx` to `- [x] **T-xx` in `docs/tasks.md`.
Change nothing else in that file.

## 8. Summarise

Reply with:

- **Task**: id and title.
- **Tests**: the tests added, and the final `Done when` result.
- **Files changed**: one line each, created vs modified.
- **Spec drift**: anything where the code had to differ from `docs/spec.md` or the task text
  (names, signatures, extra files, behaviour). Write "none" if none. Any real drift must go
  through the `spec-sync` skill; never silently diverge.
- **Next task**: the next unticked task whose dependencies are now met.
