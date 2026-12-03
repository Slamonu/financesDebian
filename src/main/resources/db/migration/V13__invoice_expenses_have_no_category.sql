-- An expense created from a purchase invoice has no category of its own: the invoice items carry the
-- categories of their catalog products (issue #88). Plain expenses still need one.
ALTER TABLE expense
    ALTER COLUMN category DROP NOT NULL;

-- Expenses created from an invoice before this change drop the category they were given.
UPDATE expense
SET category    = NULL,
    category_id = NULL
WHERE invoice_product_document_id IS NOT NULL;

ALTER TABLE expense
    ADD CONSTRAINT ck_expense_category_or_invoice CHECK (
        (invoice_product_document_id IS NULL AND category IS NOT NULL)
        OR (invoice_product_document_id IS NOT NULL AND category IS NULL AND category_id IS NULL)
    );
