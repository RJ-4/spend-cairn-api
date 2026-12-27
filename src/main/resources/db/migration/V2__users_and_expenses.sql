-- Users, their logins and sessions, and their expenses (design section 3 in spend-cairn).
--
-- This migration runs as sc_owner, which owns the tables. The application connects as sc_app,
-- which must exist already: sc_owner may not create accounts.
--
-- Never edit this file after it has reached main: Flyway compares it with what it
-- recorded, and the backend would then refuse to start.

CREATE TABLE app_user (
  id                 uuid PRIMARY KEY,
  display_name       varchar(50) NOT NULL,
  status             text NOT NULL DEFAULT 'ACTIVE',
  chat_enabled       boolean NOT NULL DEFAULT false,
  notice_version     int,
  notice_accepted_at timestamptz,
  created_at         timestamptz NOT NULL DEFAULT now(),
  last_active_at     timestamptz NOT NULL DEFAULT now(),

  CONSTRAINT app_user_status_code CHECK (status IN ('ACTIVE', 'BLOCKED'))
);

-- A phone login later becomes another row for the same user (AUTH-2).
CREATE TABLE user_identity (
  provider  text NOT NULL,
  subject   text NOT NULL,           -- Google's permanent user ID, not the email
  user_id   uuid NOT NULL REFERENCES app_user ON DELETE CASCADE,
  email     text,
  PRIMARY KEY (provider, subject),

  CONSTRAINT user_identity_provider_code CHECK (provider IN ('GOOGLE'))
);

CREATE TABLE login_session (
  token_hash   bytea PRIMARY KEY,    -- SHA-256 of the token. The token is never stored.
  user_id      uuid NOT NULL REFERENCES app_user ON DELETE CASCADE,
  created_at   timestamptz NOT NULL DEFAULT now(),
  last_used_at timestamptz NOT NULL DEFAULT now()
);

-- Amounts are exact decimals in the currency's main unit, so 500.50 is 500 rupees and 50 paise.
-- The type is numeric without a fixed scale. With a scale, as in numeric(12,2), PostgreSQL would
-- round a third decimal before any check could refuse it.
CREATE TABLE expense (
  id                   uuid PRIMARY KEY,   -- created by the app (EXP-10)
  user_id              uuid NOT NULL REFERENCES app_user ON DELETE CASCADE,
  expense_date         date NOT NULL,
  description          varchar(200) NOT NULL,
  notes                varchar(1000),
  payment_mode         text NOT NULL,
  bill_amount          numeric NOT NULL,
  paid_amount          numeric NOT NULL,
  expected_back_amount numeric NOT NULL DEFAULT 0,
  repayment_status     text,
  category             text NOT NULL DEFAULT 'OTHER',
  category_source      text NOT NULL,
  ai_category          text,               -- what the AI chose, kept for CAT-9
  version              int NOT NULL DEFAULT 0,
  created_at           timestamptz NOT NULL DEFAULT now(),
  updated_at           timestamptz NOT NULL DEFAULT now(),

  -- MON-5 and MON-6. These formulas exist only here.
  my_expense_amount numeric NOT NULL GENERATED ALWAYS AS (
    CASE WHEN repayment_status = 'NOT_COMING_BACK' THEN paid_amount
         ELSE paid_amount - expected_back_amount END) STORED,
  pending_back_amount numeric NOT NULL GENERATED ALWAYS AS (
    CASE WHEN repayment_status = 'PENDING' THEN expected_back_amount
         ELSE 0 END) STORED,

  CONSTRAINT expense_payment_mode_code CHECK (payment_mode IN (
    'UPI', 'CASH', 'NETBANKING', 'CREDIT_CARD', 'DEBIT_CARD', 'PREPAID_CARD', 'WALLET_GIFT_CARD')),
  CONSTRAINT expense_repayment_status_code CHECK (repayment_status IN (
    'PENDING', 'RECEIVED', 'NOT_COMING_BACK')),
  CONSTRAINT expense_category_code CHECK (category IN (
    'GROCERIES', 'DINING', 'BILLS_RECHARGES', 'FUEL_TRANSPORT', 'SHOPPING', 'ENTERTAINMENT',
    'HEALTH', 'INSURANCE', 'TRAVEL', 'RENT_HOME', 'TAX_PAYMENTS', 'OTHER')),
  CONSTRAINT expense_category_source_code CHECK (category_source IN (
    'USER', 'AI', 'PENDING', 'DEFAULT')),
  CONSTRAINT expense_ai_category_code CHECK (ai_category IN (
    'GROCERIES', 'DINING', 'BILLS_RECHARGES', 'FUEL_TRANSPORT', 'SHOPPING', 'ENTERTAINMENT',
    'HEALTH', 'INSURANCE', 'TRAVEL', 'RENT_HOME', 'TAX_PAYMENTS', 'OTHER')),
  -- MON-1 to MON-4 and MON-8. The largest amount is 10,00,00,000 rupees.
  CONSTRAINT expense_amounts_two_decimals CHECK (
    bill_amount = round(bill_amount, 2) AND paid_amount = round(paid_amount, 2)
    AND expected_back_amount = round(expected_back_amount, 2)),
  CONSTRAINT expense_bill_range CHECK (bill_amount > 0 AND bill_amount <= 100000000),
  CONSTRAINT expense_paid_within_bill CHECK (paid_amount BETWEEN 0 AND bill_amount),
  CONSTRAINT expense_expected_back_within_paid CHECK (expected_back_amount BETWEEN 0 AND paid_amount),
  CONSTRAINT expense_status_only_with_expected_back CHECK (
    (expected_back_amount > 0) = (repayment_status IS NOT NULL))
);

CREATE INDEX ON expense (user_id, expense_date DESC, id DESC);
CREATE INDEX ON expense (created_at) WHERE category_source = 'PENDING';

-- Row-level security (SEC-1, design section 3.1). A transaction names its user in app.user_id,
-- and sees and writes only that user's expenses. With no user it sees none: the setting is then
-- missing, or empty on a connection that an earlier transaction used, and both become NULL.
--
-- It is enabled but not forced, so it does not apply to sc_owner, the owner of the table. The
-- functions of later steps that need data across users run as sc_owner and must see all rows.
-- The application must therefore never connect as sc_owner.
ALTER TABLE expense ENABLE ROW LEVEL SECURITY;
CREATE POLICY own_rows ON expense
  USING      (user_id = nullif(current_setting('app.user_id', true), '')::uuid)
  WITH CHECK (user_id = nullif(current_setting('app.user_id', true), '')::uuid);

-- All that the application may do with these tables.
GRANT SELECT, INSERT, UPDATE, DELETE ON app_user, user_identity, login_session, expense TO sc_app;
