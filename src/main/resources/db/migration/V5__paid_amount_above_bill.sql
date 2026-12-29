-- The amount paid may be more than the bill, as when a card surcharge is added (MON-2). It is from 0 to
-- 10,00,00,000 rupees, the largest amount (MON-8).
--
-- After a rollback to the previous version of the backend, an expense with more paid than its bill is
-- still listed, viewed and counted, but that version refuses to edit it unless the edit lowers the
-- amount paid to the bill or less. It also refuses to add one.
--
-- Never edit this file after it has reached main.

ALTER TABLE expense
  DROP CONSTRAINT expense_paid_within_bill,
  ADD CONSTRAINT expense_paid_range CHECK (paid_amount BETWEEN 0 AND 100000000);
