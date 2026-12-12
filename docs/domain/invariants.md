# Invariants

An **invariant** is a business rule that must hold **every time an aggregate is saved**, whatever path the change took (API, UI, migration, test fixture or future code). In DDD the aggregate root is responsible for its own invariants. Rules that span aggregates are enforced by a domain service inside a single application-service transaction.

**Status legend**

| Status | Meaning |
| --- | --- |
| ✅ Enforced | Enforced on every write path the code has today |
| ⚠️ Partial | Enforced on the main path but bypassable (only in DTO/service, case-sensitive in the database, race window, or similar) |
| ❌ Missing | Not enforced; see the linked deviation |

**Where** says which layer enforces the rule today: `DTO` = Bean Validation on the request · `Svc` = application service · `DB` = database constraint · `Agg` = aggregate method. Because the entities have no behaviour today ([DEV-01](deviations.md#dev-01)), **no rule is marked `Agg` yet**. That is the main structural gap between the model and the code.

---

## Cross-cutting: ownership and files

| ID | Invariant | Where today | Status |
| --- | --- | --- | --- |
| **INV-OWN-1** | Every persisted aggregate (User excepted) belongs to exactly one Account, and only that Account's Members can read, change or delete it. | `Svc` (`findByIdAndUserId`, `findAllByUserId…` with the account owner's id) + `DB` (`user_id NOT NULL`) | ✅ (#94) |
| **INV-OWN-2** | The Account always comes from the authenticated access token (the signed-in User's Account), never from request data. | `Svc` (`CurrentUserService.getAccountOwner()`); `DTO` also rejects ownership fields on Expense/Income DTOs and role fields on registration | ✅ |
| **INV-OWN-3** | Every cross-aggregate reference (Expense→Category, Income→Category, Product→Category, Product→Unit, PurchaseLine→Unit) points to an aggregate of the **same owner**. | `Svc` (lookups scoped by user) | ⚠️ Not checked by the database; a direct SQL or fixture write can break it |
| **INV-FILE-1** | A stored file (Expense attachment or Purchase invoice) is at most **20 MB** and is not empty. | `Svc` + multipart limit 20 MB | ✅ |
| **INV-FILE-2** | A stored file is a PDF, JPEG, PNG or WebP, **detected from its content (magic bytes)**, and the detected type is the one stored and served. | `Svc` via `UploadedFileTypes` (magic bytes); the client-declared type and the filename are ignored | ✅ (#15) |

## Identity & Access

| ID | Invariant | Where today | Status |
| --- | --- | --- | --- |
| **INV-ID-1** | Email is unique across all Users, ignoring case; it is stored trimmed and lowercase. | `Svc` (normalise + `existsByEmailIgnoreCase`) + `DB` unique on the stored lowercase value | ✅ |
| **INV-ID-2** | The password is 8–128 characters when set and is stored only as a one-way hash. | `DTO` (`@Size(min=8,max=128)`) + `Svc` (`PasswordEncoder`) | ✅ |
| **INV-ID-3** | A new User always gets `ROLE_USER`; the role can't be supplied by the client. | `Svc` (`DEFAULT_ROLE`) + `DTO` (rejects `role`/`authorities` fields) | ✅ |
| **INV-ID-4** | Display name is not blank after trimming and is at most 255 characters. | `DTO` + `Svc` (trim) + `DB` | ✅ |
| **INV-ID-6** | A User's theme is `SYSTEM`, `LIGHT` or `DARK`, and `SYSTEM` for a new User. Only the User changes it (`PUT /api/auth/me/theme` acts on the caller), the other Members of the Account keep theirs, and it is not a change-history entry: it is a display setting, not Account data. | `DTO` (`@NotNull` enum) + `Svc` (current user only) + `DB` (`NOT NULL`, default and check on `users.theme_preference`) | ✅ (#105) |
| **INV-ID-5** | An access token is accepted only if its signature is valid and it has not expired. | `Svc` (`JwtService`) | ✅ (hand-written, see #9) |
| **INV-ACC-1** | Every User belongs to exactly one Account. A User registered without an Invite owns a new Account; a Member's account owner is itself an account owner (no chains). | `Svc` (`AuthenticationService`, `AccountService`) + `DB` FK `account_owner_id` | ✅ (#94) |
| **INV-ACC-2** | Only the account owner can create, list or revoke Invites. | `Svc` (403) | ✅ (#94) |
| **INV-ACC-3** | An Invite is accepted at most once, only before it expires (7 days after it was created) and only while it is not revoked. Any other token is rejected with one message that doesn't say which case it was. | `Svc` + `DB` (`used_at`, `revoked_at`) | ✅ (#94) |
| **INV-ACC-4** | An Invite token is random (256 bits) and only its SHA-256 hash is stored; the token itself is shown once, when the Invite is created. | `Svc` | ✅ (#94) |

## Ledger — Category

| ID | Invariant | Where today | Status |
| --- | --- | --- | --- |
| **INV-LED-1** | A category name is trimmed, not blank and at most 100 characters. | `DTO` + `Svc` | ⚠️ Entity setter accepts anything ([DEV-01](deviations.md#dev-01)) |
| **INV-LED-2** | Category names are unique per (owner, type, parent), **ignoring case**. | `Svc` (`…IgnoreCase`) + `DB` partial unique indexes, which are **case-sensitive** | ⚠️ Race between check and insert can create `Food` and `food` ([DEV-07](deviations.md#dev-07)) |
| **INV-LED-3** | The hierarchy is at most two levels: a subcategory's parent must be a root category. | `Svc` | ⚠️ Service only |
| **INV-LED-4** | A subcategory has the same type as its parent. | `Svc` | ⚠️ Service only |
| **INV-LED-5** | A category's type and parent can't change after creation. | `Svc` | ⚠️ Service only (setters exist) |
| **INV-LED-6** | A category with subcategories can't be deleted. | `Svc` + `DB` (self-FK) | ✅ |
| **INV-LED-7** | A category used by any Expense or Income can't be deleted. | `Svc` + `DB` FK | By id only (#52) |
| **INV-LED-8** | A category used by any Product can't be deleted. | `Svc` (409 *"Category is used by catalog products"*) + `DB` FK | ✅ (#55) |

## Ledger — Expense and Income

| ID | Invariant | Where today | Status |
| --- | --- | --- | --- |
| **INV-LED-9** | Amount is greater than 0, in EUR, with at most 2 decimal places. The direction comes from the type (Expense/Income), never from the sign. | `DTO` (`@DecimalMin(0, exclusive)`, `@Digits(17, 2)`) + `DB` `NUMERIC(19,2)` | ⚠️ More than 2 decimals is rejected with 400 (#54); still no currency ([DEV-05](deviations.md#dev-05)) |
| **INV-LED-10** | A transaction date is required (a calendar date). | `DTO` + `DB` | ✅ |
| **INV-LED-11** | Every Income, and every Expense **not** created from a Purchase invoice, references **exactly one** Category of the same owner whose type matches (EXPENSE for Expense, INCOME for Income). | `Svc` (`resolveCategoryForTransaction`) + `DB` (`profit.category_id NOT NULL`; `ck_expense_category_or_invoice`) | A request without `categoryId` is refused, never turned into a new Category (#52) |
| **INV-LED-12** | Description is optional, trimmed, at most 255 characters; blank means none. | `DTO` + `Svc` | ✅ |
| **INV-LED-13** | An Expense has at most one invoice attachment; attaching a new file replaces the old one. | `Svc` + `DB` unique `expense_id` | ✅ |
| **INV-LED-14** | Deleting an Expense deletes its attachment. | JPA `orphanRemoval` + `DB` `ON DELETE CASCADE` | ✅ |
| **INV-LED-15** | The invoice review record, when present, is a bounded, well-formed record of what the User confirmed (not arbitrary text). | `Svc`: a JSON object, at most 16 KB (#59) | ⚠️ Bounded and well-formed; the fields are not typed yet ([DEV-12](deviations.md#dev-12)) |
| **INV-LED-16** | An Expense references at most one Purchase invoice, which belongs to the same owner; a Purchase invoice backs at most one Expense. The reference is set on creation and can't be changed. | `Svc` + `DB` unique `invoice_product_document_id` + FK | ✅ (#87) |
| **INV-LED-17** | The amount of an Expense created from a Purchase invoice always equals the invoice total (sum of its line totals); a different submitted amount is replaced. | `Svc` (create and update) | ✅ (#87) |
| **INV-LED-18** | An Expense created from a Purchase invoice has **no Category** of its own; its spending is classified by the Categories of the invoice lines' catalog Products. A plain Expense always has one. | `Svc` + `DB` check `ck_expense_category_or_invoice` | ✅ (#88) |
| **INV-LED-19** | An Expense can only be created from a Purchase invoice whose **every line** is linked to a catalog Product (so every item has a Category). | `Svc` (409 with a clear message) | ✅ (#88) |
| **INV-LED-20** | Every Expense and Income has a Person who is a Member of its Account. It defaults to the Member who records it; an update without a Person keeps the current one. | `Svc` (400 "Choose a person from this account") + `DB` (`person_id NOT NULL`, FK) | ✅ (#94) |
| **INV-LED-21** | Every Expense and Income records the Member who created it and when; every change records the Member who made it and when. These are set by the server, never taken from the request. An update that changes nothing leaves them as they were. | `Svc` + `DB` (`created_by_user_id NOT NULL`) | ⚠️ Records from before #94 have their owner as creator but no creation time (`created_at` is NULL for them) |
| **INV-LED-22** | A new Expense for the same Person, date and amount as one already recorded in the Account is saved only when the request confirms it (`allowDuplicate`); otherwise the User is asked first. Identical expenses are allowed, so this is a confirmation, not a ban. Updates are not checked. | `Svc` (409 with `code: POSSIBLE_DUPLICATE_EXPENSE`) | ✅ (#100) |
| **INV-LED-23** | A client request id, when a new Expense or Income carries one, is a UUID unique per Account; a create that repeats it returns the record it created and saves nothing (safe retries). | `DTO` (`@Pattern`) + `Svc` (lookup first) + `DB` unique `(user_id, client_request_id)` | ⚠️ Two creates with the same new id at the same moment: one gets the generic 409 from the database (#101) |

## Catalog

| ID | Invariant | Where today | Status |
| --- | --- | --- | --- |
| **INV-CAT-1** | A unit name is trimmed, lowercased, not blank and at most 50 characters. | `DTO` + `Svc` | ⚠️ Service only |
| **INV-CAT-2** | Unit names are unique per owner. | `Svc` + `DB` unique (values are stored lowercase, so effectively case-insensitive) | ✅ |
| **INV-CAT-3** | Each User gets the default units `un.`, `kg` and `g` once. After that they behave like any other unit (can be renamed or deleted). | `Svc` on registration; listing is read-only; migration V15 for users who existed before | ✅ (#53) |
| **INV-CAT-4** | Product names are unique per owner, ignoring case; trimmed, 1–255 characters. | `Svc` (`IgnoreCase`) + `DB` unique (case-sensitive) | ⚠️ Same race as INV-LED-2 ([DEV-07](deviations.md#dev-07)) |
| **INV-CAT-5** | A Product's category is an **EXPENSE** category of the same owner. | `Svc` | ⚠️ Service only |
| **INV-CAT-6** | A Product's unit is a Unit of the same owner. | `Svc` + `DB` FK | ✅ |
| **INV-CAT-7** | The default unit price, when present, is greater than 0, with at most 4 decimal places. | `DTO` (`@Digits(15, 4)`) + `Svc` + `DB` `NUMERIC(19,4)` | ✅ More than 4 decimals is rejected with 400 (#54) |
| **INV-CAT-8** | A Unit used by a Product can't be deleted. | `Svc` (409 *"Unit is used by catalog products"*) + `DB` FK | ✅ (#55) |

## Purchases

| ID | Invariant | Where today | Status |
| --- | --- | --- | --- |
| **INV-PUR-1** | A Purchase invoice has a source file and **at least one** line. | `Svc` | ⚠️ Service only |
| **INV-PUR-2** | Lines are numbered 1..n in order, with no gaps or duplicates. | `Svc` (`index + 1`) | ⚠️ Service only; no unique `(document_id, line_number)` in the database |
| **INV-PUR-3** | For each line, `lineTotal = round(quantity × unitPrice, 2, HALF_UP)`; a submitted total that differs is rejected. | `Svc` | ✅ (on the only write path) |
| **INV-PUR-4** | Each line's unit is the name of one of the owner's Units **at the time of saving** (a snapshot; later Unit changes don't rewrite history). | `Svc` | ✅ |
| **INV-PUR-5** | Quantity and unit price are greater than 0 with at most 4 decimal places; discount and line total have at most 2; name is 1–255 characters; notes are at most 255 characters. | `DTO` (`@Digits`, #54) + `Svc` | ✅ |
| **INV-PUR-6** | Deleting a Purchase invoice deletes its lines and file. | JPA cascade + `DB` `ON DELETE CASCADE` | ✅ |
| **INV-PUR-7** | A Purchase invoice used by an Expense can't be deleted; the Expense must be deleted first. | `Svc` (409 with a clear message) + `DB` FK | ✅ (#87) |
| **INV-PUR-8** | The same file is saved at most once as a Purchase invoice per owner (compared by the SHA-256 of its content). | `Svc` (409 naming the saved invoice) + `DB` unique `(user_id, file_sha256)` | ⚠️ Invoices saved before #17 that repeat an earlier file keep no hash (the migration keeps it on the first one only) |
| **INV-PUR-9** | An ATCUD, when given, is unique per owner among Purchase invoices. It is stored trimmed, in upper case and without spaces, and must look like `<validation code of 8+ letters or digits>-<number>`; `0` means none. | `Svc` (400 for a malformed one, 409 naming the saved invoice) + `DB` unique `(user_id, atcud)` | ✅ (#17) |
| **INV-PUR-10** | When a Purchase invoice has an invoice total (> 0, at most 2 decimals), its lines add up to it within €0.01, unless the owner confirmed the difference with a note (1–500 characters), which is kept. Without an invoice total nothing is checked. | `Svc` (400 with the two amounts) + `DB` check (> 0) | ✅ #110 |
| **INV-PUR-11** | A product link says that a line text read from an invoice, at one vendor of the owner, is one catalog product of the owner. There is at most one link per owner, vendor and normalised text (upper case, without the leading quantity, punctuation or extra spaces); saving another product for it replaces it. It is only ever a suggestion shown on a line before saving, and it goes when its product or vendor goes. | `Svc` + `DB` unique `(user_id, vendor_id, source_key)`, `ON DELETE CASCADE` | ✅ #111 |
| **INV-PUR-12** | A Purchase invoice's VAT total, when it has one, is at least 0 with at most 2 decimals, and no more than its invoice total when it has one. It is optional: invoices saved before have none. | `Svc` (400) + `DB` check (>= 0) | ✅ #117 |

## Invoice Capture (process rules)

Capture persists nothing, so these are **rules every capture result must satisfy** rather than storage invariants.

| ID | Rule | Where today | Status |
| --- | --- | --- | --- |
| **INV-CAP-1** | Source documents are untrusted. The type is detected from content, size is limited (raw OCR ≤ 10 MB configurable; product listing / processing ≤ 20 MB) and nothing in the document can change system behaviour (prompt or command injection). | `Svc` | ⚠️ Every upload path detects the type from content (#15); limits still differ per endpoint ([DEV-13](deviations.md#dev-13)) |
| **INV-CAP-2** | Processing is bounded: at most `invoice.ocr.pdf-max-pages` (3) pages for the pipeline and 10 for raw OCR, at most 40 M rendered pixels per page, a 60 s timeout per external tool, and a fixed number of OCR attempts per page. | `Svc` (config) | ✅ |
| **INV-CAP-3** | Embedded PDF text is used when present; OCR runs only when it is missing or unusable. | `Svc` (`pdftotext` first) | ✅ |
| **INV-CAP-4** | When OCR runs, several attempts are scored and the best one wins; the choice and its diagnostics are reported. | `Svc` (`OcrAttemptScorer`) | ✅ |
| **INV-CAP-5** | Total, invoice date and invoice number are required. If one is missing or has LOW/UNKNOWN confidence, that is a **CRITICAL** issue. | `InvoiceValidationService` | ✅ |
| **INV-CAP-6** | The merchant must be identified (valid NIF → HIGH; NIF pattern or name → MEDIUM); otherwise **CRITICAL**. | `InvoiceValidationService` | ✅ |
| **INV-CAP-7** | A NIF is 9 digits with a valid mod-11 check digit; otherwise **WARNING**. | `PortugueseNifValidator` | ✅ |
| **INV-CAP-8** | If the QR total and the text total differ by more than €0.01: **CRITICAL**. If `subtotal + VAT ≠ total` (beyond €0.01): **CRITICAL**. If `paid ≠ total` (beyond €0.01): **ERROR**. | `InvoiceValidationService` | ✅ |
| **INV-CAP-9** | Decision: any CRITICAL or ERROR → `MANUAL_REVIEW`. `AUTO_IMPORT` only when total is HIGH, date and number are ≥ MEDIUM, merchant name or NIF is ≥ MEDIUM and at least one reconciliation passed. Anything else → `IMPORT_DRAFT`. | `InvoiceValidationService` | ✅ |
| **INV-CAP-10** | Every draft field carries its confidence, source and warnings so the UI can show *why*. | `FieldValue<T>` | ✅ |
| **INV-CAP-11** | LLM output is only a proposal: it is parsed into typed values, validated against a schema and reconciled, and it never overrides deterministic validation. | Prompt says so, but the response is discarded today | ❌ (stub) [DEV-14](deviations.md#dev-14) (#18) |
| **INV-CAP-12** | Capture **never** writes to the Ledger or Purchases. A human confirms every import, including `AUTO_IMPORT` drafts. | Holds by construction: capture endpoints are stateless | ✅ (the `AUTO_IMPORT` name is misleading, see [DEV-15](deviations.md#dev-15)) |
| **INV-CAP-13** | Invoice contents and extracted financial data are not written to application logs. | No log statement prints extracted text today, but a Tesseract failure logs a summary of the tool output (`LocalTesseractInvoiceOcrService`) and unhandled exceptions log full stack traces | ⚠️ Holds by convention; nothing tests it |
| **INV-CAP-14** | In the import draft, the fiscal QR code is the source of the issuer NIF, customer NIF (unless it is the final-consumer NIF 999999990), invoice number, date, ATCUD, VAT total and total whenever it can be read; OCR never overrides it, and every value where OCR disagrees is reported as a warning. When no QR code can be read, the draft says so. | `InvoiceImportDraftService`, `FiscalDataExtractionService` | ✅ #109 |
| **INV-CAP-15** | When every draft line has an amount and they don't add up to the draft total (beyond €0.01), the draft needs review. A line that looks like a VAT summary row is flagged for review, never silently kept as a product. | `InvoiceImportDraftService` | ✅ #109 |
| **INV-CAP-16** | An image upload is read upright: its EXIF orientation is applied before OCR. A photo's straightening never loses the receipt: when no receipt outline is found, the whole photo is read. Scanned PDFs are read exactly as before. | `ReceiptPhotoNormalizer`, `InvoiceProductListingService` | ✅ #113 |

## Change history

| ID | Invariant | Where today | Status |
| --- | --- | --- | --- |
| **INV-HIS-1** | Every create, update and delete of an Expense, Income, Category, Product, Vendor, Unit or Purchase invoice, every Invite created or revoked and every Member who joins writes one change-history entry in the same transaction, with the acting Member, the time, and the values before and after. | `Svc` (`ChangeHistoryService`) | ⚠️ Service only: the default units created at registration are not logged (#94) |
| **INV-HIS-2** | An update that changes nothing writes no entry; an update entry lists only the fields that changed. | `Svc` | ✅ (#94) |
| **INV-HIS-3** | Change-history entries are never edited or deleted, and they survive the deletion of the record they describe. Only the Members of the Account can read them. | `Svc` (no update/delete path; scoped by account owner) + `DB` (`change_log` has no foreign keys, so nothing cascades into it) | ✅ (#94) |

## Keeping this list honest

- Add a new rule here **before** implementing it, with status ❌, then update the status in the same PR that enforces it.
- An invariant becomes ✅ only when it holds on **every** write path. The target is enforcement inside the aggregate, with database constraints as the safety net.
- Each ⚠️/❌ item links to a deviation, and each deviation links to a board issue.
