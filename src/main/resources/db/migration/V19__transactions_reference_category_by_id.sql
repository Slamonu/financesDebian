-- #52: an expense or income references its category by id only (INV-LED-7, INV-LED-11). The category name copy is no
-- longer written or read; the columns stay, nullable, until a later migration drops them, so the previous release
-- can still be rolled back to. Checked on the production data on 2026-12-08: no plain expense or income lacked a
-- category_id, so nothing is backfilled; if one did, this migration would fail instead of guessing a category.

-- A plain expense needs a category_id (not a name); an expense created from a purchase invoice has none (#88).
ALTER TABLE expense
    DROP CONSTRAINT ck_expense_category_or_invoice;
ALTER TABLE expense
    ADD CONSTRAINT ck_expense_category_or_invoice CHECK (
        (invoice_product_document_id IS NULL AND category_id IS NOT NULL)
        OR (invoice_product_document_id IS NOT NULL AND category_id IS NULL)
    );

-- Every income needs a category_id; its name copy is no longer required.
ALTER TABLE profit
    ALTER COLUMN category_id SET NOT NULL;
ALTER TABLE profit
    ALTER COLUMN category DROP NOT NULL;
