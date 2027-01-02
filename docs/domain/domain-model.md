# Domain Model

This is the DDD model of FinancesDebian. Business rules are referenced by ID (`INV-…`) and defined in [invariants.md](invariants.md); assumptions (`ASM-…`) are in [assumptions.md](assumptions.md); known gaps between this model and the code (`DEV-…`) are in [deviations.md](deviations.md).

## 1. Domain vision

> A private, self-hosted ledger where a person records what they earn and spend, and where invoices, including scanned Portuguese receipts, can be turned into accurate records with as little typing as possible, without the data leaving their own server.

Two things make the product worth having:

1. **A trustworthy personal ledger**: correct amounts, sensible categories, private per account. An account can be shared by a couple, each with their own login (#94).
2. **Low-effort, trustworthy invoice capture**: extracting invoice data locally and validating it so the User only checks what is uncertain.

## 2. Subdomains

| Subdomain | Type | Why |
| --- | --- | --- |
| Personal ledger (expenses, income, categories) | **Core** | It is the product. Its rules (categorisation, ownership, amounts) define correctness. |
| Invoice capture (OCR, fiscal QR, parsing, validation) | **Core** | The differentiator, and where most of the complexity and investment is (about 13,300 of the 17,100 lines of main Java code, ≈ 78 %). |
| Purchases (itemised purchase invoices) | Supporting | Adds detail (what was bought) on top of the ledger. Needed, but not unique. |
| Catalog (products, units) | Supporting | Reference data that makes purchases and future price tracking consistent. |
| Reporting (dashboard totals, charts, savings) | Supporting | Read-only views over the ledger. |
| Identity and access | Generic | Registration, login, tokens. Could be replaced by an off-the-shelf solution (see #9). |

## 3. Bounded contexts

| Context | Responsibility | Aggregates | Code today |
| --- | --- | --- | --- |
| **Identity & Access** | Accounts and their Members, invites, credentials, authentication, the identity of the current caller and of their Account | `User`, `Invite` | `entity/User`, `entity/AccountInvite`, `security/*`, `AuthenticationService`, `AccountService`, `CurrentUserService` |
| **Change history** | An append-only log of who changed what in an Account, and when | `ChangeLogEntry` | `entity/ChangeLogEntry`, `ChangeHistoryService` |
| **Ledger** | Recording and classifying money in and out | `Category`, `Expense`, `Income` | `entity/Expense`, `entity/Profit`, `entity/FinanceCategory`, `entity/ExpenseInvoiceAttachment`, `ExpenseService`, `ProfitService`, `CategoryService` |
| **Catalog** | Products and units of measure a User buys | `Product`, `Unit` | `entity/Product`, `entity/FinanceUnit`, `ProductService`, `UnitService` |
| **Purchases** | Itemised records of what was bought on an invoice | `PurchaseInvoice` | `entity/InvoiceProductDocument`, `entity/InvoiceProduct`, `InvoiceProductDocumentService` |
| **Invoice Capture** | Turning a source document into a validated invoice draft; stateless | none persisted (process model, see §5.5) | `invoice/**`, `service/ocr/*`, `InvoiceProductListingService`, `InvoiceImportDraftService` |
| **Reporting** | Totals, savings and charts for a period | none (read model) | `static/js/chart/*`, `finance-records.js` (computed in the browser) |

All contexts live in **one deployable** (a modular monolith, see the [C4 container view](../c4/README.md#level-2--containers)). The boundaries are logical. Today the Java packages are organised by technical layer (`controller/`, `service/`, `entity/`) rather than by context ([DEV-11](deviations.md#dev-11)).

## 4. Context map

Diagram: [diagrams/context-map.puml](diagrams/context-map.puml)

| Upstream → Downstream | Relationship | What crosses the boundary |
| --- | --- | --- |
| Identity & Access → every other context | **Open Host Service**; downstream contexts are **Conformist** | `OwnerId` (the id of the signed-in User's **Account**, i.e. its owner) and `ActorId` (the signed-in User), both obtained only from the access token through `CurrentUserService`, never from a request body (INV-OWN-2) |
| Ledger, Catalog, Purchases, Identity & Access → Change history | **Customer / Supplier** | Each application service reports what it created, changed or deleted (type, id, label, values before and after); Change history stamps the actor and the time (INV-HIS-1) |
| Ledger → Catalog | **Customer / Supplier** | A Product references a `CategoryId` that must be an EXPENSE category of the same owner (INV-CAT-5). The Ledger must not delete a Category a Product uses (INV-LED-8). |
| Catalog → Purchases | **Conformist** | A Purchase line takes a **snapshot of the unit name** from the owner's Units (INV-PUR-4). Later renames or deletes of a Unit do not change past lines. |
| Invoice Capture → Ledger | **Published Language** + **Anti-Corruption Layer** on the Ledger side | Capture publishes an `InvoiceDraft` / import-draft JSON. The UI (an application-level translator) turns it into a `CreateExpense` command after the User confirms. The Ledger never imports Capture's types. |
| Invoice Capture → Purchases | **Published Language** | Draft line items become Purchase lines only after the User confirms them in the Purchases screen. |
| External OCR and AI tools → Invoice Capture | **Anti-Corruption Layer** in Capture | Tesseract TSV, `pdftotext` text, ZXing QR text and LLM JSON are translated into Capture's own model (`OcrAttempt`, `FiscalData`, `FieldValue<T>`) and never leak out. |
| Ledger → Reporting | **Conformist** (read model) | Reporting reads Transaction lists and Category paths and computes totals; it never writes. |

**Shared kernel (small and stable):** `OwnerId`, `Money` (target, see [DEV-05](deviations.md#dev-05)) and `StoredFile` (an uploaded file's metadata and content, used by Expense attachments and Purchase invoices).

## 5. Aggregates by context

Notation: **(R)** aggregate root · **(E)** entity inside the aggregate · **(VO)** value object · `→ XId` reference to another aggregate by identity only.

Diagram of everything below: [diagrams/domain-model.puml](diagrams/domain-model.puml)

### 5.1 Identity & Access

**User (R)**

| Element | Kind | Notes |
| --- | --- | --- |
| `UserId` | VO (identity) | Database identity |
| `Email` | VO | Trimmed and lowercased; unique across the system (INV-ID-1) |
| `PasswordHash` | VO | Delegating encoder, bcrypt by default; the raw password is never stored (INV-ID-2) |
| `DisplayName` | VO | 1–255 characters (INV-ID-4) |
| `Role` | VO | Always `ROLE_USER`; can't be set by the client (INV-ID-3) |
| `→ accountOwner: UserId?` | reference | Absent for an account owner; set for a Member who joined with an Invite (INV-ACC-1, #94) |
| `ThemePreference` | VO | `SYSTEM` (default), `LIGHT` or `DARK`; a display setting of this User, not of the Account: each Member has their own and only they change it (INV-ID-6, #105) |
| `createdAt`, `updatedAt` | attributes | Set by the aggregate |

**Account** (shared space): not stored on its own; it is identified by its owner User ([DEV-19](deviations.md#dev-19)). Its Members are the owner and the Users whose `accountOwner` is the owner. Every Member sees and changes all of the Account's data: Transactions, Categories, Products, Units, Vendors and Purchase invoices. Nothing is private to one Member.

**Invite (R)** (code: `AccountInvite`)

| Element | Kind | Notes |
| --- | --- | --- |
| `InviteId` | VO (identity) | |
| `→ OwnerId` | reference | The Account the invitee joins |
| `TokenHash` | VO | SHA-256 of a random 256-bit token; the token is shown once (INV-ACC-4) |
| `createdAt`, `expiresAt` | attributes | Expires 7 days after creation |
| `usedAt`, `→ usedBy: UserId?` | attributes | Set when someone registers with it; it can't be used again (INV-ACC-3) |
| `revokedAt` | attribute | Set when the owner revokes it |

Behaviour: `create(owner)` (owner only, INV-ACC-2), `revoke()`, `accept(newUser)` during registration.

Domain services: `PasswordPolicy` (8–128 characters), `TokenIssuer` (JWT). Repositories: `UserRepository`, `AccountInviteRepository`.

### 5.2 Ledger

**Category (R)**

| Element | Kind | Notes |
| --- | --- | --- |
| `CategoryId` | VO (identity) | |
| `→ OwnerId` | reference | |
| `CategoryName` | VO | Trimmed, 1–100 characters (INV-LED-1) |
| `CategoryType` | VO (enum) | `EXPENSE` or `INCOME`; immutable (INV-LED-5) |
| `→ parent: CategoryId?` | reference | Optional; only a root category can be a parent (INV-LED-3); same type as the child (INV-LED-4); immutable (INV-LED-5) |
| `excludedFromCharts` | VO (flag) | Default false. When set, the Category's Transactions, and those of its subcategories, are left out of the dashboard charts but still count in the totals and the savings balance (for example a balance adjustment) |

Behaviour: `create(owner, name, type, parent?, excludedFromCharts?)`, `rename(name)`, `setExcludedFromCharts(flag)`, `delete()`, which is only allowed when no subcategories, transactions or products use it (INV-LED-6, INV-LED-7, INV-LED-8).

Why a separate aggregate: Categories change on their own lifecycle and are referenced by many Transactions and Products. Putting them inside a Transaction would duplicate them.

**Expense (R)**

| Element | Kind | Notes |
| --- | --- | --- |
| `ExpenseId` | VO (identity) | |
| `→ OwnerId` | reference | |
| `Money amount` | VO | Greater than 0, EUR, scale 2 (INV-LED-9) |
| `TransactionDate` | VO | Calendar date, required (INV-LED-10) |
| `→ CategoryId` | reference | Required for a plain Expense (EXPENSE type, same owner, INV-LED-11); **absent** for an Expense created from a Purchase invoice, whose items carry the categories (INV-LED-18) |
| `Description` | VO | Optional, trimmed, up to 255 characters, empty means none (INV-LED-12) |
| `→ person: UserId` | reference | A Member of the Account; defaults to the Member who records it (INV-LED-20, #94) |
| `→ createdBy: UserId`, `createdAt` | attributes | Who recorded it and when; set by the server (INV-LED-21). Records from before #94 have their owner as creator and no time |
| `→ updatedBy: UserId?`, `updatedAt?` | attributes | Who last changed it and when; empty until the first change (INV-LED-21) |
| `InvoiceReviewRecord` | VO | Optional; what the User confirmed from Invoice Capture (INV-LED-15) |
| `InvoiceAttachment` | E | 0..1 (INV-LED-13); wraps a `StoredFile` (INV-FILE-1, INV-FILE-2); deleted with the Expense (INV-LED-14) |
| `ClientRequestId` | VO | Optional UUID the client made for the create; unique per owner, so a retried create returns this Expense (INV-LED-23, #101) |

Behaviour: `record(..., person)`, `correct(amount, date, category, description, person?)`, `attachInvoice(file)` (replaces any existing attachment), `delete()`.

**Income (R)**: the same as Expense (including Person, created/edited by and `ClientRequestId`) but without `InvoiceAttachment` and `InvoiceReviewRecord`; its category must be of type INCOME (INV-LED-11).

> Expense and Income are separate aggregates on purpose: different rules apply (only Expenses carry invoices) and the UI treats them separately. A shared `Transaction` abstraction is a modelling concept, not a required class.

Repositories: `CategoryRepository`, `ExpenseRepository`, `IncomeRepository` (code: `ProfitRepository`).

Domain services:

- `CategoryUsagePolicy`: answers "is this Category in use?" across Expenses, Incomes and Products (INV-LED-7, INV-LED-8).
- `TransactionCategoryResolver`: checks that a CategoryId belongs to the owner and matches the Transaction type (INV-LED-11).

### 5.3 Catalog

**Unit (R)**

| Element | Kind | Notes |
| --- | --- | --- |
| `UnitId` | VO (identity) | |
| `→ OwnerId` | reference | |
| `UnitName` | VO | Trimmed, lowercased, 1–50 characters, unique per owner (INV-CAT-1, INV-CAT-2) |

Every User starts with the default units `un.`, `kg` and `g` (INV-CAT-3). They are created once, when the User registers (#53), and after that they can be renamed or deleted like any other unit: listing the units never creates or restores any. Users who existed before registration created them get any missing default once, from a database migration.

**Product (R)**

| Element | Kind | Notes |
| --- | --- | --- |
| `ProductId` | VO (identity) | |
| `→ OwnerId` | reference | |
| `ProductName` | VO | Trimmed, 1–255 characters, unique per owner ignoring case (INV-CAT-4) |
| `→ CategoryId` | reference | Required; EXPENSE category of the same owner (INV-CAT-5) |
| `→ UnitId` | reference | Required; a Unit of the same owner (INV-CAT-6) |
| `UnitPrice defaultUnitPrice` | VO | Optional, greater than 0, scale 4 (INV-CAT-7) |
| `Notes` | VO | Optional, up to 255 characters |

A Unit can't be deleted while a Product uses it (INV-CAT-8).

### 5.4 Purchases

**PurchaseInvoice (R)** (code: `InvoiceProductDocument`)

| Element | Kind | Notes |
| --- | --- | --- |
| `PurchaseInvoiceId` | VO (identity) | |
| `→ OwnerId` | reference | |
| `StoredFile source` | VO | Required; at most 20 MB; PDF/JPEG/PNG/WebP verified by content (INV-FILE-1, INV-FILE-2) |
| `PurchaseLine[1..*]` | E | At least one (INV-PUR-1); numbered 1..n with no gaps (INV-PUR-2) |
| `FileFingerprint` | VO | SHA-256 of the source file; unique per owner, so the same file isn't saved twice (INV-PUR-8, #17) |
| `Atcud` | VO | Optional; the invoice's unique document code (`<validation code>-<number>`), unique per owner (INV-PUR-9, #17) |
| `invoiceTotal` | Money | Optional; the total printed on the invoice. The lines add up to it unless a difference was confirmed with a note, which is kept (INV-PUR-10, #110) |
| `vatTotal` | Money | Optional; the VAT printed on the invoice, at least 0 and at most the invoice total (INV-PUR-12, #117) |

**PurchaseLine (E)**: `name` (1–255 characters), `Quantity` (> 0, scale 4), `UnitName` snapshot (must exist among the owner's Units at the time of saving, INV-PUR-4), `UnitPrice` (> 0, scale 4), `lineTotal` (= round(quantity × unitPrice, 2, HALF_UP), INV-PUR-3), `notes` (up to 255 characters).

> A Purchase invoice does **not** create or change ledger money by itself. To put the purchase in the Ledger, the User creates an Expense **from** the invoice: the Expense references it, its amount is the invoice total, and the Expense shows the invoice lines (ASM-13, INV-LED-16, INV-LED-17, #87) and opens the invoice's stored file (#104). An invoice used by an Expense can't be deleted (INV-PUR-7). That Expense has no Category of its own: each line is classified by its catalog Product's Category, so every line must be linked to a Product before the Expense is created (INV-LED-18, INV-LED-19, #88). Filtering Expenses by a Category shows only the matching items of such an Expense and their subtotal. Lists show all of its Categories, largest subtotal first, wrapped onto several lines (#93).

### 5.5 Invoice Capture (stateless process model)

Invoice Capture persists nothing. Each request is a **process**: `SourceDocument → ExtractedText → Evidence → InvoiceDraft → ValidationSummary → AutomationDecision`. Its building blocks are value objects and domain services. Diagram: [diagrams/invoice-capture-model.puml](diagrams/invoice-capture-model.puml)

| Building block | Kind | Code |
| --- | --- | --- |
| `SourceDocument` | VO | `MultipartFile` + detected type (INV-CAP-1) |
| `ExtractedText` (method: embedded text / OCR) | VO | `textExtractionMethod`, `rawText` |
| `OcrAttempt` (strategy, PSM, quality score) | VO | `invoice/ocr/OcrAttempt`, `OcrAttemptSummary` |
| `FiscalQrData` (issuer NIF, customer NIF, ATCUD, totals) | VO | `FiscalData`, `FiscalExtractionResult` |
| `MerchantIdentity` (name, NIF, confidence, basis) | VO | `MerchantIdentity` |
| `FieldValue<T>` (value, confidence, source, warnings) | VO | `FieldValue` |
| `InvoiceDraft` (header fields + `DraftLineItem[]`) | VO | `InvoiceDraft`, `InvoiceDraftLineItem` |
| `ValidationIssue` (severity, code, field, message) | VO | `InvoiceValidationIssue` |
| `ValidationSummary` (decision, issues, passed checks, reasons) | VO | `InvoiceValidationSummary` |
| `AutomationDecision` | VO (enum) | `AUTO_IMPORT`, `IMPORT_DRAFT`, `MANUAL_REVIEW` |

Domain services (the pipeline):

1. `TextExtractionService`: embedded text first, OCR otherwise (INV-CAP-3); `LocalTesseractInvoiceOcrService`, `InvoiceProductListingService`.
2. `OcrStrategySelector`: runs several OCR attempts and keeps the best (INV-CAP-4); `OcrAttemptScorer`, `OcrImagePreprocessor`, `SemanticOcrRegionPlanner`.
3. `FiscalQrDecoder`: `FiscalDataExtractionService` (ZXing).
4. `InvoiceParser`: header fields, line items, Portuguese numbers and dates; `invoice/parser/*`.
5. `MerchantRecognition`: `MerchantRecognitionService`.
6. `LlmFieldProposer` (optional, never authoritative; INV-CAP-11): `LocalOpenAiCompatibleInvoiceExtractionClient`.
7. `DraftValidator`: required fields, NIF, source conflicts, reconciliation, decision (INV-CAP-5 … INV-CAP-10); `InvoiceValidationService`, `ReconciliationService`.
8. `ImportDraftTranslator`: shapes a draft for the Ledger (Expense) or Purchases (lines); `InvoiceImportDraftService`, `InvoiceDraftMapper`.

### 5.6 Reporting (read model)

There is no aggregate. Views:

- **Period totals**: Σ Income, Σ Expenses and Savings (= Income − Expenses) for a period.
- **Overview chart**: stacked income vs expense by day, month or year, filtered by year and month. The filters apply as soon as one changes (#91).
- **Monthly charts**: income and expenses per month.
- **Left out of the charts**: Transactions whose Category (or its parent) is marked `excludedFromCharts` are not drawn in the overview, savings-per-month or monthly charts, but they still count in the period totals and in the savings total, so the balance stays right.
- **Drill-down**: clicking a bar of the overview or monthly charts opens the Expenses or Incomes behind it, filtered to that bar's period (narrowed by the chart's own filters) (#92).
- **Per person**: a Person filter (everyone, or one Member) narrows the period totals, every chart, the savings and the transactions table on the dashboard, and the Expenses and Incomes lists, to the Transactions of that Person (#94).
- **Per-person breakdown**: for an Account with two or more Members, each Member's Σ Income, share of the Account's income, Σ Expenses and balance (= Income − Expenses), and the Account's total. It covers every Transaction and ignores the Person filter, so the Members can always be compared (#119).

### 5.7 Change history

**ChangeLogEntry (R)**: `→ OwnerId` (the Account), `→ actor: UserId` (the Member who made the change), `occurredAt`, `action` (`CREATED`, `UPDATED`, `DELETED`), `entityType` (`EXPENSE`, `INCOME`, `CATEGORY`, `PRODUCT`, `VENDOR`, `UNIT`, `PURCHASE_INVOICE`, `INVITE`, `MEMBER`), `entityId`, `entityLabel` (a readable name kept for when the record is gone) and `changes` (a list of field, value before, value after; values are display text).

It is written by the application service that makes the change, in the same transaction (INV-HIS-1). The table has no foreign keys, so an entry outlives the record it describes. An update that changes nothing writes nothing, and an update lists only what changed (INV-HIS-2). Entries are never changed or deleted (INV-HIS-3). The History page lists them newest first and filters by Member and by kind of record.

Today these are computed in the browser from the full Transaction lists ([DEV-10](deviations.md#dev-10)). That is acceptable while ASM-01 (few users, modest volumes) holds.

## 6. Domain events

No domain events are implemented today. Cross-aggregate effects happen synchronously inside application services. The events below are the model's vocabulary for those effects. They are worth introducing (as in-process Spring events) when a second consumer appears:

| Event | Raised by | Consumers (future) |
| --- | --- | --- |
| `UserRegistered` | User | Catalog: create default units (INV-CAT-3) |
| `CategoryRenamed` | Category | Reporting caches |
| `ExpenseRecorded` / `ExpenseCorrected` / `ExpenseDeleted` | Expense | Reporting; future budgets |
| `IncomeRecorded` / `IncomeCorrected` / `IncomeDeleted` | Income | Reporting |
| `InvoiceAttached` | Expense | Duplicate-invoice detection (#17) |
| `PurchaseInvoiceSaved` | PurchaseInvoice | Future price history per Product |
| `InvoiceCaptured` | Invoice Capture | Audit and metrics for the benchmark (#22) |

## 7. Application services (use cases)

Application services orchestrate; aggregates decide. The table maps use cases to today's classes.

| Use case | Application service today | Aggregates touched |
| --- | --- | --- |
| Register (optionally with an Invite), log in, who am I | `AuthenticationService` | User, Invite |
| List Members; create, list and revoke Invites | `AccountService` | User, Invite |
| Read the change history | `ChangeHistoryService` | ChangeLogEntry |
| Record / correct / delete an Expense | `ExpenseService` | Expense (reads Category) |
| Attach / download an invoice on an Expense | `ExpenseService` | Expense |
| Record / correct / delete an Income | `ProfitService` | Income (reads Category) |
| Create / rename / delete a Category | `CategoryService` | Category (reads Expense, Income; should also read Product) |
| Manage Units | `UnitService` | Unit |
| Manage Products | `ProductService` | Product (reads Category, Unit) |
| Save / download / delete a Purchase invoice | `InvoiceProductDocumentService` | PurchaseInvoice (reads Units) |
| Capture an invoice (full pipeline) | `InvoiceProcessingService` | none (stateless) |
| Product-listing extraction / import draft / raw OCR | `InvoiceProductListingService`, `InvoiceImportDraftService`, `InvoiceOcrService` | none (stateless) |

**Transaction rule:** one aggregate is changed per database transaction, plus the change-history entry that records the change (INV-HIS-1). Registering with an Invite also marks the Invite used, in the same transaction. A Category rename changes only the Category, because Transactions reference it by id (#52).

## 8. Key cross-context flows

### 8.1 Capture an invoice into an Expense

> ⚠️ **Target flow.** The REST API supports every step below, but today the invoice capture page stops after step 2. It shows the draft and there is no "create Expense from this draft" action, so the User re-types the Expense on the Expenses page and `invoiceReviewMetadata` is never filled by the UI ([DEV-18](deviations.md#dev-18)).

1. The User uploads a file on the invoice capture page; `POST /api/invoices/process` returns an `InvoiceProcessingResult` (draft, validation, decision, evidence).
2. The UI shows the draft and highlights issues. `MANUAL_REVIEW` means every field must be checked; `IMPORT_DRAFT` means only the flagged fields; `AUTO_IMPORT` means nothing is flagged, but the User still confirms (INV-CAP-12).
3. The User picks an EXPENSE Category and confirms. The UI sends `POST /api/expenses` with amount, date, categoryId, description and the invoice review record.
4. Optionally the UI uploads the same file with `POST /api/expenses/{id}/invoice-attachment`.

### 8.2 Capture an invoice into a Purchase invoice

1. `POST /api/invoices/import-draft` returns draft lines.
2. The User edits the lines; each unit must be one of their Units.
3. `POST /api/invoice-products` saves the file and the confirmed lines as one PurchaseInvoice.

### 8.3 Rename a Category

1. `PUT /api/categories/{id}`: the name is validated and must stay unique among its siblings (INV-LED-1, INV-LED-2). Type and parent can't change (INV-LED-5).
2. Nothing else changes, because Transactions reference the Category by id (#52).
