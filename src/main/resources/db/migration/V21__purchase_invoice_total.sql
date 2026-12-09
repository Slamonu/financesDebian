-- #110: a purchase invoice keeps the total printed on it, and why its lines don't add up to it when the owner
-- confirmed that they don't (INV-PUR-10). Both are nullable: invoices saved before have neither and aren't checked.
ALTER TABLE invoice_product_document
    ADD COLUMN invoice_total NUMERIC(12, 2),
    ADD COLUMN total_mismatch_note VARCHAR(500);
ALTER TABLE invoice_product_document
    ADD CONSTRAINT ck_invoice_product_document_invoice_total CHECK (invoice_total IS NULL OR invoice_total > 0);
