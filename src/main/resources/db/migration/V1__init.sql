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
    owner_key        TEXT    NOT NULL,            -- dedup component, spec 7.2
    task_text        TEXT    NOT NULL,            -- projected, spec 7.4
    task_key         TEXT    NOT NULL,            -- normalised task, spec 7.1
    due_date         TEXT,                        -- projected; NULL = no due date
    due_raw          TEXT,                        -- raw due text when it could not be resolved
    status           TEXT    NOT NULL CHECK (status IN ('OPEN','DONE')),   -- never 'OVERDUE' (spec 8)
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
    code      TEXT    NOT NULL,                   -- see spec 11.3
    file_name TEXT    NOT NULL,
    line_no   INTEGER,
    item_id   INTEGER REFERENCES action_item(id),
    message   TEXT    NOT NULL
);
