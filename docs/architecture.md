# My Wallet Architecture

This document describes the current architecture of My Wallet: a Spring Boot personal finance application with server-rendered pages, JWT-secured APIs, per-user financial data, local invoice/OCR processing, product catalog support, and PWA behavior.

It is written for future maintainers and for portfolio reviewers who want to understand the design beyond the feature list.

## 1. System Overview

My Wallet is a monolithic web application built around a clear server-side domain model:

- Spring Boot hosts both the REST API and the Thymeleaf pages.
- Browser pages use vanilla JavaScript to authenticate, call the API, render finance workflows, and handle offline/PWA behavior.
- Spring Security protects the API with stateless JWT bearer tokens.
- Spring Data JPA persists users, transactions, categories, units, products, invoice attachments, and extracted invoice product documents.
- H2 is used for local development and tests.
- PostgreSQL plus Flyway migrations are used for production-like deployments.
- Local external tools such as Tesseract, `pdftotext`, and `pdftoppm` support invoice extraction.
- Optional AI integrations exist for invoice interpretation, but the main local OCR pipeline is deterministic and can run without an OpenAI API key.

```mermaid
flowchart LR
    Browser["Browser / PWA<br/>Thymeleaf + Vanilla JS"]
    Static["Static assets<br/>CSS, JS, manifest, service worker"]
    App["Spring Boot application<br/>MVC + REST API"]
    Security["Spring Security<br/>JWT filter"]
    Services["Service layer<br/>Business rules + ownership checks"]
    Repositories["Spring Data repositories"]
    Database[("H2 dev/test<br/>PostgreSQL prod")]
    Tools["Local invoice tools<br/>Tesseract / Poppler / ZXing"]
    OptionalAI["Optional AI services<br/>OpenAI Responses or local OpenAI-compatible server"]

    Browser --> Static
    Browser --> App
    App --> Security
    Security --> Services
    Services --> Repositories
    Repositories --> Database
    Services --> Tools
    Services --> OptionalAI
```

## 2. Architectural Goals

The project is designed around these goals:

- Keep the deployment simple by using one Spring Boot artifact for HTML pages, APIs, and static assets.
- Keep financial data isolated per authenticated user at the service and repository boundary.
- Support useful personal finance workflows: income, expenses, categories, products, invoice attachments, and invoice product import.
- Favor explicit DTOs and service methods over exposing JPA entities directly.
- Keep local development friction low with H2 seed data and Maven Wrapper.
- Use PostgreSQL/Flyway for production schema control.
- Make invoice extraction auditable by returning raw text, evidence, warnings, confidence, and review metadata rather than silently trusting OCR.

## 3. Technology Stack

| Layer | Technology |
| --- | --- |
| Runtime | Java 21 |
| Application framework | Spring Boot 4 |
| Web | Spring Web MVC |
| UI rendering | Thymeleaf |
| Security | Spring Security, stateless JWT bearer tokens |
| Persistence | Spring Data JPA, Hibernate |
| Local database | H2 in-memory database |
| Production database | PostgreSQL |
| Migrations | Flyway |
| Frontend | Vanilla JavaScript, CSS, Chart.js-style chart helpers, PWA APIs |
| OCR / PDF processing | Tesseract, PDFBox, Poppler tools (`pdftotext`, `pdftoppm`) |
| QR parsing | ZXing |
| Optional AI | OpenAI Responses API and local OpenAI-compatible chat completion endpoint |
| Testing | JUnit, Spring Boot Test, MockMvc, Spring Security Test, Data JPA Test, Testcontainers |
| Build | Maven Wrapper |

## 4. Source Layout

The application is organized by Spring responsibilities with a deeper invoice package for OCR and parsing logic.

```text
src/main/java/pt/finances/management
  config/          Spring Security and i18n configuration
  controller/      MVC page controller and REST controllers
  dto/             Request and response contracts
  entity/          JPA entities
  enums/           Shared enum types
  exception/       Domain and API exception types
  invoice/         Invoice OCR, parsing, review, confidence, and processing model
  mapper/          Entity-to-DTO mapping
  repository/      Spring Data JPA repositories
  security/        JWT filter, token service, user details, API auth errors
  service/         Business services and orchestration

src/main/resources
  db/migration/    Flyway migrations for PostgreSQL
  static/          CSS, JavaScript, PWA files, and icons
  templates/       Thymeleaf pages and fragments
  application*.properties
```

## 5. Runtime Profiles and Configuration

The project has two main runtime shapes.

### Local Development

The default configuration uses:

- H2 in-memory database: `jdbc:h2:mem:testdb`
- SQL initialization from `schema.sql` and `data.sql`
- disabled Flyway migrations
- enabled H2 console
- default JWT secret suitable only for local development
- invoice OCR defaults for local Tesseract and Poppler commands

This profile is optimized for running the app quickly with:

```bash
./mvnw spring-boot:run
```

### Production-Like Profile

`application-prod.properties` switches to:

- PostgreSQL datasource from environment variables
- `spring.jpa.hibernate.ddl-auto=validate`
- `spring.sql.init.mode=never`
- enabled Flyway migrations from `classpath:db/migration`
- H2 console disabled
- required JWT secret from `JWT_SECRET`
- health/info actuator exposure

Important production environment variables:

```text
SPRING_DATASOURCE_URL
SPRING_DATASOURCE_USERNAME
SPRING_DATASOURCE_PASSWORD
JWT_SECRET
```

Invoice and OCR behavior can also be tuned through environment variables for Tesseract, Poppler, DPI, page limits, timeouts, language candidates, and optional local AI extraction.

## 6. Request Lifecycle

Most authenticated API requests follow the same path:

```mermaid
sequenceDiagram
    participant Browser
    participant JwtFilter as JwtAuthenticationFilter
    participant Controller
    participant Service
    participant CurrentUser as CurrentUserService
    participant Repository
    participant DB as Database

    Browser->>JwtFilter: API request with Authorization: Bearer token
    JwtFilter->>JwtFilter: Validate token signature and expiration
    JwtFilter->>Controller: Continue with authenticated SecurityContext
    Controller->>Service: Call use-case method
    Service->>CurrentUser: Resolve authenticated User
    CurrentUser->>Repository: Load user by id or email
    Repository->>DB: Query user
    Service->>Repository: Query or mutate records scoped by user id
    Repository->>DB: SQL via JPA/Hibernate
    Repository-->>Service: Entity/entities
    Service-->>Controller: DTO
    Controller-->>Browser: JSON response
```

Important design point: the browser can submit ids, but ownership is enforced server-side by service and repository methods such as `findByIdAndUserId(...)`, `findAllByUserId...`, and user-scoped duplicate checks.

## 7. Web UI Architecture

The UI is server-rendered at the page level and progressively enhanced with JavaScript:

- `PageController` maps public HTML routes such as `/login`, `/dashboard`, `/expenses`, `/incomes`, `/categories`, `/products`, `/invoice-products`, and `/ai/invoice-reader`.
- Thymeleaf templates provide the page shell and shared fragments.
- Static JavaScript files handle page-specific interaction and API calls.
- `auth-page.js` performs login and registration.
- `auth-guard.js` stores the JWT and user payload in `localStorage`, verifies sessions with `/api/auth/me`, redirects unauthenticated users, and clears cached API data on logout.
- `theme.js` applies the theme (#105). It is loaded without `defer` from the PWA head fragment, before the stylesheet is used, so the page is drawn in the right theme from the start:
  - it sets `data-theme` (`light` or `dark`) and `data-theme-preference` (`system`, `light` or `dark`) on `<html>`; System follows `prefers-color-scheme` and changes with it;
  - the last choice is kept in `localStorage` (`finance.theme`), so the login page and offline pages use it too;
  - the user's own theme comes from `/api/auth/me` (and the login answer): `auth-guard.js` hands the user to `financeTheme.adoptAccountTheme()`;
  - the sidebar's Theme select saves with `PUT /api/auth/me/theme`; if that fails (offline), the choice stays on the device marked unsaved for that user (`finance.themeUnsaved`) and is sent the next time the user is loaded from the server, instead of taking the server's value;
  - a change fires `finance:themechange` on `window`.
- `styles.css` uses CSS custom properties for every colour of the page content. `:root` holds the light values (the colours used before #105, unchanged) and `html[data-theme="dark"]` the dark ones, with `color-scheme` so native controls match. The sidebar, the login page's hero and the JSON output were already dark and look the same in both themes.
- `sidebar-menu.js` drives the phone layout of the sidebar fragment (#114). The fragment loads it itself, so every page with a sidebar gets it:
  - the fragment has two wrappers: `.sidebar-top` (brand, version and the menu button) and `.sidebar-menu` (Language, Theme, Install app, the page links and Logout). From 981 px up both are `display: contents` and the menu button is hidden, so the PC sidebar is laid out exactly as before;
  - below 981 px `styles.css` shows the sidebar as a top bar that sticks to the top of the page, and hides `.sidebar-menu` until the menu button opens it as a full-height panel under the bar, with the page links in one vertical list. `html`, `body` and `.content` clip sideways overflow with `overflow-x: clip` instead of `hidden`, so none of them is a scroll container and the bar can stick (browsers without `clip` keep `hidden`, and the bar then scrolls away with the page);
  - the menu button toggles `is-menu-open` on the sidebar, its `aria-expanded` and its Open/Close label (`menu.open`, `menu.close`), and `sidebar-menu-open` on `<html>`, which stops the page behind from scrolling (only `<html>` gets `overflow: hidden`: on `<body>` it would make the body the bar's scroll container and unstick the bar). The panel also closes on Escape (focus goes back to the button), on choosing a page, on a page restored from the back-forward cache, and when the window widens past the phone layout;
  - it marks the link of the current page with `aria-current="page"`, which both layouts highlight.
- `chart/chart-white.js` sets the Chart.js text and grid colours from those properties, and on `finance:themechange` sets them again and redraws every chart.
- `finance-records.js`, `categories.js`, `products.js`, `invoice-products.js`, and `ai-invoice-reader.js` drive the main workflows.
- `chart/finance-charts.js` draws the dashboard charts. It loads their data itself, and `finance-records.js` asks it to load again (`financeCharts.load()`) once the records are loaded or changed, so on the dashboard two loads can be in flight and either can finish first (#103):
  - the chart filters, including the current year in the Year filter, are set up before any data is requested, so a filter the user changes while the data loads is kept;
  - a load whose expenses, incomes and categories are the same as those already drawn does not redraw the charts, so the chart canvas is not replaced under the user's pointer.

Server-side route permissions intentionally allow page assets to load publicly. API endpoints are the enforcement boundary. Pages that require a login depend on the client-side auth guard for redirect behavior, while every protected data operation still requires a valid JWT at the API layer.

## 8. API Surface

### Page Routes

| Route | Purpose |
| --- | --- |
| `/` | Redirects to `/login` |
| `/login` | Login and registration page |
| `/dashboard` | Finance dashboard |
| `/expenses` | Expense management |
| `/incomes` | Income management |
| `/categories` | Category management |
| `/products` | Product catalog |
| `/invoice-products` | Invoice product document workflow |
| `/ai/invoice-reader` | AI-assisted invoice reader UI |
| `/workspace` | Redirects to `/dashboard` |

### REST API

| Area | Endpoints | Auth |
| --- | --- | --- |
| Authentication | `POST /api/auth/register`, `POST /api/auth/login` | Public |
| Current user | `GET /api/auth/me`, `PUT /api/auth/me/theme` | JWT |
| Expenses | `GET/POST /api/expenses`, `GET/PUT/DELETE /api/expenses/{id}` | JWT |
| Expense attachments | `POST /api/expenses/{id}/invoice-attachment`, `GET /api/expenses/{id}/invoice-attachment` | JWT |
| Income | `GET/POST /api/profits`, `GET/PUT/DELETE /api/profits/{id}` | JWT |
| Categories | `GET/POST /api/categories`, `PUT/DELETE /api/categories/{id}` | JWT |
| Units | `GET/POST /api/units`, `PUT/DELETE /api/units/{id}` | JWT |
| Products | `GET/POST /api/products`, `PUT/DELETE /api/products/{id}` | JWT |
| Invoice extraction | `POST /api/invoices/product-listing`, `POST /api/invoices/import-draft`, `POST /api/invoices/process` | JWT |
| Invoice product documents | `GET/POST /api/invoice-products`, `GET /api/invoice-products/{id}/file`, `GET /api/invoice-products/{id}/thumbnail`, `DELETE /api/invoice-products/{id}` | JWT |
| AI invoice reader | `POST /api/ai/invoice-reader` | JWT |

## 9. Security Architecture

Security is configured in `SecurityConfig`.

### Authentication

- Registration normalizes emails to lowercase, hashes passwords with Spring's delegating password encoder, and creates users with `ROLE_USER`.
- Login delegates credential validation to Spring Security's `AuthenticationManager`.
- Successful registration or login returns an access token, token type `Bearer`, and a user DTO.
- JWTs are signed with HS256 by `JwtService`.
- Tokens include `sub`, `iat`, and `exp`.
- The configured signing secret must be at least 32 bytes.
- Token validation checks structure, signature, and expiration.

### Authorization

- CSRF, form login, and HTTP Basic are disabled because the API is stateless.
- Session creation policy is `STATELESS`.
- `/api/auth/register` and `/api/auth/login` are public, and rate limited (#13) by `AuthenticationRateLimiter`:
  failed logins are counted per account and per client address, registrations per client address, in a sliding
  window, in memory (one app instance; a restart clears the counts). Over a limit the request is refused before the
  password is checked, with HTTP 429 and `Retry-After`. Failed logins are logged with the account and the address,
  never the password.
- `/api/auth/demo` is public and signs in to the demo account (#96) when `demo.enabled` is true; otherwise it is a
  404. The demo account is an ordinary account; `DemoAccountService` creates it, and every night `DemoResetScheduler`
  empties it (`DemoDataEraser`, rows whose `USER_ID` is the demo user, plus members who joined it) and fills it again
  (`DemoDataSeeder`). The eraser deletes purchase invoice lines and expense invoice attachments itself, before their
  invoices and expenses, instead of relying on `ON DELETE CASCADE` (Flyway has it, the tables Hibernate creates in
  tests don't). The reset refuses to run unless the demo email ends in `.invalid` and the demo user owns its
  account.
- The client address is the TCP peer (`getRemoteAddr()`); forwarded headers are not trusted. Behind a reverse proxy
  on the same machine (in production, `tailscale serve` on the Pi, #85) every request has the proxy's address, so the per-address limits then apply to all clients
  together and the per-account limit is the one that tells clients apart.
- finance, product, invoice, unit, and AI API routes require authentication.
- static assets, PWA files, login pages, page shells, and health checks are public.

### Ownership and Multi-Tenancy

The app uses a shared database with row-level ownership enforced in application code:

- `CurrentUserService` resolves the authenticated user from the Spring Security context.
- Services load and mutate records with user-scoped repository methods.
- Category, unit, product, invoice document, expense, and income operations all validate ownership.
- Unique indexes include `user_id` where names need to be unique per user.

This is not database-level row security, but it is consistently modeled in the service layer and backed by repository queries and tests.

## 10. Domain Model

> The DDD domain model (bounded contexts, aggregates, invariants, assumptions) is in [`domain/`](domain/README.md) and the C4 views are in [`c4/`](c4/README.md). Where this section and the code disagree with that model, see [`domain/deviations.md`](domain/deviations.md).

The central domain is a personal finance ledger with invoice support.

```mermaid
erDiagram
    USERS ||--o{ FINANCE_CATEGORY : owns
    USERS ||--o{ EXPENSE : owns
    USERS ||--o{ PROFIT : owns
    USERS ||--o{ FINANCE_UNIT : owns
    USERS ||--o{ PRODUCT : owns
    USERS ||--o{ INVOICE_PRODUCT_DOCUMENT : owns

    FINANCE_CATEGORY ||--o{ FINANCE_CATEGORY : parent_of
    FINANCE_CATEGORY ||--o{ EXPENSE : classifies
    FINANCE_CATEGORY ||--o{ PROFIT : classifies
    FINANCE_CATEGORY ||--o{ PRODUCT : classifies

    FINANCE_UNIT ||--o{ PRODUCT : measures

    EXPENSE ||--o| EXPENSE_INVOICE_ATTACHMENT : has

    INVOICE_PRODUCT_DOCUMENT ||--o{ INVOICE_PRODUCT : contains

    USERS {
        bigint id PK
        varchar email UK
        varchar password
        varchar role
        varchar name
        timestamp created_at
        timestamp updated_at
    }

    FINANCE_CATEGORY {
        bigint id PK
        varchar name
        varchar type
        bigint user_id FK
        bigint parent_category_id FK
    }

    EXPENSE {
        bigint id PK
        numeric amount
        date date
        varchar category
        bigint category_id FK
        bigint user_id FK
        varchar description
        text invoice_review_metadata
    }

    PROFIT {
        bigint id PK
        numeric amount
        date date
        varchar category
        bigint category_id FK
        bigint user_id FK
        varchar description
    }

    EXPENSE_INVOICE_ATTACHMENT {
        bigint id PK
        bigint expense_id FK
        varchar original_filename
        varchar content_type
        bigint size_bytes
        timestamp uploaded_at
        bytea data
    }

    FINANCE_UNIT {
        bigint id PK
        varchar name
        bigint user_id FK
    }

    PRODUCT {
        bigint id PK
        varchar name
        bigint category_id FK
        bigint unit_id FK
        numeric default_unit_price
        varchar notes
        bigint user_id FK
    }

    INVOICE_PRODUCT_DOCUMENT {
        bigint id PK
        bigint user_id FK
        varchar original_filename
        varchar content_type
        bigint size_bytes
        timestamp uploaded_at
        bytea data
    }

    INVOICE_PRODUCT {
        bigint id PK
        bigint document_id FK
        integer line_number
        varchar name
        numeric quantity
        varchar unit
        numeric unit_price
        numeric total_price
        varchar notes
    }
```

### Domain Notes

- `User` owns all finance data.
- `FinanceCategory` supports one level of subcategory nesting.
- Categories are typed as expense or income.
- `Expense` and `Profit` keep both a category string and a category reference. The string preserves backward-compatible display/search behavior while the relation supports stronger category management.
- `FinanceUnit` stores per-user units such as `un.`, `kg`, and `g`.
- `Product` is a per-user catalog item linked to an expense category and unit.
- `ExpenseInvoiceAttachment` stores one binary attachment per expense.
- `InvoiceProductDocument` stores an uploaded invoice plus normalized product lines extracted or entered from it.

## 11. Core Business Flows

### Registration and Login

```mermaid
sequenceDiagram
    participant UI
    participant AuthController
    participant AuthService
    participant UserRepo
    participant JwtService

    UI->>AuthController: POST /api/auth/register or /login
    AuthController->>AuthService: Validate request DTO
    AuthService->>UserRepo: Check or load user by normalized email
    AuthService->>AuthService: Hash password or authenticate credentials
    AuthService->>JwtService: Generate HS256 JWT
    AuthService-->>AuthController: AuthenticationResponseDTO
    AuthController-->>UI: accessToken + user
    UI->>UI: Store token in localStorage
```

### Expense and Income CRUD

The expense and income services follow the same pattern:

1. Resolve the current authenticated user.
2. Resolve the category from `categoryId`: it must belong to the account and match the type (EXPENSE or INCOME). A request without one is refused (`400` "Choose a category"); a category is never created from a transaction request (#52).
3. Normalize optional description fields.
4. Save or update the JPA entity.
5. Return a DTO rather than the entity.

Update and delete paths always fetch records by both id and user id before mutating them.

### Category Management

Categories are user-owned and typed:

- root categories are unique by `user_id`, `type`, and `name`
- child categories are unique by `user_id`, `type`, `parent_category_id`, and `name`
- category type cannot be changed after creation
- category parent cannot be changed after creation
- subcategories cannot have subcategories
- deletion is blocked when a category has children or is used by transactions
- transactions reference their category by id only, so renaming a category changes nothing else, and "used by" means a transaction or product points to it by id (#52)
- renaming a category also updates the denormalized category string on existing expense/income rows

### Product and Unit Management

Products are user-owned catalog entries:

- each product belongs to an expense category
- each product references a user-owned unit
- product names are unique per user
- default unit price is optional but must be positive when present

Units are user-owned and normalized to lowercase. The application lazily ensures default units (`un.`, `kg`, `g`) for each user.

### Expense Invoice Attachments

The expense attachment flow lets a user attach a PDF or image to an existing expense:

1. Validate file presence, type, and size.
2. Load the expense by id and current user id.
3. Create or replace the one-to-one attachment record.
4. Store the file metadata and bytes in the database.
5. Serve the attachment back with its stored content type and inline disposition.

Supported attachment types:

- PDF
- JPEG
- PNG
- WebP

Maximum size: 20 MB.

## 12. Invoice Extraction Architecture

Invoice extraction is the most sophisticated subsystem. It is designed as a multi-stage pipeline rather than a single OCR call.

### Main Components

| Component | Responsibility |
| --- | --- |
| `InvoiceProductListingService` | Upload validation, native PDF text extraction, OCR orchestration, metadata/warning collection, parser invocation |
| `LocalTesseractInvoiceOcrService` | Simpler raw PDF OCR endpoint/service and benchmark support |
| `InvoiceExtractionParser` | Converts raw text/evidence into structured invoice extraction data |
| `OcrImagePreprocessor` | Creates image variants such as original, grayscale, and high contrast |
| `OcrAttemptScorer` | Scores OCR attempts by confidence and usefulness |
| `SemanticOcrRegionPlanner` | Plans targeted OCR passes over semantic regions when first-pass OCR is weak |
| `FiscalDataExtractionService` | Extracts Portuguese fiscal QR data, ATCUD, NIFs, totals, and VAT-related values |
| `InvoiceImportDraftService` | Converts extraction results into reviewable import drafts |
| `InvoiceProcessingService` | Orchestrates product extraction, fiscal extraction, optional local LLM enrichment, merchant recognition, and validation |
| `InvoiceValidationService` | Produces validation summary and automation decision |
| `LocalOpenAiCompatibleInvoiceExtractionClient` | Optional local LLM call, disabled by default |
| `OpenAiInvoiceAnalyzer` | Optional OpenAI Responses API path for the AI invoice reader endpoint |

### Product Listing Extraction Flow

```mermaid
flowchart TD
    Upload["Uploaded PDF / image"]
    Validate["Validate content type and size"]
    IsPdf{"PDF?"}
    PdfText["Try native text<br/>pdftotext -layout"]
    HasText{"Embedded text found?"}
    Render["Render scanned PDF pages<br/>pdftoppm"]
    Image["Use uploaded image"]
    Preprocess["Build OCR attempt plan<br/>languages + PSM + preprocessing"]
    Tesseract["Run Tesseract<br/>TXT + TSV"]
    Score["Score OCR attempts"]
    FirstParse["Parse extraction result"]
    Targeted{"Need targeted<br/>region OCR?"}
    RegionPlan["Plan semantic regions"]
    RegionOcr["Run targeted OCR"]
    Reparse["Reparse enriched evidence"]
    Result["InvoiceExtractionResult<br/>fields, line items, confidence, warnings, evidence"]

    Upload --> Validate --> IsPdf
    IsPdf -- yes --> PdfText --> HasText
    HasText -- yes --> FirstParse
    HasText -- no --> Render --> Preprocess
    IsPdf -- no --> Image --> Preprocess
    Preprocess --> Tesseract --> Score --> FirstParse
    FirstParse --> Targeted
    Targeted -- yes --> RegionPlan --> RegionOcr --> Reparse --> Result
    Targeted -- no --> Result
```

### Evidence and Confidence Model

The extraction model keeps more than final values:

- raw extracted text
- primary evidence source, such as native PDF text or OCR
- page evidence
- token geometry
- visual lines
- OCR attempt evidence
- extraction warnings
- parser metadata
- confidence summary
- validation/review metadata

This is important for a finance app because invoice import should be reviewable. The system can explain why a document needs human review instead of presenting low-confidence extraction as truth.

### Import Draft Flow

`POST /api/invoices/import-draft` produces an `InvoiceImportDraftDTO`:

1. Extract invoice product listing.
2. Map merchant/customer/fiscal/amount fields.
3. Build line-item drafts.
4. Derive unit price when quantity and final amount allow it.
5. Mark low-confidence line items for review.
6. Collect warning and validation messages.
7. Return raw text for manual inspection.

### Full Processing Flow

`POST /api/invoices/process` runs a fuller orchestration:

```mermaid
flowchart LR
    Upload["Upload"]
    ProductExtraction["InvoiceProductListingService"]
    Fiscal["FiscalDataExtractionService<br/>QR + ATCUD + NIFs + totals"]
    LocalLLM["Optional local OpenAI-compatible LLM<br/>disabled by default"]
    Draft["InvoiceDraftMapper"]
    Merchant["MerchantRecognitionService"]
    Validation["InvoiceValidationService"]
    Output["InvoiceProcessingResult"]

    Upload --> ProductExtraction --> Draft
    Upload --> Fiscal --> Draft
    ProductExtraction --> LocalLLM --> Draft
    Draft --> Merchant --> Validation --> Output
    Fiscal --> Validation
    ProductExtraction --> Validation
```

The local LLM stage is optional. When disabled or unavailable, deterministic Java extraction and validation remain authoritative.

### AI Invoice Reader Endpoint

The `/api/ai/invoice-reader` endpoint is a separate path focused on product line extraction through an `InvoiceAnalyzer` abstraction.

Current implementation:

- validates file bytes and detects PDF/JPEG/PNG/WebP by magic bytes
- sends the file to the OpenAI Responses API when `OPENAI_API_KEY` is configured
- requests strict JSON schema output
- normalizes amounts and confidence values before returning them

This path is useful as an AI-assisted feature, while the local invoice pipeline remains available without an OpenAI key.

## 13. Persistence and Migrations

Production schema is controlled by Flyway migrations:

| Migration | Purpose |
| --- | --- |
| `V1__create_initial_schema.sql` | users, finance categories, expenses, income, base indexes |
| `V2__add_transaction_descriptions.sql` | descriptions on expense and income rows |
| `V3__add_invoice_review_metadata_to_expense.sql` | review metadata storage on expenses |
| `V4__add_expense_invoice_attachment.sql` | binary invoice attachment table |
| `V5__add_finance_unit.sql` | user-owned units |
| `V6__seed_default_finance_units.sql` | default units for existing users |
| `V7__add_invoice_product_documents.sql` | uploaded invoice product documents and line items |
| `V8__add_product_catalog.sql` | per-user product catalog |

Local development uses `schema.sql`, `data.sql` and the local-only `seed/dev-catalog.sql` (default product catalog, loaded through `spring.sql.init.data-locations`) for fast startup with seed data. Tests load `data.sql` only. Production avoids SQL initialization and validates JPA mappings against Flyway-managed schema.

## 14. Error Handling

`GlobalExceptionHandler` centralizes API and page errors:

- validation errors become HTTP 400 with field-level messages
- malformed JSON becomes HTTP 400
- a query parameter or path variable whose value cannot be converted to its type (an unknown enum value such as `GET /api/categories?type=PROFIT`, or text where an id is expected) becomes HTTP 400 naming the parameter, and for enums the accepted values; the rejected value is not echoed back (#95)
- oversized multipart uploads become HTTP 413 when detected by multipart handling
- invalid authentication and credentials become HTTP 401
- too many failed logins or registrations become HTTP 429 with a `Retry-After` header in seconds (#13)
- duplicate email and domain conflicts become HTTP 409
- missing resources become HTTP 404
- unexpected API errors become HTTP 500 with a generic message
- non-API errors render the Thymeleaf `error` page

`InvoiceController` maps invoice interpretation `IllegalStateException`s to HTTP 503 because missing external tools or extraction failures are operational/service availability problems rather than user authorization problems.

Security-specific handlers return structured REST responses for unauthenticated and forbidden API access.

## 15. Internationalization

The application includes English and Portuguese message bundles:

- `messages.properties`
- `messages_pt.properties`

`I18nConfig` wires locale resolution and message handling. Thymeleaf fragments expose localized messages to JavaScript where page scripts need UI strings.

## 16. PWA and Offline Behavior

The PWA layer includes:

- `manifest.json` with app metadata, icons, shortcuts, and standalone display mode
- `sw.js` service worker
- app-shell caching for main pages and static assets (including `sidebar-menu.js`, so the phone menu works on pages opened offline, #114)
- runtime caching for static files. Every template links its CSS and JS with the app version (`@{/css/styles.css(v=${appVersion})}` → `/css/styles.css?v=1.4.2`, #116), so the cache key of a file changes with each release and a new page never gets the previous release's CSS or JS. Saving a versioned file removes the copies of other versions of the same file, so the cache keeps one per file. Offline, a file that isn't saved in this version falls back to any saved copy of it (`ignoreSearch`), including the app shell's unversioned one
- offline copies of pages kept per language (`en`, `pt`): every page in both languages is saved at install, fetched without cookies so the user's language cookie is not changed, and each page loaded from the server replaces its copy for its language
- network-first API caching for authenticated GET requests
- per-user API cache keys derived from the Authorization header
- offline fallback page, in the device's last theme (it loads `theme.js`, #105)
- explicit API cache clearing on logout
- an **Update app** button (`data-pwa-update`, next to the version badge in the sidebar), shown by `pwa.js` only in the installed app (`display-mode: standalone` or `navigator.standalone`). It fetches `/sw.js` with `cache: "no-store"` to check the server can be reached; if it can't, nothing is changed and the user is told (`pwa.updateOffline`). Otherwise it calls `registration.update()`, waits (at most 15 s) for a new service worker to take control, deletes the runtime caches (`my-wallet-pwa-*:runtime`, the saved CSS and JS) and reloads. Saved pages and API answers are kept: both are network-first anyway (#116)

The service worker is intentionally conservative:

- mutating requests are not cached
- API cache is scoped by a digest of the bearer token
- stale API responses are marked with `X-My-Wallet-Offline: true`
- a page that cannot be loaded is served from the copy in the user's language: `lang` in the address, otherwise the `finance-language` cookie (read with the Cookie Store API where the browser offers it), otherwise the language of the last page loaded from the server, otherwise English (#102)

## 17. Testing Strategy

The test suite covers several levels:

- application context startup
- authentication API behavior
- expense/income API behavior
- category ownership and validation behavior
- product API behavior
- invoice product document API behavior
- invoice reader API contracts
- Thymeleaf/UI contract tests for invoice pages
- service-level tests for expense, profit, invoice draft, OCR, and parsing logic
- repository tests for user-scoped finance records
- parser tests for Portuguese invoice/fiscal formats, NIF validation, row reconstruction, reconciliation, confidence, and line item reconstruction
- benchmark support for OCR experimentation
- PostgreSQL/Flyway integration through Testcontainers when Docker is available

Most integration tests use isolated H2 databases with unique in-memory URLs. The production migration test uses Testcontainers and is disabled automatically when Docker is unavailable.

## 18. External Dependencies and Operational Requirements

The Java application can start without invoice tooling, but invoice OCR endpoints require command-line tools to be available at runtime.

### Required for Local OCR Features

- Tesseract command-line binary
- Tesseract language data, usually `por` and `eng`
- Poppler tools:
  - `pdftotext`
  - `pdftoppm`

### Optional AI Features

- `OPENAI_API_KEY` for the OpenAI-backed AI invoice reader
- local OpenAI-compatible server for `invoice.ai.enabled=true`

### Operational Limits

- expense invoice attachments: 20 MB
- invoice product documents: 20 MB
- AI invoice reader default max file size: 10 MB unless configured otherwise
- raw OCR page count, rendered page pixels, DPI, OCR attempts, and timeouts are configurable

## 19. Privacy and Public Repository Notes

For a public CV repository, the privacy posture should be explicit:

- do not commit real invoices, receipts, bank data, or personal finance exports
- keep `invoices/`, `benchmark-results/`, `target/`, IDE files, and local generated artifacts ignored
- keep `.env` files ignored and publish only `.env.example`
- use synthetic receipts and fixture text in tests
- rotate any secret that may have appeared in Git history before making the repository public
- prefer screenshots with synthetic data
- document that the default JWT secret is development-only

## 20. Design Tradeoffs

### Monolith Instead of Separate Frontend and Backend

The project uses one Spring Boot application for pages, APIs, and static assets. This keeps deployment simple and demonstrates full-stack Spring development. A separate SPA could make frontend routing richer, but it would add build and deployment complexity.

### JWT in Local Storage

The browser stores JWTs in `localStorage`. This is simple for a portfolio PWA and works well with fetch-based APIs and service worker cache scoping. For a production financial product, an HttpOnly secure cookie strategy with CSRF protection would be worth evaluating.

### Application-Enforced Multi-Tenancy

User isolation is enforced through service/repository queries rather than database row-level security. This keeps the schema portable and easy to test. For higher-stakes multi-tenant deployment, PostgreSQL row-level security could provide an additional defense layer.

### Binary Files in the Database

Invoice attachments and invoice product document files are stored as database bytes. This simplifies local and Heroku/Fly-style deployments because there is no separate object storage service. For larger scale, object storage with database metadata would reduce database size and backup pressure.

### Hand-Written JWT Service

The JWT implementation is small and covered by application tests, but a standard JWT library would reduce long-term maintenance and cryptographic edge-case risk.

### Deterministic Extraction First, Optional AI Second

The invoice pipeline favors deterministic OCR/parsing/validation and treats AI enrichment as optional. This makes the app usable offline from cloud AI providers and keeps review decisions auditable. The tradeoff is more local parsing code to maintain.

## 21. Suggested Future Architecture Improvements

These are not required for the current app, but they would make strong next steps:

- Add GitHub Actions CI with Java 21 and Maven test execution.
- Add Docker Compose for PostgreSQL and optional OCR tooling documentation.
- Add OpenAPI/Swagger documentation for the REST API.
- Add a formal `.env.example`.
- Replace the custom JWT implementation with a maintained JWT library.
- Consider HttpOnly cookie auth if the app becomes more production-oriented.
- Add database-level row security or additional ownership guard tests for every repository path.
- Move binary invoice files to object storage if file volume grows.
- Split invoice extraction interfaces further so OCR engines can be swapped more easily.
- Add structured logging around invoice processing durations, selected OCR attempts, and validation decisions.
- Add screenshots and architecture diagrams to the main README for portfolio presentation.

## 22. Reviewer Summary

The project demonstrates:

- a real Spring Boot 4 application rather than a tutorial scaffold
- stateless authentication and protected REST APIs
- per-user data isolation
- JPA modeling with migrations and indexes
- server-rendered UI with progressive JavaScript
- PWA/offline behavior
- H2 development workflow and PostgreSQL production workflow
- invoice OCR and parsing with evidence/confidence/review concepts
- integration, service, repository, parser, UI contract, and Testcontainers tests

For a CV, the strongest technical story is not only "personal finance CRUD"; it is the combination of finance tracking, multi-user ownership, production-style persistence, and a non-trivial invoice extraction pipeline with validation and review safeguards.
