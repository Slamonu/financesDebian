# Assumptions

These are the things the domain model takes for granted. Each one says **what would have to change** if it stops being true, so the model can be revisited deliberately instead of eroding silently.

Status: **Confirmed** = stated by the product owner or visibly designed into the code · **Inferred** = derived from the code and data, to be confirmed.

## Scope and users

| ID | Assumption | Status | If it stops being true |
| --- | --- | --- | --- |
| **ASM-01** | Only a handful of Users (a person or a household); each has at most tens of thousands of Transactions. | Inferred (self-hosted personal app) | Move Reporting to server-side aggregation and pagination ([DEV-10](deviations.md#dev-10)); add indexes; reconsider storing files in the database ([DEV-16](deviations.md#dev-16), #16). |
| **ASM-02** | Data is strictly private per User. There is **no sharing**: no household ledger, shared categories or accountant access. | Confirmed (INV-OWN-1 across the code) | Introduce a `Ledger`/`Household` aggregate that owns the data, with Users as members and roles; ownership checks change from `userId` to membership. |
| **ASM-03** | There is one role (`ROLE_USER`) and no administrator UI. Operations are done on the server shell. | Confirmed | Add a role model and admin use cases; review INV-ID-3. |
| **ASM-04** | Users register themselves; registration is open on the deployed instance. | Inferred (`/api/auth/register` is public) | If the instance is exposed to the internet, close or invite-gate registration (related: #13 rate limiting). |

## Money and time

| ID | Assumption | Status | If it stops being true |
| --- | --- | --- | --- |
| **ASM-05** | **All money is EUR**, with 2 decimal places for Transactions and 4 decimal places for unit prices and quantities. | Inferred (no currency column; Portuguese invoices) | Introduce a `Money` value object with currency ([DEV-05](deviations.md#dev-05)), store the currency per Transaction, and define conversion rules for Reporting. |
| **ASM-06** | A Transaction happens on a **calendar date** in the User's local time (Europe/Lisbon). Time of day and time zone don't matter. | Inferred (`LocalDate`) | Store an instant plus a time zone; Reporting groups by local date. |
| **ASM-07** | The model only knows two directions, Expense (out) and Income (in). There are no accounts/wallets, transfers between accounts, budgets, recurring transactions or debts. | Inferred | New aggregates: `Account`, `Transfer` (two linked entries), `Budget`, `RecurringRule`. Savings would then be computed per Account. |
| **ASM-08** | Future-dated and very old Transactions are allowed (planning, back-filling). | Inferred (no date range rule) | Add a date-range invariant to Expense/Income. |
| **ASM-09** | An Expense amount is the **total paid**, VAT included. VAT is not tracked separately in the Ledger. | Inferred | Add VAT breakdown to Expense (it already exists in the capture draft), for example to support IRS e-Fatura deductions. |

## Categories, catalog and purchases

| ID | Assumption | Status | If it stops being true |
| --- | --- | --- | --- |
| **ASM-10** | Categories are personal and user-defined. There is no global or system taxonomy and no seed set (except the demo user's H2 data). | Confirmed | Add system categories plus per-user overrides, or seed categories on `UserRegistered`. |
| **ASM-11** | Two levels of categories (root and subcategory) are enough. | Confirmed (INV-LED-3) | Allow deeper trees, which needs cycle prevention and path computation. |
| **ASM-12** | The default units `un.`, `kg` and `g` fit typical Portuguese grocery receipts; others are added by hand. | Confirmed (`DEFAULT_UNITS`) | Change the default list, or seed per locale. |
| **ASM-13** | A Purchase invoice records **what** was bought; the Ledger records the money. An Expense can be created **from** a Purchase invoice: it then references that invoice, its amount is the invoice total, and it shows the invoice lines. An invoice backs **at most one** Expense, and plain Expenses (no invoice) remain normal. Purchase lines link to catalog Products by name (#69). Such an Expense has **no Category** of its own: its items take the Category of their catalog Product, so every line must be linked to a Product first (#88). | Confirmed (2026-12-03, #87, #88; INV-LED-16 to INV-LED-19, INV-PUR-7) | Split one invoice across several Expenses (e.g. groceries and household items paid together), which needs per-line allocation. |
| **ASM-14** | A Purchase line's unit is a **snapshot** of a unit name, so history is not rewritten when Units change. | Confirmed (INV-PUR-4) | Store `UnitId` plus the snapshot name if unit-level analytics become necessary. |

## Invoices and capture

| ID | Assumption | Status | If it stops being true |
| --- | --- | --- | --- |
| **ASM-15** | Most invoices are **Portuguese** (pt-PT): NIF/NIPC, ATCUD and the AT fiscal QR code, with euro amounts using comma decimals. Other European formats are best-effort. | Confirmed (project brief; `invoice.extraction.document-language=pt-PT`) | Add per-country identifier validators (VAT IDs), locale-aware parsing and merchant templates; extend the benchmark dataset (#21). |
| **ASM-16** | Many sources are **scanned receipts** (photos or scanner PDFs), so OCR quality, not parsing, is the main accuracy limit. | Confirmed (`invoices/` holds about 190 scanned PDFs) | If most invoices become digital PDFs, OCR investment can drop; embedded-text extraction already covers them (INV-CAP-3). |
| **ASM-17** | Every captured invoice is reviewed by a human before it affects data. Automation only reduces how much needs checking. | Confirmed (INV-CAP-12) | True auto-import would need an audit trail, an undo action, duplicate detection (#17 covers purchase invoices; the capture page doesn't check yet) and a much higher accuracy bar (#22). |
| **ASM-18** | Uploaded files may be malicious even though Users upload their own invoices (crafted PDFs, prompt injection in text). | Confirmed (project security requirements) | Not expected to change. |
| **ASM-19** | An invoice file is kept as proof together with its Expense or Purchase invoice for as long as the record exists. No separate retention policy applies. | Inferred | Add retention and archival rules; possibly external file storage (#16). |
| **ASM-20** | Capture runs **on the same server** as the application, with local tools (Tesseract, Poppler) and, optionally, a self-hosted LLM. No invoice data leaves the server unless the optional OpenAI path is deliberately enabled. | Confirmed (project goal: privacy, low cost) | If processing moves to a separate host or GPU box, Capture becomes its own container with an asynchronous API (job queue). |

## Environment and operations

| ID | Assumption | Status | If it stops being true |
| --- | --- | --- | --- |
| **ASM-21** | A single application instance runs on one self-hosted Debian server, bound to `127.0.0.1` behind a reverse proxy that terminates TLS. | Partly confirmed (`server.address=127.0.0.1`); the reverse proxy is **not in the repository** | Horizontal scaling would need shared file storage and attention to the per-instance caches and temp files used by OCR. |
| **ASM-22** | PostgreSQL runs on the same server; Flyway owns the schema in production. | Confirmed (`application-prod.properties`) | — |
| **ASM-23** | Browser clients are trusted personal devices. The PWA caches API GET responses (network-first) for offline use. | Inferred (`sw.js`) | On shared devices, cached financial data must be cleared on logout (a `CLEAR_API_CACHE` message exists) and should be reviewed together with #12. |
| **ASM-24** | Losing up to 24 hours of data is acceptable. Backups are the operator's responsibility. | **Unconfirmed**, needs a decision | Defines the backup frequency for #19. |

## Assumptions that need your decision

The following are marked *Inferred* or *Unconfirmed* but have a real impact. Confirm or correct them:

1. **ASM-04**: should registration stay open on the deployed instance?
2. **ASM-05**: EUR only, permanently?
3. **ASM-24**: what is the acceptable data loss (RPO)?
