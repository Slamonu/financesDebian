-- Exports the saved purchase invoices, with their lines, as one JSON array for the draft benchmark (#21, #22).
-- Read-only; leaves out the demo account. Run on the Pi:
--   sudo -u postgres psql -d mywallet -At -o /tmp/ground-truth.json -f export-ground-truth.sql
-- and copy the file to invoices/ground-truth.json (ignored by Git: it holds your purchases).
SELECT coalesce(json_agg(doc ORDER BY doc.id), '[]')
FROM (SELECT d.id,
             d.file_sha256       AS sha256,
             d.original_filename AS filename,
             d.purchase_date     AS "purchaseDate",
             d.atcud,
             d.invoice_total     AS "invoiceTotal",
             v.name              AS vendor,
             v.nif               AS "vendorNif",
             (SELECT json_agg(json_build_object('name', l.name, 'quantity', l.quantity, 'unit', l.unit,
                                                'unitPrice', l.unit_price, 'discount', l.discount_amount,
                                                'total', l.total_price) ORDER BY l.line_number)
              FROM invoice_product l
              WHERE l.document_id = d.id) AS lines
      FROM invoice_product_document d
               JOIN users u ON u.id = d.user_id
               LEFT JOIN vendor v ON v.id = d.vendor_id
      WHERE u.email <> 'demo@my-wallet.invalid') doc;
