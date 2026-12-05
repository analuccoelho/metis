"""Internal SQLite adapter. Its input is supplied by the Java service over stdin."""
import base64
import sqlite3
import sys

sys.stdin.reconfigure(encoding="utf-8")
sys.stdout.reconfigure(encoding="utf-8")
sys.stderr.reconfigure(encoding="utf-8")

ENTRY_COLUMNS = "entry_id, operation_date, description, cents, kind, source, bank_delta, voided"
INSERT_ENTRY = f"INSERT INTO ledger_entries ({ENTRY_COLUMNS}) VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
SCHEMA = (
    """CREATE TABLE IF NOT EXISTS ledger_metadata (
        id INTEGER PRIMARY KEY CHECK (id = 1),
        revision INTEGER NOT NULL CHECK (revision >= 0)
    )""",
    """CREATE TABLE IF NOT EXISTS demo_profile (
        id INTEGER PRIMARY KEY CHECK (id = 1),
        name TEXT NOT NULL CHECK (length(name) BETWEEN 2 AND 80),
        activity TEXT NOT NULL CHECK (length(activity) BETWEEN 2 AND 80)
    )""",
    """CREATE TABLE IF NOT EXISTS ledger_entries (
        sequence INTEGER PRIMARY KEY,
        entry_id TEXT UNIQUE NOT NULL,
        operation_date TEXT NOT NULL,
        description TEXT NOT NULL,
        cents INTEGER NOT NULL CHECK (cents BETWEEN 1 AND 100000000),
        kind TEXT NOT NULL CHECK (kind IN ('sale', 'cost', 'draw', 'transfer')),
        source TEXT NOT NULL CHECK (source IN ('BANK', 'IMPORTED', 'DECLARED')),
        bank_delta INTEGER NOT NULL,
        voided INTEGER NOT NULL CHECK (voided IN (0, 1)),
        CHECK ((source = 'BANK' AND voided = 0 AND (
            (kind = 'sale' AND bank_delta = cents)
            OR (kind IN ('cost', 'draw') AND bank_delta = -cents)
        )) OR (source != 'BANK' AND bank_delta = 0))
    )""",
)


def entry_values(line):
    entry_id, date, description, cents, kind, source, delta, voided = line.split("\t")
    text = base64.b64decode(description, validate=True).decode("utf-8")
    return entry_id, date, text, int(cents), kind, source, int(delta), {"true": 1, "false": 0}[voided]


def initialize(db, lines):
    with db:
        db.execute("BEGIN IMMEDIATE")
        version, = db.execute("PRAGMA user_version").fetchone()
        if version == 1:
            return
        if version != 0:
            raise ValueError("Schema version is not supported")
        for statement in SCHEMA:
            db.execute(statement)
        db.execute("INSERT INTO ledger_metadata (id, revision) VALUES (1, 0)")
        if lines[0] == "registered":
            db.execute("INSERT INTO demo_profile (id, name, activity) VALUES (1, ?, ?)", lines[1:3])
            lines = lines[2:]
        db.executemany(INSERT_ENTRY, map(entry_values, lines[1:]))
        db.execute("PRAGMA user_version = 1")


def profile(db):
    return db.execute("SELECT name, activity FROM demo_profile WHERE id = 1").fetchone()


def register(db, lines):
    name, activity = lines
    with db:
        db.execute("BEGIN IMMEDIATE")
        existing = profile(db)
        if existing:
            return ["unchanged" if existing == (name, activity) else "conflict"]
        db.execute("INSERT INTO demo_profile (id, name, activity) VALUES (1, ?, ?)", (name, activity))
        return ["created"]


def read_ledger(db):
    with db:
        db.execute("BEGIN")
        revision, = db.execute("SELECT revision FROM ledger_metadata WHERE id = 1").fetchone()
        rows = db.execute(f"SELECT {ENTRY_COLUMNS} FROM ledger_entries ORDER BY sequence")
        lines = []
        for entry_id, date, description, cents, kind, source, delta, voided in rows:
            encoded = base64.b64encode(description.encode("utf-8")).decode("ascii")
            lines.append("\t".join((entry_id, date, encoded, str(cents), kind, source, str(delta),
                                    "true" if voided else "false")))
        return [str(revision), *lines]


def change_ledger(db, lines, *, reset):
    revision = int(lines[0])
    with db:
        db.execute("BEGIN IMMEDIATE")
        current, = db.execute("SELECT revision FROM ledger_metadata WHERE id = 1").fetchone()
        if current != revision:
            return ["stale"]
        if reset:
            db.execute("DELETE FROM ledger_entries")
            db.executemany(INSERT_ENTRY, map(entry_values, lines[1:]))
        else:
            for line in lines[1:]:
                operation, value = line.split("\t", 1)
                if operation == "append":
                    db.execute(INSERT_ENTRY, entry_values(value))
                elif operation == "void":
                    db.execute("UPDATE ledger_entries SET voided = 1 WHERE entry_id = ?", (value,))
                else:
                    raise ValueError("Unknown ledger operation")
        db.execute("UPDATE ledger_metadata SET revision = revision + 1 WHERE id = 1")
        return ["saved"]


def run(database_path, action, lines):
    with sqlite3.connect(database_path, timeout=5) as db:
        match action:
            case "version":
                return [str(db.execute("PRAGMA user_version").fetchone()[0])]
            case "initialize":
                initialize(db, lines)
                return []
            case "profile":
                return profile(db) or []
            case "register":
                return register(db, lines)
            case "read_ledger":
                return read_ledger(db)
            case "change_ledger" | "reset_ledger":
                return change_ledger(db, lines, reset=action == "reset_ledger")
            case _:
                raise ValueError("Unknown database action")


if __name__ == "__main__":
    try:
        result = run(sys.argv[1], sys.argv[2], sys.stdin.read().split("\n")[:-1])
        print("\n".join(result), end="\n" if result else "")
    except (sqlite3.Error, ValueError, IndexError) as error:
        print(type(error).__name__, file=sys.stderr)
        sys.exit(1)
