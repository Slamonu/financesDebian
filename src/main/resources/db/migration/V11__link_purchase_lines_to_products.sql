ALTER TABLE invoice_product
    ADD COLUMN product_id BIGINT;

ALTER TABLE invoice_product
    ADD CONSTRAINT fk_invoice_product_product FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE SET NULL;

CREATE INDEX idx_invoice_product_product ON invoice_product (product_id);

-- Link existing purchase lines to the user's catalog product with the same name (ignoring case).
UPDATE invoice_product ip
SET product_id = (SELECT p.id
                  FROM product p
                           JOIN invoice_product_document d ON d.user_id = p.user_id
                  WHERE d.id = ip.document_id
                    AND LOWER(p.name) = LOWER(ip.name)
                  ORDER BY p.id
                  LIMIT 1)
WHERE ip.product_id IS NULL;
