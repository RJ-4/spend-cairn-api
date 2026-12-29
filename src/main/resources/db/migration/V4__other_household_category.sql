-- The category Rent & home becomes Other household (CAT-1), and its code RENT_HOME becomes
-- OTHER_HOUSEHOLD, in the rows that exist too. The old code is refused afterwards.
--
-- The previous version of the backend does not fully work with this, which the owner accepts. After a
-- rollback to it, saving an expense as Rent & home fails with a server error. It leaves an expense with
-- the new code out of the expense list without an error, though the totals still count it, and cannot
-- open or edit it. An app that knows only the old code is refused when it sends it.
--
-- Never edit this file after it has reached main.

ALTER TABLE expense
  DROP CONSTRAINT expense_category_code,
  DROP CONSTRAINT expense_ai_category_code;

UPDATE expense SET category = 'OTHER_HOUSEHOLD' WHERE category = 'RENT_HOME';
UPDATE expense SET ai_category = 'OTHER_HOUSEHOLD' WHERE ai_category = 'RENT_HOME';

ALTER TABLE expense
  ADD CONSTRAINT expense_category_code CHECK (category IN (
    'GROCERIES', 'DINING', 'BILLS_RECHARGES', 'FUEL_TRANSPORT', 'SHOPPING', 'ENTERTAINMENT',
    'HEALTH', 'INSURANCE', 'EDUCATION', 'TRAVEL', 'OTHER_HOUSEHOLD', 'TAX_PAYMENTS', 'OTHER')),
  ADD CONSTRAINT expense_ai_category_code CHECK (ai_category IN (
    'GROCERIES', 'DINING', 'BILLS_RECHARGES', 'FUEL_TRANSPORT', 'SHOPPING', 'ENTERTAINMENT',
    'HEALTH', 'INSURANCE', 'EDUCATION', 'TRAVEL', 'OTHER_HOUSEHOLD', 'TAX_PAYMENTS', 'OTHER'));
