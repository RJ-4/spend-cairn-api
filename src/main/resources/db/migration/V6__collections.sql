-- Collections of expenses (design section 3, COL-1 to COL-3).
--
-- This migration runs as sc_owner, which owns the tables. The application connects as sc_app.
--
-- Never edit this file after it has reached main: Flyway compares it with what it
-- recorded, and the backend would then refuse to start.

-- The target of a foreign key that includes the user, below.
ALTER TABLE expense ADD CONSTRAINT expense_id_user UNIQUE (id, user_id);

CREATE TABLE collection (
  id         uuid PRIMARY KEY,              -- created by the app, so a retry creates one
  user_id    uuid NOT NULL REFERENCES app_user ON DELETE CASCADE,
  name       varchar(50) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT collection_id_user UNIQUE (id, user_id)
);
CREATE UNIQUE INDEX collection_user_name ON collection (user_id, lower(name));

-- Which expense is in which collection. The foreign keys include user_id, because PostgreSQL checks a
-- foreign key without row security: a key on the ID alone would let one user's expense join another's
-- collection.
CREATE TABLE collection_expense (
  collection_id uuid NOT NULL,
  expense_id    uuid NOT NULL,
  user_id       uuid NOT NULL REFERENCES app_user ON DELETE CASCADE,
  PRIMARY KEY (collection_id, expense_id),
  FOREIGN KEY (collection_id, user_id) REFERENCES collection (id, user_id) ON DELETE CASCADE,
  FOREIGN KEY (expense_id, user_id) REFERENCES expense (id, user_id) ON DELETE CASCADE
);
CREATE INDEX ON collection_expense (expense_id);

-- Row-level security, as on expense (SEC-1, design section 3.1).
ALTER TABLE collection ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON collection
  USING      (user_id = nullif(current_setting('app.user_id', true), '')::uuid)
  WITH CHECK (user_id = nullif(current_setting('app.user_id', true), '')::uuid);

ALTER TABLE collection_expense ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON collection_expense
  USING      (user_id = nullif(current_setting('app.user_id', true), '')::uuid)
  WITH CHECK (user_id = nullif(current_setting('app.user_id', true), '')::uuid);

-- All that the application may do with these tables. A membership is only added or removed.
GRANT SELECT, INSERT, UPDATE, DELETE ON collection TO sc_app;
GRANT SELECT, INSERT, DELETE ON collection_expense TO sc_app;
