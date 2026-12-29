-- The category Education (CAT-1). Both columns that hold a category accept its code.
--
-- The previous version of the backend still works with this. Once an expense has the new code, that
-- version leaves it out of the expense list without an error, though the totals still count it, and
-- cannot open or edit it.
--
-- Never edit this file after it has reached main.

ALTER TABLE expense
  DROP CONSTRAINT expense_category_code,
  ADD CONSTRAINT expense_category_code CHECK (category IN (
    'GROCERIES', 'DINING', 'BILLS_RECHARGES', 'FUEL_TRANSPORT', 'SHOPPING', 'ENTERTAINMENT',
    'HEALTH', 'INSURANCE', 'EDUCATION', 'TRAVEL', 'RENT_HOME', 'TAX_PAYMENTS', 'OTHER')),
  DROP CONSTRAINT expense_ai_category_code,
  ADD CONSTRAINT expense_ai_category_code CHECK (ai_category IN (
    'GROCERIES', 'DINING', 'BILLS_RECHARGES', 'FUEL_TRANSPORT', 'SHOPPING', 'ENTERTAINMENT',
    'HEALTH', 'INSURANCE', 'EDUCATION', 'TRAVEL', 'RENT_HOME', 'TAX_PAYMENTS', 'OTHER'));
