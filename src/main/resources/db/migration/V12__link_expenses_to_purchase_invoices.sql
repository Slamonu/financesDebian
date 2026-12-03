-- An expense can be created from a saved purchase invoice and keeps a reference to it (issue #87).
-- One purchase invoice backs at most one expense; plain expenses keep the column NULL.
ALTER TABLE expense
    ADD COLUMN invoice_product_document_id BIGINT;

ALTER TABLE expense
    ADD CONSTRAINT fk_expense_invoice_product_document
        FOREIGN KEY (invoice_product_document_id) REFERENCES invoice_product_document (id);

ALTER TABLE expense
    ADD CONSTRAINT uk_expense_invoice_product_document UNIQUE (invoice_product_document_id);
