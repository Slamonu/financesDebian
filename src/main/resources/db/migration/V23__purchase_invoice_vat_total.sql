-- #117: a purchase invoice keeps the VAT total printed on it (INV-PUR-12), filled in from the receipt or typed in.
-- Nullable: invoices saved before have none. At most the invoice total is checked by the service.
ALTER TABLE invoice_product_document
    ADD COLUMN vat_total NUMERIC(12, 2);
ALTER TABLE invoice_product_document
    ADD CONSTRAINT ck_invoice_product_document_vat_total CHECK (vat_total IS NULL OR vat_total >= 0);
