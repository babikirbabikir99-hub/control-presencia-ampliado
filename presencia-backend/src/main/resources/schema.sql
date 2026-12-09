CREATE TABLE IF NOT EXISTS person (
    code TEXT PRIMARY KEY NOT NULL,
    name TEXT NOT NULL,
    team TEXT NOT NULL,
    created_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS schedule (
    id INTEGER PRIMARY KEY,
    name TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('CORRIDO','PARTIDO','TURNO','GUARDIA')),
    days TEXT NOT NULL,
    grace INTEGER NOT NULL CHECK (grace BETWEEN 0 AND 60),
    created_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS span (
    schedule_id INTEGER NOT NULL REFERENCES schedule(id),
    ordinal INTEGER NOT NULL,
    start_time TEXT NOT NULL,
    end_time TEXT NOT NULL,
    PRIMARY KEY (schedule_id, ordinal)
);
CREATE TABLE IF NOT EXISTS assignment (
    person TEXT NOT NULL REFERENCES person(code),
    schedule_id INTEGER NOT NULL REFERENCES schedule(id),
    day_from TEXT NOT NULL,
    day_to TEXT NOT NULL,
    created_at TEXT NOT NULL,
    CHECK (day_to >= day_from),
    PRIMARY KEY (person, day_from)
);
CREATE TABLE IF NOT EXISTS calendar_exception (
    person TEXT NOT NULL REFERENCES person(code),
    day TEXT NOT NULL,
    schedule_id INTEGER REFERENCES schedule(id),
    reason TEXT NOT NULL,
    created_at TEXT NOT NULL,
    PRIMARY KEY (person, day)
);
CREATE TABLE IF NOT EXISTS punch (
    id INTEGER PRIMARY KEY,
    person TEXT NOT NULL REFERENCES person(code),
    work_day TEXT NOT NULL,
    event_at TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('ENTRADA','SALIDA')),
    origin TEXT NOT NULL CHECK (origin IN ('WEB','SIMULACION')),
    UNIQUE (person, event_at)
);
CREATE INDEX IF NOT EXISTS punch_person_work_day ON punch(person, work_day, id);
CREATE INDEX IF NOT EXISTS punch_person_id ON punch(person, id);
CREATE TABLE IF NOT EXISTS punch_outbox (
    event_id TEXT PRIMARY KEY NOT NULL,
    punch_id INTEGER UNIQUE NOT NULL REFERENCES punch(id)
);
