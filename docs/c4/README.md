# FinancesDebian — C4 Architecture Model

These views describe FinancesDebian with the [C4 model](https://c4model.com) (Context, Containers, Components, Code), plus a deployment view and two dynamic views. They use [C4-PlantUML](https://github.com/plantuml-stdlib/C4-PlantUML) from PlantUML's built-in standard library, so they render offline (see [rendering](../domain/README.md#rendering-the-diagrams)).

The domain concepts named here (bounded contexts, aggregates, invariants) are defined in [`../domain/`](../domain/README.md). Where the code differs from the intended design, the diagrams mark it (grey = unused code, amber = stub, white dashed = assumed / not in the repository), and the details are in [deviations.md](../domain/deviations.md).

| Level | Diagram | Question it answers |
| --- | --- | --- |
| 1 · System context | [c1-system-context.puml](c1-system-context.puml) | Who uses the system and which external systems does it talk to? |
| 2 · Containers | [c2-containers.puml](c2-containers.puml) | What are the deployable/runnable parts and how do they communicate? |
| 3 · Components | [c3-components-backend.puml](c3-components-backend.puml) | What is inside the Spring Boot application, by bounded context? |
| 3 · Components | [c3-components-invoice-capture.puml](c3-components-invoice-capture.puml) | How is the invoice capture pipeline built? |
| 3 · Components | [c3-components-web-ui.puml](c3-components-web-ui.puml) | What is inside the browser front end? |
| 4 · Code | [c4-code-ledger.puml](c4-code-ledger.puml) | How is the Ledger context implemented today (classes)? |
| Deployment | [deployment.puml](deployment.puml) | Where does each container run in production? |
| Dynamic | [dynamic-capture-to-expense.puml](dynamic-capture-to-expense.puml) | What happens when an invoice is captured and recorded as an Expense? |
| Dynamic | [dynamic-authentication.puml](dynamic-authentication.puml) | How do login and an authenticated API call work? |

---

## Level 1 — System context

**FinancesDebian (My Wallet)** is a self-hosted personal finance system. It records expenses and income per User and turns invoices into structured, validated drafts locally.

| Element | Type | Description |
| --- | --- | --- |
| User | Person | Records transactions and captures invoices from a browser or installed PWA. Each User sees only their own data (ASM-02). |
| Server operator | Person | Deploys and runs the server. Today this is the developer. |
| Self-hosted LLM server | External system, optional | OpenAI-compatible endpoint for field proposals. Disabled by default; the integration is a stub (DEV-14, #18). |
| OpenAI Responses API | External system, unused | Code exists but no controller calls it (DEV-15, #26). |

The OCR tools (Tesseract, Poppler) are **not** external systems. They are installed on the same server and run as child processes, so they appear as a container at level 2.

## Level 2 — Containers

| Container | Technology | Responsibility |
| --- | --- | --- |
| Web UI / PWA | Thymeleaf-rendered HTML, vanilla JS, Service Worker | All screens; keeps the JWT in `localStorage`; caches the app shell and API GETs (network-first). Reporting (totals, savings, charts) is computed here (DEV-10). |
| Spring Boot application | Java 21, Spring Boot 4 (MVC, Security, Data JPA) | Modular monolith hosting all six bounded contexts; REST API under `/api/**`; Thymeleaf pages; the invoice capture pipeline. |
| Relational database | PostgreSQL in production (Flyway V1–V8), H2 in development | All persistent state, including invoice file bytes (DEV-16, #16). |
| OCR toolchain | Tesseract (`por+eng`), Poppler `pdftotext` / `pdftoppm` | Embedded-text extraction, page rendering, OCR; invoked with timeouts in per-request temp directories. |

**Main architectural decisions** (reasoning in `docs/architecture.md` §20):

1. A **monolith** with server-rendered pages plus a JSON API keeps deployment to one JAR.
2. **Stateless JWT** authentication, with the token in `localStorage` (trade-off tracked in #12).
3. **Ownership enforced in the application** (`user_id` scoping), not with database row-level security.
4. **Deterministic extraction first, AI optional**: the capture pipeline works without any LLM.
5. **Files in the database** for transactional simplicity (revisit in #16).

## Level 3 — Components

### Spring Boot application

Components are grouped by **bounded context** (the logical boundaries). In the code they are spread across the technical packages `controller/`, `service/`, `entity/`, `repository/` and `dto/` (DEV-11).

| Bounded context | Entry points (REST) | Application services | Persistence |
| --- | --- | --- | --- |
| Identity & Access | `AuthenticationController` (`/api/auth`) | `AuthenticationService`, `CurrentUserService`; `JwtService`, `JwtAuthenticationFilter` | `UserRepository` |
| Ledger | `ExpenseController`, `ProfitController`, `CategoryController` | `ExpenseService`, `ProfitService`, `CategoryService` | `ExpenseRepository`, `ProfitRepository`, `FinanceCategoryRepository`, `ExpenseInvoiceAttachmentRepository` |
| Catalog | `ProductController`, `UnitController` | `ProductService`, `UnitService` | `ProductRepository`, `FinanceUnitRepository` |
| Purchases | `InvoiceProductDocumentController` (`/api/invoice-products`) | `InvoiceProductDocumentService` | `InvoiceProductDocumentRepository` |
| Invoice Capture | `InvoiceController` (`/api/invoices/*`), `AiInvoiceReaderController` (`/api/ai/invoice-reader`) | `InvoiceProcessingService`, `InvoiceImportDraftService`, `InvoiceProductListingService`, `LocalTesseractInvoiceOcrService`, `FiscalDataExtractionService`, `InvoiceValidationService`, `MerchantRecognitionService` | none (stateless) |
| Web & cross-cutting | `PageController` | `GlobalExceptionHandler`, `GlobalModelAttributes`, `AppVersionProvider` | — |

Dependencies that cross context boundaries in the code today:

- `CategoryService` → `ExpenseRepository` / `ProfitRepository`: the usage check and the name rewrite (DEV-02). Allowed by the model as a read for the usage check only.
- `ProductService` → `FinanceCategoryRepository`: checks the Product's category (Customer/Supplier with the Ledger). As intended.
- `InvoiceProductDocumentService` → `UnitService`: reads the owner's units for the snapshot. As intended, but that read triggers default-unit writes (DEV-04).

### Invoice Capture

The pipeline is: upload → **text extraction** (embedded text first, then OCR attempts scored by `OcrAttemptScorer`) → **fiscal QR** (PDFBox + ZXing) → optional **LLM proposals** (stub) → **draft mapping** with per-field confidence → **merchant recognition** → **validation and decision**. Pure logic lives in `invoice/ocr` and `invoice/parser` (no I/O, unit-testable); all CLI calls go through `ExternalProcessRunner`. `InvoiceProductListingService` (1,386 lines) currently holds most of the orchestration and is the main refactoring candidate (DEV-11).

### Web UI

One JavaScript module per screen, plus `auth-guard.js` (token handling, redirect on 401/403) and the PWA layer (`pwa.js`, `sw.js`). Escaping (`escapeHtml`) is used throughout for rendered values.

## Level 4 — Code

[c4-code-ledger.puml](c4-code-ledger.puml) shows the Ledger classes **as implemented**: Lombok entities with setters, rules in services, the duplicate `category` string and the nullable `financeCategory`. Compare it with the target aggregates in [domain-model.puml](../domain/diagrams/domain-model.puml): the gap between the two diagrams is DEV-01, DEV-02 and DEV-03.

The C4 model treats level 4 as optional and usually generated by an IDE. Only the Ledger is drawn here because it is the core context with the most important gap.

## Deployment

A Raspberry Pi running Debian-based Linux runs Tailscale (`tailscale serve` terminates HTTPS for the tailnet, #85), the Spring Boot JAR as a systemd service bound to `127.0.0.1:8080`, PostgreSQL, the OCR packages, database backups on a USB stick (#19) and, optionally, a local inference server. The systemd units, deploy and backup scripts are in `deploy/`; the Tailscale setup is in the README and the backups in `docs/backup-and-restore.md`. Backups are deliberately kept only on the stick, so nothing in the view sits off the Pi.

## Dynamic views

- **Capture → Expense:** shows that capture is stateless and that the Expense is created by a **separate** request after the User confirms (INV-CAP-12). Steps 10–16 (amber, dashed) are the **target**: the API supports them, but the capture page doesn't offer the action yet (DEV-18, #62).
- **Authentication:** shows where the owner comes from (token → `CurrentUserService`) and that every query is scoped by `user_id` (INV-OWN-1, INV-OWN-2).

## Keeping the views current

| When you… | Update |
| --- | --- |
| add an external integration | Level 1 and Level 2 |
| add a new deployable, database or tool | Level 2 and Deployment |
| add a controller/service or move code between contexts | Level 3 (backend or capture) |
| change Ledger entities | Level 4 and `docs/domain/domain-model.md` |
| commit deployment scripts (#20) or a backup job (#19) | Deployment: turn the *assumed* elements into real ones |
