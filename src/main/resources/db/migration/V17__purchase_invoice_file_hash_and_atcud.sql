-- #17: the same purchase invoice can't be saved twice in one account, neither the same file (INV-PUR-8) nor the
-- same ATCUD (INV-PUR-9). Both columns are nullable: an ATCUD is optional, and see the backfill below.
ALTER TABLE invoice_product_document
    ADD COLUMN file_sha256 VARCHAR(64);
ALTER TABLE invoice_product_document
    ADD COLUMN atcud VARCHAR(100);

-- Existing invoices get the SHA-256 of their stored file (lower-case hex, like the application writes it).
UPDATE invoice_product_document
SET file_sha256 = encode(sha256(data), 'hex');

-- If an account already saved the same file more than once, only its first copy keeps the hash, so the unique
-- constraint below can be created; the copies stay as they are and the first one still blocks new copies.
UPDATE invoice_product_document later
SET file_sha256 = NULL
WHERE EXISTS (SELECT 1
              FROM invoice_product_document earlier
              WHERE earlier.user_id = later.user_id
                AND earlier.file_sha256 = later.file_sha256
                AND earlier.id < later.id);

-- NULLs are distinct, so invoices without an ATCUD (or without a hash) don't block each other.
ALTER TABLE invoice_product_document
    ADD CONSTRAINT uk_invoice_product_document_user_file UNIQUE (user_id, file_sha256);
ALTER TABLE invoice_product_document
    ADD CONSTRAINT uk_invoice_product_document_user_atcud UNIQUE (user_id, atcud);
