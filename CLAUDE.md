# actiontrack

Java CLI that ingests markdown meeting notes, tracks action items, and drafts (never sends)
follow-up emails through the Gmail MCP connector.

## Stack

Proposed, to be confirmed in docs/spec.md:

- Java 21, Maven
- Spring Boot 3.x (non-web), picocli via `picocli-spring-boot-starter`
- SQLite through JDBC, schema managed by Flyway
- JUnit 5 + AssertJ
- Spotless with google-java-format

## Commands

```sh
mvn clean verify                               # build + tests + format check
mvn test                                       # all tests
mvn test -Dtest=ClassName#methodName           # a single test
mvn spotless:apply                             # format code
mvn spring-boot:run -Dspring-boot.run.arguments="<args>"   # run CLI from source
java -jar target/actiontrack-<version>.jar <args>          # run packaged CLI
```

## Workflow (spec-driven development)

- Source of truth, in order:
  `docs/requirements.md` -> `docs/spec.md` -> `docs/plan.md` -> `docs/tasks.md`.
- Never write production code that isn't covered by a task in `docs/tasks.md`.
- If the code needs to differ from the spec, stop and propose a spec change first.
- TDD: write the failing test, then the code, then run the tests.
- Tick a task in `docs/tasks.md` only once its tests pass.

## Hard rules

- NEVER call any Gmail send tool. Drafts only.
- Never edit files in `notes/` (they are test input).
- A malformed note must never crash the run: skip it and report it.
- No business logic in picocli command classes; they only delegate to services.

## Layout

Package structure (see docs/spec.md §1). Base package `com.example.actiontrack` (placeholder
until the real groupId is known). Dependencies point one way: `cli -> service -> parser |
resolver | dedup | repository | mail`.

- `…` — `ActionTrackApplication` (Spring Boot entry point, sets the exit code).
- `….cli` — picocli commands (`RootCommand`, `IngestCommand`, `ListCommand`, `DoneCommand`,
  `FollowupCommand`), `GlobalOptions`, `ExitCodes`, `CliExceptionHandler`. Delegate only.
- `….cli.render` — output formatting only: ingest summary, item table, JSON, draft console output.
- `….service` — use cases (`IngestService`, `ItemQueryService`, `DoneService`,
  `FollowupService`), `TodayProvider`, result records, `UsageException`, `NotFoundException`.
- `….parser` — pure note parsing: `NoteReader`, `MarkdownMasker`, `FrontMatterParser`,
  `NoteHeaderParser`, `ActionItemScanner`, `TableParser`, `OwnerPhraseParser`,
  `DuePhraseExtractor`.
- `….resolver` — `MeetingDateParser`, `DateExpressionGrammar`, `DueDateResolver`,
  `IdentityResolver`, `PeopleDirectory`, `PeopleConfigLoader`.
- `….dedup` — `TaskNormalizer`, `DedupKey`, `ItemProjector`.
- `….repository` — `DatabaseProvider` (SQLite + Flyway) and `JdbcClient` repositories for
  person, meeting note, action item, mention, ingest report.
- `….mail` — `MailDraftPort`, `FileMailDraftAdapter` (writes `drafts/*.md`), `DraftComposer`,
  `OwnerSlug`. No send method, no Gmail/MCP client.
- `….config` — `ClockConfig` (`Clock` bean), `AppPaths`.
- Tests: `FakeMailDraftPort` in `src/test/…/mail`; fixtures in `src/test/resources/fixtures/`
  and `src/test/resources/people/`; Flyway scripts in `src/main/resources/db/migration/`.

## Ask before assuming

If a requirement is ambiguous, ask instead of guessing.
