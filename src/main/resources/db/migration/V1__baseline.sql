-- Baseline: this migration creates nothing on purpose.
--
-- It starts the migration history, and shows that Flyway works with the database.
-- The first tables come in later migrations, together with the rules that protect
-- them (design section 3).
--
-- Never edit this file after it has reached main: Flyway compares it with what it
-- recorded, and the backend would then refuse to start.
SELECT 1;
