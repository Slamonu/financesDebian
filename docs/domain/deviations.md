# Known Deviations: Implementation vs Model

> ⚠️ **Read this before using the model as a description of the running system.** The domain model and C4 views describe the intended design. The items below are places where the code, as of local `main` `48f38a4` (2026-10-25), does something different. Each one has a severity, evidence in the code and the issue that tracks it on the [FinancesDebian Roadmap board](https://github.com/users/Slamonu/projects/1).

Severity: **High** = can produce wrong or inconsistent data · **Medium** = a rule can be bypassed, or it hurts maintainability noticeably · **Low** = naming, consistency or future-proofing.

| ID | Summary | Severity | Issue |
| --- | --- | --- | --- |
| [DEV-01](#dev-01) | Anemic domain model: entities have public setters and no behaviour; invariants live in services | Medium | #51 |
| [DEV-02](#dev-02) | ~~Transactions store a duplicate category **name**; rename and "in use" checks match by name~~ Resolved: Transactions reference their Category by id only (#52) | Resolved | #52 |
| [DEV-03](#dev-03) | ~~Category reference is optional in the database, and a missing id silently creates a category~~ Resolved: `categoryId` is required and the database enforces it (#52) | Resolved | #52 |
| [DEV-04](#dev-04) | ~~Default units are re-created on every `GET /api/units`; deleted defaults come back~~ Resolved: created once, on registration (#53) | Resolved | #53 |
| [DEV-05](#dev-05) | No `Money` value object or currency ~~; extra decimals are rounded silently~~ (extra decimals are now rejected, #54) | Low | #54 |
| [DEV-06](#dev-06) | ~~Deleting a Category or Unit used by a Product fails only at the database foreign key (generic 409)~~ Resolved: the services refuse with a clear message (#55) | Resolved | #55 |
| [DEV-07](#dev-07) | Case-insensitive uniqueness is checked in services but database indexes are case-sensitive | Low | #56 |
| [DEV-08](#dev-08) | ~~Stored file types are taken from the client-declared `Content-Type`~~ Resolved: detected from content on every upload path (#15) | Resolved | #15 |
| [DEV-09](#dev-09) | ~~Purchase invoices are not linked to Expenses or catalog Products~~ Resolved: lines link to Products (#69), Expenses can be created from invoices (#87) | Resolved | #57 |
| [DEV-10](#dev-10) | Reporting is computed in the browser from full transaction lists | Accepted | — |
| [DEV-11](#dev-11) | Code is packaged by technical layer, not by bounded context; capture orchestration is one 1,386-line class | Low | #58 |
| [DEV-12](#dev-12) | `invoiceReviewMetadata` ~~is unbounded, unvalidated free text~~ is now a JSON object of at most 16 KB (#59); its fields are not typed yet | Low | #59 |
| [DEV-13](#dev-13) | Upload size limits differ between capture endpoints (10 MB vs 20 MB) | Low | #60 |
| [DEV-14](#dev-14) | Local LLM stage is a stub: its response is discarded | Medium | #18 |
| [DEV-15](#dev-15) | `AUTO_IMPORT` suggests automatic import, which doesn't happen; the OpenAI reader path is dead code | Low | #26 |
| [DEV-16](#dev-16) | Files are stored as `BYTEA` inside aggregate rows | Low | #16 |
| [DEV-17](#dev-17) | Code names differ from the ubiquitous language (`Profit`, `InvoiceProductDocument`, `FinanceCategory`, `FinanceUnit`) | Low | #61 |
| [DEV-18](#dev-18) | No UI path from a captured invoice to an Expense; the capture result is display-only | Medium | #62 |
| [DEV-19](#dev-19) | The Account has no table of its own: it is identified by its owner's User id, kept in the `user_id` columns | Low | #94 |

---

## DEV-01

**Anemic domain model.**

- **Model:** aggregates protect their own invariants through intention-revealing methods (`Category.rename()`, `Expense.attachInvoice()`), and entities can't be put into an invalid state.
- **Code:** every entity in `entity/` is a Lombok `@Getter @Setter @SuperBuilder @NoArgsConstructor @AllArgsConstructor` data holder. All rules (INV-LED-1…5, INV-CAT-*, INV-PUR-*) live in `CategoryService` (202 lines), `ProductService` (166), `UnitService` (96) and `InvoiceProductDocumentService` (263), which consist mostly of normalisation and validation. Any new code path, test fixture or migration can call `setType()`, `setParentCategory()` or `setAmount(-5)`.
- **Impact:** rules are bypassable and duplicated (separate trim/blank/length helpers in each of the four services); it's hard to see the rules by reading the domain classes.
- **Fix direction:** introduce factory methods and behaviour on the roots, remove public setters for invariant-bearing fields, and add DB `CHECK` constraints as a safety net (`amount > 0`, `type IN (...)`, `quantity > 0`). Do it incrementally, starting with `FinanceCategory` and `Expense`.

## DEV-02

> **Resolved (#52, 2026-12-08).** Transactions reference their Category by id only. The name copy is no longer written or read: a rename changes only the Category, and "in use" means a Transaction or Product points to it by id. The `expense.category` and `profit.category` columns stay, unused and nullable, until a later migration drops them, so the previous release can still be rolled back to. A check of the production data on 2026-12-08 found no plain Expense or Income without a `category_id` and no name copy that differed from its Category, so nothing had to be backfilled.

**Duplicate category name on Transactions; rename and usage match by name.** (High)

- **Model:** a Transaction references its Category **by id only** (INV-LED-11). The name lives in exactly one place.
- **Code:** `expense.category` and `profit.category` (`VARCHAR(100) NOT NULL`) duplicate the category name next to `category_id`. On rename, `CategoryService.updateCategoryForCurrentUser` runs:
  - `updateCategoryByUserIdAndCategoryId`, which is correct, and
  - `updateCategoryByUserId(userId, previousName, nextName)`, which rewrites the string on **every** Transaction of that type whose name matches case-insensitively, **whatever category it actually points to**.

  Likewise `isCategoryInUse` returns true when *any* Transaction has the same name string.
- **Impact:**
  - Renaming the subcategory `Outros` under `Alimentação` also relabels Transactions under `Transportes / Outros` that still rely on the string, i.e. any row with a null `category_id` (see DEV-03).
  - Deleting a category can be refused because an unrelated record shares its name.
  - Search (`finance-records.js`) can disagree with the displayed category.
- **Fix direction:** backfill `category_id` for all rows (a Flyway migration that matches by owner, type and name, creating root categories where needed), make it `NOT NULL`, stop writing and reading the string, then drop the column. Responses already prefer the FK name (`ExpenseMapper`).

## DEV-03

> **Resolved (#52, 2026-12-08).** `categoryId` is required for every Income and every plain Expense (`400` "Choose a category" otherwise), and no Category is ever created from a Transaction request. Migration `V19` makes `profit.category_id` `NOT NULL` and changes `ck_expense_category_or_invoice` to require `category_id` (not the name) on every Expense not created from a Purchase invoice.

**Category reference optional; implicit category creation.**

- **Model:** a Transaction must reference an existing Category (INV-LED-11). Categories are created explicitly by the User.
- **Code:** `expense.category_id` / `profit.category_id` are nullable (V1 migration). `CategoryService.resolveCategoryForTransaction` **creates a new root category** whenever the request has no `categoryId`, using the free-text `category` field. The UI stopped offering inline creation in `54c69c8`, but the API still does it.
- **Impact:** typos in API calls create junk categories; legacy rows may have no category id.
- **Fix direction:** same migration as DEV-02. Then make `categoryId` required in `CreateExpenseRequestDTO` / `CreateProfitRequestDTO` and drop the free-text field.

## DEV-04

**Default units re-created on read.** *Resolved (#53): `AuthenticationService.register` creates the defaults once, `UnitService.getCurrentUserUnits()` is read-only and writes nothing, and migration V15 gives users who registered after V6 any default they are missing, once. A deleted or renamed default now stays that way.*

- **Model:** default units are created once per User (INV-CAT-3) and then behave like any other Unit.
- **Code:** `UnitService.getCurrentUserUnits()` is `@Transactional` (not read-only) and calls `ensureDefaultUnits(user)` on **every** call, re-inserting `un.`, `kg` and `g` if they are missing.
- **Impact:** a User can't permanently delete a default unit. A GET request writes to the database. If a default is renamed (for example `kg` → `quilo`), a new `kg` appears on the next read.
- **Fix direction:** create the defaults once, on registration (`UserRegistered`). For existing users, rely on the V6 migration, which already seeded them. Make the read method `readOnly = true`.

## DEV-05

**No Money value object; silent rounding.** *Partly resolved (#54): the request DTOs reject extra decimals with 400 (`@Digits(17, 2)` on Expense and Income amounts, line discounts and line totals; `@Digits(15, 4)` on quantities, unit prices and default unit prices), so nothing is rounded silently any more. `Money` (amount + currency) is still to do, when a second currency is needed.*

- **Model:** amounts are a `Money` value object (amount + currency EUR, scale 2) that **rejects** more than 2 decimals (INV-LED-9, ASM-05).
- **Code:** `BigDecimal amount` with `@DecimalMin` only. PostgreSQL `NUMERIC(19,2)` rounds `10.005` to `10.01` silently. The capture draft has a `currency` field, but the Ledger ignores it. Unit prices behave the same way at scale 4.
- **Fix direction:** add `@Digits(integer=17, fraction=2)` (and `fraction=4` for unit prices) to the DTOs now; introduce `Money` as an `@Embeddable` when currency becomes relevant.

## DEV-06

**Missing "in use by Product" checks.** *Resolved (#55): `CategoryService` and `UnitService` check `ProductRepository.existsByUserIdAndCategoryId` / `existsByUserIdAndUnitId` before deleting and answer 409 with "Category is used by catalog products" or "Unit is used by catalog products"; the foreign keys stay as a safety net.*

- **Model:** a Category or Unit used by a Product can't be deleted, and the User is told why (INV-LED-8, INV-CAT-8).
- **Code:** `CategoryService.isCategoryInUse` checks Expenses and Incomes only. `UnitService.deleteUnitForCurrentUser` checks nothing. Both rely on the foreign key, which `GlobalExceptionHandler` turns into a generic *"The request conflicts with an existing record"* (409).
- **Fix direction:** add `productRepository.existsByUserIdAndCategoryId` / `…AndUnitId` checks with clear `ConflictException` messages and tests.

## DEV-07

**Case-insensitive uniqueness only in services.**

- **Model:** Category names (per owner, type and parent) and Product names (per owner) are unique ignoring case (INV-LED-2, INV-CAT-4).
- **Code:** services use `…IgnoreCase` lookups, but the PostgreSQL indexes (`uk_finance_category_root_name`, `uk_finance_category_child_name`, `uk_product_user_name`) compare case-sensitively. Two concurrent requests can create `Food` and `food`. Units are fine because names are stored lowercase.
- **Fix direction:** add a Flyway migration that replaces these indexes with `lower(name)` expression indexes, after checking existing data for case duplicates.

## DEV-08

**Client-declared file type trusted.** *Resolved (#15): `UploadedFileTypes` detects PDF, JPEG, PNG and WebP from the first bytes of the file. Expense attachments, purchase invoices, the product listing / import draft endpoints, the QR decoder and the AI reader all use it, reject anything else, and store and serve the detected type. The client-declared `Content-Type` and the filename no longer decide anything.*

- **Model:** INV-FILE-2 and INV-CAP-1: the type is detected from content and the detected type is stored.
- **Code:** `ExpenseService`, `InvoiceProductDocumentService`, `FiscalDataExtractionService` and `InvoiceImportDraftService` use `MultipartFile#getContentType()` or the filename. Magic-byte detection exists only in `AiInvoiceReaderService` (dead code, see DEV-15) and as a PDF check in `LocalTesseractInvoiceOcrService`.

## DEV-09

**Purchases are isolated.** *Resolved.*

- **Model:** a Purchase invoice can back the Expense that paid for it, and Purchase lines link to catalog Products (ASM-13).
- **Resolution:**
  - `invoice_product.product_id` links lines to catalog Products by name (V11, #69).
  - `expense.invoice_product_document_id` (nullable, unique, V12, #87) links an Expense to the invoice it was created from. The Expense's amount is the invoice total (INV-LED-17), an invoice backs at most one Expense (INV-LED-16), and an invoice used by an Expense can't be deleted (INV-PUR-7).
- **Still open:** one invoice can't be split across several Expenses (see ASM-13).

## DEV-10

**Reporting computed in the browser.** *Accepted. No issue.*

- **Model:** Reporting is a read model over the Ledger.
- **Code:** dashboard totals, savings and charts are computed in `static/js/chart/finance-charts.js` from the full `/api/expenses` and `/api/profits` lists. There are no aggregation endpoints.
- **Why accepted:** with ASM-01 (few users, modest volumes) this is simple and fast enough. Revisit if list endpoints become slow or pagination is added.

## DEV-11

**Layered packages instead of bounded contexts.**

- **Model:** six bounded contexts with explicit boundaries.
- **Code:** packages are `controller/`, `service/`, `entity/`, `dto/` and `repository/`, so all contexts are mixed together; only `invoice/` is context-shaped. `InvoiceProductListingService` (1,386 lines) and `LocalTesseractInvoiceOcrService` (586 lines) mix orchestration, external process calls, OCR strategy and parsing.
- **Impact:** boundaries are easy to cross by accident (for example `CategoryService` reaching into `ExpenseRepository` and `ProfitRepository`); the large classes are hard to test in isolation.
- **Fix direction:** move code gradually to `pt.finances.management.{identity,ledger,catalog,purchases,capture,reporting}`, each with its own `api` / `application` / `domain` / `infrastructure` subpackages. Split `InvoiceProductListingService` along the pipeline steps in [domain-model.md §5.5](domain-model.md#55-invoice-capture-stateless-process-model). Consider ArchUnit tests to keep the boundaries.

## DEV-12

**Unstructured invoice review record.** *Partly resolved (#59): `ExpenseService` accepts the record only if it is a JSON object of at most 16 KB (UTF-8) and answers 400 otherwise. Which fields it keeps (confirmed fields, decision, source) is still free-form: that schema is defined together with the capture page that will send it (#62).*

- **Model:** the invoice review record is a bounded, well-formed value object (INV-LED-15) and part of the Published Language between Capture and the Ledger.
- **Code:** `Expense.invoiceReviewMetadata` is `TEXT`. `ExpenseService.normalizeReviewMetadata` only trims it. Any string of any size is accepted from the client and returned to the UI.
- **Fix direction:** define a small JSON schema (or typed DTO) for what is kept, cap the size (for example 16 KB), validate on write and keep only what's needed for audit and search.

## DEV-13

**Inconsistent capture limits.**

- **Model:** one documented set of limits per source document (INV-CAP-1).
- **Code:**
  - Raw OCR (`/api/ai/invoice-reader`): `invoice.ocr.raw-max-file-size-bytes`, 10 MB by default, configurable.
  - Product listing, import draft and full processing (`/api/invoices/*`): `InvoiceProductListingService.MAX_UPLOAD_BYTES` = 20 MB, hard-coded.
  - Attachments and Purchase invoices: 20 MB, hard-coded in each service.
- **Fix direction:** one `@ConfigurationProperties` class for upload limits, used by every upload path. Document the values in the README.

## DEV-14

**Local LLM stub.** Tracked in **#18**.

- **Model:** INV-CAP-11: the LLM proposes typed field values, which are validated and merged as candidates.
- **Code:** `LocalOpenAiCompatibleInvoiceExtractionClient` calls the endpoint and checks there is content, but always returns `Optional.empty()`.

## DEV-15

**Misleading `AUTO_IMPORT`; dead OpenAI path.** Tracked in **#26**.

- **Model:** Capture is advisory and never imports (INV-CAP-12). There is one capture path.
- **Code:** `AutomationDecision.AUTO_IMPORT` is only shown as a badge in `ai-invoice-reader.js`; nothing imports automatically. `AiInvoiceReaderService`, `InvoiceAnalyzer`, `OpenAiInvoiceAnalyzer` and the `openai.*` properties are no longer used by any controller.
- **Fix direction:** rename the decision to something like `READY_TO_CONFIRM` (or document clearly that it is advisory), and remove or rewire the OpenAI classes once #25 decides their future.

## DEV-16

**Files stored in aggregate rows.** Tracked in **#16**.

- **Model:** `StoredFile` is a value object. Where the bytes live is an infrastructure decision.
- **Code:** `BYTEA` columns in `expense_invoice_attachment.data` and `invoice_product_document.data`. JPA `@Basic(fetch = LAZY)` on `byte[]` is not reliably lazy without bytecode enhancement, so reading a Purchase invoice list may load file bytes.
- **Fix direction:** see #16. If the files stay in the database, move them to a separate `stored_file` table referenced by id, so aggregates load without the bytes.

## DEV-17

**Code names differ from the ubiquitous language.**

| Ubiquitous language | Code today | Where it shows |
| --- | --- | --- |
| Income | `Profit`, `profit` table, `/api/profits`, `ProfitService` | API, database, JS |
| Purchase invoice / Purchase line | `InvoiceProductDocument` / `InvoiceProduct`, `/api/invoice-products` | API, database, UI route |
| Category | `FinanceCategory` | Java only |
| Unit | `FinanceUnit` | Java only |

- **Impact:** translation is needed every time someone reads the code against the docs or the UI ("Rendimentos" is shown in the UI, but `Profit` is in the code).
- **Fix direction:** rename the Java classes first (cheap, internal). Rename API paths and tables only with a versioned API and a Flyway rename migration, or keep them and document the mapping (this file does that already).

## DEV-18

**Capture → Expense flow not wired in the UI.**

- **Model:** the core use case is *capture an invoice and record it as an Expense with little typing* ([domain-model.md §8.1](domain-model.md#81-capture-an-invoice-into-an-expense)). The draft, with what the User confirmed, becomes the Expense, its invoice review record and its attachment.
- **Code:** the API pieces exist: `POST /api/invoices/process` returns the draft; `POST /api/expenses` accepts `invoiceReviewMetadata` (covered by `ExpenseProfitApiIntegrationTests`); `POST /api/expenses/{id}/invoice-attachment` stores the file. But no screen uploads an attachment (`finance-records.js` only downloads one), and `ai-invoice-reader.js` only calls `/api/invoices/process` and renders the result. No UI code sends `invoiceReviewMetadata`; `finance-records.js` only reads it for search. The Purchases screen does reuse capture (`/api/invoices/import-draft`), but only for product lines.
- **Impact:** the main value of Invoice Capture (less typing) doesn't reach the Ledger yet. Captured invoices aren't linked to Expenses, and duplicate detection (#17) only covers saved purchase invoices (same file or ATCUD), not the capture page.
- **Fix direction:** add a "Create expense from this invoice" action on the capture page that pre-fills the Expense form (amount = total, date = invoice date, description = merchant), requires an EXPENSE category, sends a bounded review record (see DEV-12) and uploads the source file as the attachment.

## DEV-19

**The Account is its owner's User.**

- **Model:** an `Account` is the shared space that owns the financial data; Users are its Members ([domain-model.md §5.1](domain-model.md#51-identity--access)).
- **Code:** there is no `account` table. `users.account_owner_id` is `NULL` for an account owner and points to the owner for a Member who joined with an invite. Every aggregate keeps its `user_id` column, which now means *the account owner's id*; `CurrentUserService.getAccountOwner()` returns that User for whoever is signed in, and every repository query stays scoped by it (#94).
- **Impact:** small. The owner can't leave or hand the Account over to someone else without rewriting every `user_id`, and the column name `user_id` reads like "who created this" (that is `created_by_user_id` on Transactions, and the actor in the change history).
- **Fix direction:** if ownership ever needs to move, introduce an `account` table, add `account_id` next to `user_id`, backfill it from the owner and switch the repositories over in one migration.
