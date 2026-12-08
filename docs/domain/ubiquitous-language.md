# Ubiquitous Language

These are the terms to use in code, UI, issues and conversation. Where the code uses a different name today, the **Code name** column says so. Name mismatches are listed in [deviations.md](deviations.md).

PT = the Portuguese UI label (`messages_pt.properties`).

## Identity and Access

| Term | Definition | Code name | PT |
| --- | --- | --- | --- |
| **User** | A person with their own login (email and password). Belongs to exactly one Account. | `User` (table `users`) | Utilizador |
| **Account** | The shared space that holds financial data. Everyone in it sees and edits all of it; nobody outside sees any of it. Every User starts with an Account of their own and can join another one only by registering with an Invite (#94). | the owner's `User` (no table of its own, [DEV-19](deviations.md#dev-19)) | Conta |
| **Theme** | How the pages look: System (follow the phone or PC), Light or Dark. A setting of each User, not of the Account (#105). | `User.themePreference` | Tema |
| **Account owner** | The User who created the Account; the only one who can invite people. Its id identifies the Account. | `User.accountOwner == null` | Titular da conta |
| **Member** | A User of an Account: the account owner or someone who joined with an Invite. | `User.accountOwner` | Membro |
| **Owner** | The Account a record belongs to (stored as the account owner's id). Every aggregate in every context except Invoice Capture has exactly one owner. | `user` / `user_id` | — |
| **Invite** | A one-time link the account owner creates so that someone can register into the Account. Works once, expires after 7 days, can be revoked. Only a hash of its token is stored. | `AccountInvite` | Convite |
| **Change history** | The log of who created, edited or deleted what in an Account, and when, with the old and new values. Append-only. | `ChangeLogEntry` (table `change_log`) | Histórico |
| **Credentials** | Email plus password. The password is only ever stored as a hash. | `email`, `password` | — |
| **Access token** | Short-lived signed token (JWT, HS256) proving who the caller is. Default lifetime 1 hour. | `JwtService` | — |
| **Role** | Authorisation level. Only `ROLE_USER` exists. | `role` | — |

## Ledger

| Term | Definition | Code name | PT |
| --- | --- | --- | --- |
| **Ledger** | A User's record of money coming in and going out. | — | Carteira |
| **Transaction** | One money movement on a date: either an Expense or an Income. Never both, never zero. | — (no common type) | — |
| **Expense** | Money going out: a purchase, bill or payment. | `Expense` | Despesa |
| **Income** | Money coming in: salary, refund, sale. | `Profit` (table `profit`, API `/api/profits`) | Rendimento |
| **Amount** | The positive value of a Transaction, in euros, with 2 decimal places. The direction comes from the Transaction type, never from the sign. | `amount` | Valor |
| **Transaction date** | The calendar day the money moved. No time and no time zone. | `date` | Data |
| **Category** | A User-defined label that classifies Transactions of one type. | `FinanceCategory` | Categoria |
| **Category type** | Whether a Category classifies Expenses or Incomes. Fixed when the Category is created. | `CategoryType.EXPENSE / INCOME` | — |
| **Root category** | A Category with no parent. | `parentCategory == null` | Categoria principal |
| **Subcategory** | A Category under a root category. The hierarchy is at most two levels deep. | `parentCategory != null` | Subcategoria |
| **Category path** | Display form `Parent / Child`, or just `Name` for a root category. The Expenses and Incomes Subcategory filters label their options this way (#90). | `categoryPath` (DTO) | — |
| **Description** | Optional free text on a Transaction, up to 255 characters. | `description` | Descrição |
| **Person** | The Member a Transaction is for (whose salary, whose spending). Defaults to whoever records it and can be changed. The dashboard and the lists can be filtered by Person. | `person` / `person_id` | Pessoa |
| **Created by / Edited by** | The Member who recorded a Transaction and when, and the Member who last changed it and when. Not the same as the Person. | `createdBy`, `createdAt`, `updatedBy`, `updatedAt` | Criado por / Editado por |
| **Invoice attachment** | The original invoice file kept as proof of an Expense. At most one per Expense. | `ExpenseInvoiceAttachment` | Fatura |
| **Invoice review record** | What the User confirmed when an Expense was created from a captured invoice (fields, decisions). | `invoiceReviewMetadata` (opaque JSON text) | — |
| **Savings** | Income minus Expenses for a period. A derived figure, never stored. | computed in `finance-charts.js` | Poupança |

## Catalog

| Term | Definition | Code name | PT |
| --- | --- | --- | --- |
| **Catalog** | A User's list of things they buy regularly. | — | Catálogo |
| **Product** | A catalog item with a name, an expense category, a unit and an optional default unit price. | `Product` | Produto |
| **Unit (of measure)** | How a Product is counted: `un.`, `kg`, `g`, or a unit the User defines. Unit names are stored in lowercase. | `FinanceUnit` | Unidade |
| **Default units** | `un.`, `kg`, `g`: every User starts with these. | `UnitService.DEFAULT_UNITS` | — |
| **Default unit price** | The usual price per unit of a Product, used to pre-fill. Optional, greater than zero, 4 decimal places. | `defaultUnitPrice` | Preço unitário predefinido |

## Purchases

| Term | Definition | Code name | PT |
| --- | --- | --- | --- |
| **Purchase invoice** | An uploaded invoice file plus the product lines the User confirmed from it. Records *what* was bought; it does not move money in the Ledger. | `InvoiceProductDocument` | Produtos da fatura (section "Compras") |
| **Purchase line** | One product line of a Purchase invoice: name, quantity, unit, unit price, line total, notes. | `InvoiceProduct` | Produto |
| **Line total** | `quantity × unit price`, rounded half-up to 2 decimal places. Always derived, never typed in freely. | `totalPrice` | Total |
| **Line number** | Position of the line in the invoice, starting at 1 with no gaps. | `lineNumber` | — |

## Invoice Capture

| Term | Definition | Code name | PT |
| --- | --- | --- | --- |
| **Invoice capture** | Turning an uploaded invoice file into a structured, validated **draft** that a User reviews. Capture never writes to the Ledger or Purchases by itself. | `/api/invoices/*`, `invoice/` package | Leitor de faturas |
| **Source document** | The uploaded PDF or image being captured. Treated as untrusted input. | `MultipartFile` | Documento |
| **Embedded text** | Text already inside a digital PDF, read with `pdftotext`. Preferred over OCR. | `textExtractionMethod` | — |
| **OCR** | Optical character recognition with Tesseract (`por+eng`) on rendered page images. Used when there is no usable embedded text. | `LocalTesseractInvoiceOcrService`, `invoice/ocr` | — |
| **OCR attempt** | One OCR run with one preprocessing strategy and one page segmentation mode. Several attempts are scored and the best one wins. | `OcrAttempt`, `OcrAttemptScorer` | — |
| **Preprocessing strategy** | An image transformation applied before OCR: `ORIGINAL`, `GRAYSCALE`, `HIGH_CONTRAST`, `BINARIZED`, `UPSCALED_GRAYSCALE`, plus auto-crop. | `OcrPreprocessingStrategy` | — |
| **Fiscal QR code** | The QR code that Portuguese Tax Authority (AT) rules require on invoices. Encodes issuer NIF, customer NIF, ATCUD, totals and VAT. The strongest evidence source. | `FiscalDataExtractionService`, `FiscalData` | Código QR |
| **NIF / NIPC** | Portuguese tax number: 9 digits with a mod-11 check digit. | `PortugueseNifValidator` | NIF |
| **ATCUD** | Unique document code from the Portuguese Tax Authority (validation code + sequence number). Identifies one invoice. | `atcud` | ATCUD |
| **Merchant** | The business that issued the invoice, identified by NIF (strong) or name (weak). | `MerchantIdentity` | Comerciante |
| **Evidence** | Where an extracted value came from: QR code, embedded text, OCR attempt, template, or LLM. | `EvidenceSource`, `FieldEvidence` | — |
| **Field value** | An extracted value together with its confidence, source and warnings. | `FieldValue<T>` | — |
| **Confidence** | How much a field value can be trusted: `HIGH`, `MEDIUM`, `LOW`, `UNKNOWN`. | `FieldConfidence` | — |
| **Invoice draft** | The structured proposal produced by capture: merchant, NIF, number, ATCUD, date, currency, subtotal, VAT, total, paid amount, payment method, line items. | `InvoiceDraft` | Rascunho |
| **Reconciliation** | Arithmetic checks that the numbers agree: `subtotal + VAT = total`, `paid = total`, lines add up, QR total equals text total. Tolerance €0.01. | `ReconciliationService`, `InvoiceValidationService` | — |
| **Validation issue** | A broken rule found in a draft, with severity `CRITICAL`, `ERROR` or `WARNING`. | `InvoiceValidationIssue` | — |
| **Automation decision** | Capture's recommendation: `AUTO_IMPORT` (safe to accept as-is), `IMPORT_DRAFT` (usable, needs confirmation) or `MANUAL_REVIEW` (do not trust). Advisory only. | `AutomationDecision` | — |
| **Import draft** | A draft shaped for one target: a draft Expense or a list of draft Purchase lines. | `InvoiceImportDraftDTO` | — |
| **Local LLM stage** | Optional call to a self-hosted, OpenAI-compatible model to propose field values. Never authoritative. | `LocalOpenAiCompatibleInvoiceExtractionClient` | — |

## Words to avoid

| Avoid | Use instead | Why |
| --- | --- | --- |
| "Profit" for money received | **Income** | "Profit" means revenue minus costs. The UI already says *Rendimento*. |
| "Finance" as a noun for a record | **Transaction**, **Expense** or **Income** | Left over from the first version (`Finance` entity, removed in `777afdb`). |
| "AI invoice reader" for the current page | **Invoice capture** | The page now runs the local deterministic pipeline; AI is optional (see #26). |
| "Invoice" on its own | **Source document**, **Invoice draft**, **Invoice attachment** or **Purchase invoice** | Each is a different thing in a different context. |
