-- A category can be left out of the dashboard charts (e.g. a one-off balance adjustment). Its records, and
-- those of its subcategories, are not drawn in the charts but still count in the totals and the savings.
ALTER TABLE finance_category
    ADD COLUMN excluded_from_charts BOOLEAN NOT NULL DEFAULT FALSE;
