# My Wallet

[![CI](https://github.com/Slamonu/financesDebian/actions/workflows/ci.yml/badge.svg)](https://github.com/Slamonu/financesDebian/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-007396?logo=openjdk&logoColor=white)
![Spring Boot 4](https://img.shields.io/badge/Spring%20Boot-4-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Flyway-4169E1?logo=postgresql&logoColor=white)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

My Wallet is a personal finance web application for tracking expenses, income, categories, and savings from a private dashboard. It combines a Spring Boot backend with server-rendered Thymeleaf pages, JWT-protected REST endpoints, chart views, Portuguese/English localization, and PWA support for installable/offline-friendly usage.

## Features

- User registration and login with JWT authentication.
- Shared account for two (or more) people: the account owner creates a one-time invite link on the **Account** page; whoever registers with it gets their own login into the **same** data (expenses, incomes, categories, products, vendors, units and purchase invoices). The link works once and expires after 7 days; registering without an invite still creates a separate account.
- Uploaded invoices and attachments are checked by their content, not by their name or the type the browser sends: only real PDF, JPEG, PNG and WebP files are accepted, and the detected type is the one stored and served (#15).
- Authenticated expense and income CRUD APIs. Amounts are in euros with at most 2 decimal places; quantities and unit prices take up to 4. A value with more decimals is rejected (400) instead of being rounded.
- Per-account data isolation for financial records and categories: the members of a shared account see everything in it, nobody else sees any of it.
- Every expense and income has a **Person** (a member of the account), which defaults to whoever records it and can be changed, e.g. when you record your partner's salary. Each record also shows who created it and when, and who last edited it and when.
- Full change history: every create, edit and delete of expenses, incomes, categories, products, vendors, units and purchase invoices, plus invites and new members, is logged with who did it, when, and the old and new values. The **History** page lists it newest first and filters it by person and by kind of record.
- Units of measure: every new account starts with `un.`, `kg` and `g`, created once at registration; they can be renamed or deleted like any other unit and are not re-created afterwards.
- A category or unit that a catalog product uses can't be deleted; the Categories page says so ("Category is used by catalog products" / "Unit is used by catalog products") instead of a generic conflict error. Change or delete those products first.
- Expense and income categories with one level of subcategories. A category can be marked "Leave out of charts" (on creation or with Edit): its records, and those of its subcategories, are not drawn in the dashboard charts but still count in the totals and the savings balance, e.g. for a one-off balance adjustment.
- Dashboard totals for income, spending, and savings.
- Per-person view: the Expenses and Incomes filters and the dashboard have a **Person** filter (everyone, or one member). On the dashboard it applies to the totals, every chart and the transactions table, and a bar opens its list on the same person. The Person picker and filters appear once the account has a second member.
- Who earned and spent what, side by side (#119): on a shared account the dashboard has a **Per person** table with each member's income, their share of the income, what they spent and what is left, and the account's total. It covers all records, like the totals above it, and always lists everyone, whatever the Person filter says. An account of one doesn't show it.
- Chart views for income, expenses, savings, and date-based grouping.
- The dashboard's Financial Overview chart opens on the current year (the Year filter is filled in, so All data is off); tick All data or press Clear to see every year again. Its filters are never disabled: the field you touch decides what the chart shows. Ticking All data empties the year, month and dates; filling in a year or month unticks All data and empties the dates; filling in a date unticks All data and empties the year and month. The totals and the savings chart always cover all records. A filter you change while the dashboard is still loading its data is kept, and the chart is not redrawn when a later load brings the same records (#103).
- Clickable dashboard bars: an Expense or Income bar opens the Expenses or Incomes page filtered to that bar's day, month or year (both pages read their filters from the address, e.g. `/expenses?dateFrom=2026-08-31&dateTo=2026-10-01` for September 2026).
- Search and filter controls for transaction history; the Expenses, Incomes and dashboard chart filters apply as soon as one changes, with no Apply button. The Subcategory filter names each subcategory's category (`Category / Subcategory`), so subcategories with the same name in different categories can be told apart.
- A record you add shows up in its table straight away: after saving an expense, income, product, vendor, category, unit or purchase invoice, the table goes to the page that holds it, scrolls to it and highlights it for a few seconds; a filter or search that would hide it is cleared, and the "created" message stays.
- Before saving an expense that looks like one already recorded (same person, same date, same amount), the Expenses page asks whether to save it anyway (#100). It only asks: two identical coffees on the same day are real, so you can always save it. It also asks for an expense created from a purchase invoice, e.g. when the bank movement it replaces is still there.
- Creating an expense or income is safe to retry (#101): the Expenses and Incomes forms send a `clientRequestId` (a UUID made for each new record), and if the request reached the server but the answer was lost, sending it again returns the record it already created instead of saving a second one. The id is kept when a save fails and replaced after a save succeeds. This is what the planned offline sync will use to replay queued records safely.
- Saving an expense or income can't send it twice: the form's Create button is disabled from the moment you press it until the server answers (it comes back after an error), so a double-click or a second press on a slow network saves one record (#99).
- Product catalog: each product has a name, an expense category, a unit and an optional default unit price and notes, and shows its purchases per vendor (how many, the last date and the last price paid). Vendors are one per store or branch (name, NIF, location); units are per account.
- Purchase invoices (store, date, file and product lines) linked to catalog products, so prices can be compared per product and store.
- The saved purchase invoices are split into pages like Expenses and Incomes (#107): **Rows** picks 5, 10 (the default), 20 or 50 per page, with **Previous** and **Next**. A purchase invoice you save opens on the page that holds it, highlighted; deleting the last one on a page goes back a page.
- Each saved purchase invoice is one compact row (#108): instead of every line, the Products column shows a summary such as **8 items · €49.29** that expands the lines (quantity, unit price, discount, total and notes) in a row under it, like an invoice on Expenses, and collapses them again.
- Saved purchase invoices show a thumbnail of the receipt (the first page of a PDF) next to the file name (#106). **View** (or a click on the thumbnail) opens it in a popup over the page with its item lines and an **Open in new tab** link; Escape, **Close** or a click outside closes it.
- The same invoice can't be saved twice as a purchase invoice (#17): not the same file (compared by its SHA-256), and not the same ATCUD, so a photo and a PDF of one invoice are caught too. The ATCUD is an optional field on the form, filled in from the import draft. The import draft already says when the file or its ATCUD matches a saved purchase invoice, before you fill in the lines.
- Invoice import drafts: upload a receipt (PDF or photo) and get a draft (merchant and NIF, invoice number and dates, totals and lines) to review before it is saved as a purchase invoice. Files are read on the server with local tools (PDF text extraction, Tesseract OCR); nothing is sent to an external service.
- The import draft reads the invoice's fiscal QR code (#109). Its values are exact, so the issuer NIF, customer NIF, invoice number, date, ATCUD, VAT total and total come from the QR code instead of OCR whenever it can be read; a warning names every value where OCR read something else. The QR code is looked for at several resolutions (`INVOICE_PROCESSING_QR_PDF_DPIS`, 220, 300 and 150 DPI by default), each as scanned and then lightly smoothed, because the speckle of a black-and-white scan often hides it; only the AT fiscal QR code counts (other QR codes and barcodes on the receipt are ignored). When no QR code can be read, the draft says so: every header value then comes from OCR and needs checking.
- The import draft checks its lines (#109): when they don't add up to the invoice total, it needs review and says by how much they differ, and a line that looks like a row of the VAT summary (such as `B 6% 11,41 0,68 12,09`) is flagged instead of passing as a product.
- A purchase invoice keeps the total printed on it (#110): **Invoice total** on the Invoice products form, filled in from the import draft (the fiscal QR code's total when it was read) or typed in. The form shows the sum of the lines, the invoice total and the difference. When they differ by more than €0.01 the server refuses to save, unless you tick **save anyway** and say why; that note is kept with the invoice. An invoice saved without a total is not checked, as before.
- The app remembers how you link the lines read from an invoice to your catalog products, per vendor (#111). When you save a purchase invoice, each line that came from the import draft and is linked to a catalog product teaches it "this text at this vendor is that product" (letter case, spacing, punctuation and the quantity printed before the name don't matter). The next time **Use extracted products** brings in that text for the same vendor, the line is filled in with your product and marked **Linked before**, so you see it and can change it; choosing the vendor after applying the draft does the same. A link you change replaces the old one, and deleting the product or the vendor forgets its links.
- The import draft reads photos of receipts as well as scans (#113). Before OCR, a photo is turned the way the phone was held (its EXIF orientation), the receipt is found against the table and straightened, even when it was photographed turned or at an angle, shadows and uneven light are evened out, and print that is still tilted (a receipt crooked when it was printed or scanned, a curled one) is levelled, within 6 degrees either way: the draft pairs each product with its price by height, so even 2 degrees across a receipt puts the price on the next line. When no edge of the receipt can be found (it fills the photo, or lies on something as light as the paper), the whole photo is read, still turned upright and evened out. Very large photos are shrunk to at most 3200 pixels on the long side first. When the fiscal QR code can't be read from the photo as taken, it is looked for in the straightened receipt. On a phone, **Take photo** on Invoice products opens the camera.
- A receipt read on the AI Invoice Reader can be fixed and saved (#117). After processing, **Fix and save** opens Invoice products with the same file (kept in the browser only long enough to hand it over), where the receipt is read into the import draft and its lines are filled in, ready to correct. The fields the receipt didn't give (vendor, purchase date, invoice total, VAT total) are marked **Not read from the receipt: fill it in** until they are filled. When the vendor's NIF was read but none of your vendors has it, the new-vendor form opens with the NIF and name from the receipt. A purchase invoice also keeps its **VAT total** (optional): filled in from the receipt (the fiscal QR code's when it was read) or typed in, at least 0, with at most 2 decimals and no more than the invoice total.
- Optional local AI stage for invoice processing (`invoice.ai.*`, off by default): the OCR text is sent to an OpenAI-compatible server you run yourself, such as llama.cpp or Ollama. It is experimental: its answer is not used yet (#18).
- Login and register are rate limited per account and per client address (#13).
- Optional demo account (#96): a **Try the demo** button on the login page opens an account full of realistic sample data that anyone can change; every night it is emptied and filled again. See [Demo account](#demo-account).
- Expenses created from a purchase invoice: the expense keeps the invoice, its amount is the invoice total, and the expense list expands to every line bought, with an **Open invoice file** link that shows the scanned image or PDF in a new tab (#104). Such an expense has no category of its own: each item takes the category of its catalog product, and the category filter shows only the matching items and their subtotal. In the lists, all of its categories are shown (largest subtotal first) and, like long descriptions, wrap onto several lines instead of widening the table, so there's no sideways scrolling.
- Invoice PDF reader for local Tesseract OCR and raw text review.
- Portuguese and English UI localization.
- Dark mode (#105): a **Theme** choice in the sidebar (System, Light or Dark). System, the default, follows the phone or PC setting and changes with it. The choice is saved on your login, so it follows you to every device you sign in on, and each member of a shared account has their own. The device also keeps the last choice, so pages open in the right theme straight away (no white flash), including the login page and pages opened offline; a choice made offline is saved to your login the next time the app reaches the server. The dashboard charts and the offline page follow it too, and light mode looks as it did before.
- Phone navigation (#114): on a phone, or any window narrower than 981 pixels, the sidebar becomes a top bar with the app name, its version and a **menu** button, and the bar stays at the top while the page scrolls. The button opens a panel under the bar with every page in one list, so nothing has to be scrolled sideways, plus Language, Theme, Install app and Logout. The button again, Escape or choosing a page closes it, and the page behind doesn't scroll while it is open. The page you are on is marked in the list, and in the PC sidebar too; otherwise the PC sidebar looks as before.
- The installed app updates cleanly after a deploy (#116). Pages link their CSS and JavaScript with the app version (for example `styles.css?v=1.4.2`), so a new release never shows its new page with the styles or scripts saved from the previous one. The version comes from `pom.xml`, the same one shown in the badge, so bump it with every release. In the installed app only, an **Update app** button next to the version badge fetches the newest version straight away: it checks that the server can be reached, lets the new version take over, throws away the saved styles and scripts and reloads. When the server can't be reached it changes nothing, so the app keeps working offline, and says so.
- PWA manifest, service worker, app icons, and offline fallback page. Every page is saved for offline use in English and Portuguese, and a page opened while the server can't be reached is shown in the app's language (the `lang` in the address, otherwise the language you chose), not in the language it was last opened in (#102).
- H2-backed local development profile and PostgreSQL/Flyway production profile.
- Integration and service tests covering authentication, validation, ownership checks, CRUD, categories, localization, and migrations.

## Screenshots

| Dashboard | Expenses |
| --- | --- |
| ![Dashboard](docs/screenshots/dashboard.png) | ![Expenses](docs/screenshots/expenses.png) |

| Categories | Invoice reader (local OCR) |
| --- | --- |
| ![Categories](docs/screenshots/categories.png) | ![Invoice reader](docs/screenshots/invoice-reader.png) |

The screenshots are taken from the local H2 profile with the seeded demo user. To refresh them, start the app and run `npm run screenshots` from `src/test/e2e` (see [Browser tests](#browser-tests)).

## Tech Stack

- Java 21
- Spring Boot 4
- Spring Web MVC
- Spring Security
- Spring Data JPA
- Thymeleaf
- H2 for local development
- PostgreSQL for production
- Flyway database migrations
- Maven Wrapper
- JUnit, Spring MockMvc, Spring Security Test, and Testcontainers
- Vanilla JavaScript, CSS, and PWA APIs

## Architecture

For a deeper technical overview, see [`docs/architecture.md`](docs/architecture.md). It covers the request lifecycle, security model, domain model, invoice extraction pipeline, persistence strategy, PWA/offline behavior, testing approach, and design tradeoffs.

The Domain-Driven Design model lives in [`docs/domain/`](docs/domain/README.md) (ubiquitous language, bounded contexts, aggregates, invariants, assumptions and known deviations). The C4 architecture views (PlantUML) are in [`docs/c4/`](docs/c4/README.md).

## Project Structure

```text
src/main/java/pt/finances/management
  config/       Spring configuration
  controller/   MVC and REST controllers
  dto/          API request and response objects
  entity/       JPA entities
  exception/    Domain and API exceptions
  mapper/       Entity/DTO mapping
  repository/   Spring Data repositories
  security/     JWT and authentication support
  service/      Business logic

src/main/resources
  db/migration/ Flyway migrations for PostgreSQL
  static/       CSS, JavaScript, PWA files, and icons
  templates/    Thymeleaf pages and fragments
```

## Local Development

Prerequisites:

- Java 21
- Maven is optional because the project includes the Maven Wrapper

Run the application with the default H2 setup:

```bash
./mvnw spring-boot:run
```

On Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

Then open:

```text
http://localhost:8080
```

The local profile uses an in-memory H2 database and loads seed data from `schema.sql`, `data.sql` and `seed/dev-catalog.sql`. The catalog seed gives the demo user a ready-made set of expense categories, units, vendors and about 115 products taken from real receipts, so the Products, Vendors and Invoice products pages can be tested right after startup. Tests load `data.sql` only, and production never runs these scripts. In tests Hibernate builds the tables from the entities, so the stored files (purchase invoice documents and expense invoice attachments) declare a 20 MB column length, the same as the upload limit; production uses the Flyway `BYTEA` columns.

The local profile and production share the same JPA session setting: Open Session in View is off in both (`spring.jpa.open-in-view=false`), so data is loaded inside the service transactions and a lazy-loading mistake fails locally the same way it would in production (#6).

Demo login:

```text
Email: test@example.com
Password: TestPassword123!
```

## Running Tests

```bash
./mvnw test
```

On Windows:

```powershell
.\mvnw.cmd test
```

The skipped test is the PostgreSQL/Flyway Testcontainers test when Docker is not available.

### All suites, and the pre-push check

`scripts/verify.sh` decides whether a commit is deployable. It builds the app once, then runs the backend tests (`mvnw verify`), the browser tests (Playwright, against the built JAR on port 18080) and the deploy script tests (`src/test/shell`, plain bash against a fake `pg_dump` and a temporary folder) in parallel, and prints which suite failed with the end of its log. Logs go to `target/verify/`.

```bash
bash scripts/verify.sh
```

A pre-push hook runs the same script and blocks the push if anything fails. Turn it on once per clone (in Git Bash or PowerShell):

```bash
git config core.hooksPath .githooks
```

The hook refuses to run while tracked files have uncommitted changes, because the tests would check those instead of what you're pushing. In an emergency, `git push --no-verify` skips it; CI runs the same script before anything is released, so a skipped hook can't deploy broken code. Docker must be running for the PostgreSQL/Flyway test, and the browser tests need Node.js 18+ (the script installs the npm packages and Chromium on first run).

### Test conventions

Every **unit test** (plain JUnit/Mockito, no Spring context) has **exactly one assert statement**:

- One `assertThat`, `assertThatThrownBy` or Mockito `verify` per test. Asserts inside helper methods the test calls,
  and inside `@BeforeEach`/`@AfterEach`, count too.
- That statement may check one result in one go, e.g.
  `assertThatThrownBy(...).isInstanceOf(X.class).hasMessage("...")` or `extracting(...).containsExactly(...)`.
- Different behaviours get separate tests; the same check over several inputs becomes a `@ParameterizedTest`.

`UnitTestAssertionConventionTest` enforces this on every `mvnw test` and lists the tests that break it.
Spring/MockMvc integration tests, page contract tests (`*ContractTest`) and browser tests check whole flows and are
not covered by the rule.

### Code coverage

Every test run also records coverage with JaCoCo. Open the report after `mvnw test`:

```text
target/site/jacoco/index.html   (HTML, per package/class/line)
target/site/jacoco/jacoco.xml   (machine-readable, for CI or IDE plugins)
```

There is no minimum coverage rule yet; use the report to find untested branches.

### Browser tests

Playwright tests in `src/test/e2e` open the real pages (Products, Categories, Vendors, Invoice products and Expenses) in
Chromium. Every `/api` call is answered by an in-memory mock, so they never read or change your database. They
also fail on any uncaught JavaScript error in the page.

They need Node.js 18+. First time only:

```powershell
cd src\test\e2e
npm install
npx playwright install chromium
```

Then run them:

```powershell
cd src\test\e2e
npm test               # headless; uses the app already running on http://localhost:8080, or starts it with mvnw
npm run test:headed    # watch the browser
npm run report         # open the HTML report of the last run
npm run screenshots    # regenerate docs/screenshots/*.png from the running app
```

Set `E2E_BASE_URL` to test another running instance (for example `http://192.168.1.78`).

### Measuring the import draft

How often is the import draft right? The draft benchmark (#21, #22) answers it with your own receipts: it reads each
receipt with the same code as **Extract draft** and compares the draft with the purchase invoice you saved for it (the
same file, found by its SHA-256). Nothing here leaves your PC: the receipts and the export of your purchase invoices stay
in `invoices/`, and the report in `benchmark-results/`, both ignored by Git.

1. Export your saved purchase invoices from the Pi to `invoices/ground-truth.json` (the query is in
   `docs/benchmark/export-ground-truth.sql`; it reads only and leaves out the demo account):

   ```bash
   sudo -u postgres psql -d mywallet -At -o /tmp/ground-truth.json -f export-ground-truth.sql
   ```

2. Run the benchmark on the receipts in `invoices/treated` (Tesseract and Poppler must be installed):

   ```powershell
   .\mvnw.cmd test -Dtest=DraftBenchmarkRunnerTest -Ddraft.benchmark.enabled=true
   ```

   `-Ddraft.benchmark.limit=20` reads only the first 20 receipts; `-Ddraft.benchmark.input-dir`,
   `-Ddraft.benchmark.ground-truth` and `-Ddraft.benchmark.output-dir` change where it reads and writes.

It writes `benchmark-results/draft-<date-time>/`:

- `REPORT.md`: for the vendor NIF, date and total, how often the draft is right, wrong or empty; how many of the saved
  lines the draft found, how many lines it made up, and how often a found line has the right quantity and unit price;
  the same split by store and by whether the fiscal QR code was read; the receipts with the most missed lines; the
  time per receipt.
- `results.csv`: one row per receipt.
- `lines.csv`: every draft line next to the saved line it matched, which shows how each store's line texts read.

A draft line matches a saved line when their totals are equal to the cent (each saved line is matched once). The
correct total is the sum of the saved lines.

**Photos (#113).** A receipt is found by its SHA-256 first, then by its name without the extension, so a photo named like
the scan of the same receipt (`Image_20260805_0101.jpg` for `Image_20260805_0101.pdf`) is compared with the purchase
invoice saved for the scan. `docs/benchmark/make_photo_set.py` makes such photos from the scans, always the same for the
same seed: the receipt on a table, turned a little and seen at an angle, with uneven light, a soft shadow, a little blur
and JPEG compression, a quarter stored sideways with an EXIF orientation as phones do. They stand in for real photos
until there are enough of those (a receipt imported as a photo is saved with the photo's SHA-256, so it joins the
benchmark by itself). Creases, glare and colour aren't imitated.

```powershell
python docs\benchmark\make_photo_set.py invoices\treated invoices\photos-synthetic   # needs Pillow and NumPy
.\mvnw.cmd test -Dtest=DraftBenchmarkRunnerTest -Ddraft.benchmark.enabled=true -Ddraft.benchmark.input-dir=invoices/photos-synthetic
```

## Production Profile

The production profile is configured in `src/main/resources/application-prod.properties`.

Required environment variables:

```text
SPRING_DATASOURCE_URL
SPRING_DATASOURCE_USERNAME
SPRING_DATASOURCE_PASSWORD
JWT_SECRET
```

Optional environment variables:

```text
SERVER_PORT=8080
SERVER_ADDRESS=127.0.0.1
JWT_EXPIRATION_SECONDS=3600
RATE_LIMIT_ENABLED=true
RATE_LIMIT_LOGIN_FAILURES_PER_ACCOUNT=5
RATE_LIMIT_LOGIN_FAILURES_PER_ADDRESS=20
RATE_LIMIT_LOGIN_WINDOW_MINUTES=15
RATE_LIMIT_REGISTRATIONS_PER_ADDRESS=5
RATE_LIMIT_REGISTRATION_WINDOW_MINUTES=60
INVOICE_OCR_TESSERACT_COMMAND=tesseract
INVOICE_OCR_TESSERACT_LANGUAGES=por+eng
INVOICE_OCR_PDF_DPI=300
INVOICE_OCR_RAW_PDF_MAX_PAGES=10
INVOICE_OCR_RAW_MAX_FILE_SIZE_BYTES=10485760
INVOICE_OCR_TIMEOUT_SECONDS=60
INVOICE_PROCESSING_QR_PDF_DPIS=220,300,150     resolutions tried, in order, to find the fiscal QR code on a PDF page
DEMO_ENABLED=false                            the demo account and its login-page button (#96)
DEMO_RESET_CRON=0 30 4 * * *                  when the demo account is reset (Spring cron, Europe/Lisbon time)
INVOICE_AI_ENABLED=false                      optional local AI stage (experimental, #18)
INVOICE_AI_BASE_URL=http://127.0.0.1:1234     an OpenAI-compatible server you run (llama.cpp, Ollama, ...)
INVOICE_AI_MODEL=local-invoice-extractor
INVOICE_AI_TIMEOUT_SECONDS=60
INVOICE_AI_MAX_TEXT_CHARS=24000
```

`OPENAI_API_KEY`, `OPENAI_INVOICE_MODEL` and `OPENAI_TIMEOUT_SECONDS` are still read, but no feature uses them since
invoice reading moved to local OCR; removing them and the code behind them is #26.

The Invoice Reader page runs local PDF OCR through Tesseract and does not require `OPENAI_API_KEY`. Install the Tesseract command line package and the configured language data on the server before using it.

Run with:

```bash
SPRING_PROFILES_ACTIVE=prod ./mvnw spring-boot:run
```

On Windows PowerShell:

```powershell
$env:SPRING_PROFILES_ACTIVE="prod"
.\mvnw.cmd spring-boot:run
```

Production uses PostgreSQL, validates the JPA schema, disables SQL initialization, and runs Flyway migrations from `classpath:db/migration`.

## API Overview

Authentication:

```text
POST /api/auth/register      optional inviteToken joins the inviter's shared account
POST /api/auth/login
GET  /api/auth/me            includes accountOwner (true for the owner of the shared account) and theme
PUT  /api/auth/me/theme      {"theme": "SYSTEM" | "LIGHT" | "DARK"}; your own theme (#105), answers like /me
POST /api/auth/demo          signs in to the demo account (#96); 404 unless DEMO_ENABLED=true
```

Login and register are rate limited (#13). After 5 failed logins for one account, or 20 from one client address, within
15 minutes, further logins for that account or from that address answer `429 Too Many Requests` with a `Retry-After`
header (seconds) until the oldest counted failure is 15 minutes old; a successful login clears the account's count.
One client address can register 5 times an hour. Failed logins are logged with the account and the address, never
the password. The limits are the `RATE_LIMIT_*` variables above.

The theme is a setting of the signed-in user only: it is `SYSTEM` for a new user, any other value or a missing
`theme` answers `400`, and changing it is not written to the change history (it is not account data).

Shared account:

```text
GET    /api/account/members          the account's members, owner first: id, name, email, accountOwner, you
POST   /api/account/invites          owner only; 201 with id, token, createdAt, expiresAt (the token is shown only here)
GET    /api/account/invites          owner only; pending invites (not used, revoked or expired)
DELETE /api/account/invites/{id}     owner only; revokes a pending invite
```

The invite link is `/login?invite=<token>`. Only a hash of the token is stored. Registering with it:

| Case | Response |
| --- | --- |
| Valid, unused, not expired | `201`; the new user is a member of the inviter's account |
| Unknown, used, revoked or expired token | `400` "This invite link is invalid, already used or expired" |
| A member (not the owner) creates, lists or revokes invites | `403` "Only the account owner can manage invites" |

Change history:

```text
GET /api/history?personId=&entityType=&limit=    newest first; limit defaults to 200, at most 1000
```

Each entry has `id`, `occurredAt`, `action` (`CREATED`, `UPDATED`, `DELETED`), `entityType` (`EXPENSE`, `INCOME`, `CATEGORY`, `PRODUCT`, `VENDOR`, `UNIT`, `PURCHASE_INVOICE`, `INVITE`, `MEMBER`), `entityId`, `entityLabel`, `actorId`, `actorName` and `changes` (a list of `field`, `before`, `after`; only the fields that changed for an update). `personId` keeps the changes made by that member.

Expenses:

```text
GET    /api/expenses
POST   /api/expenses
GET    /api/expenses/{expenseId}
PUT    /api/expenses/{expenseId}
DELETE /api/expenses/{expenseId}
```

**Person and audit.** `POST` and `PUT` on `/api/expenses` and `/api/profits` accept an optional `personId`: a member of the shared account (`400` "Choose a person from this account" otherwise). On create it defaults to the signed-in user; on update leaving it out keeps the current person. Responses carry `personId`, `personName`, `createdById`, `createdByName`, `createdAt`, `updatedById`, `updatedByName` and `updatedAt` (the last three are `null` until the record is edited; an edit that changes nothing doesn't count). Records from before this change have their owner as person and creator and no `createdAt`.

**Safe retries (#101).** `POST /api/expenses` and `POST /api/profits` accept an optional `clientRequestId`: a UUID the client makes for each new record (stored in lower case, unique per account; anything else is a `400`). A request whose `clientRequestId` the account already used returns the record it created (`201`, the same body) and saves nothing, even if the rest of the request differs. This is checked before everything else, so a retry is never asked about as a similar expense (#100) and a retried expense from a purchase invoice isn't a `409`. Two requests with the same new id at the very same moment can still give one of them a generic `409` from the database's unique constraint.

**Similar expense (#100).** `POST /api/expenses` answers `409` with `code: POSSIBLE_DUPLICATE_EXPENSE` (message "A similar expense is already recorded: same person, date and amount") when the account already has an expense for the same person, date and amount, plain or created from a purchase invoice. Send the same request with `"allowDuplicate": true` to save it anyway. Updates are never checked. Error responses carry `code` only for errors a client is expected to handle this way.

**Expense from a purchase invoice.** `POST /api/expenses` accepts an optional `invoiceProductDocumentId`. The expense then keeps a reference to that purchase invoice and its `amount` is replaced by the invoice total, on create and on every update. Expense responses carry an `invoice` object (`documentId`, `vendorName`, `purchaseDate`, `originalFilename`, `total`, `lines`), or `null` for plain expenses.

An expense created from an invoice has **no category** of its own (`category`, `categoryId` and `categoryPath` are `null`; a submitted category is ignored on create and update). Each of its `lines` carries the category of its catalog product (`categoryId`, `parentCategoryId`, `categoryPath`), so every line must be linked to a catalog product before the expense can be created.

**Category (#52).** Every income and every plain expense needs `categoryId`: a category of the account of the matching type (EXPENSE or INCOME). Without it the answer is `400` "Choose a category"; an unknown id or one of another account is `404`, and one of the wrong type is `400`. A category name sent as `category` is ignored, and a category is never created from an expense or income. Responses still carry `category` (the category's name), `categoryId` and `categoryPath`.

| Case | Response |
| --- | --- |
| The invoice doesn't exist or belongs to another user | `404` |
| The invoice already has an expense | `409` "This purchase invoice already has an expense" |
| A line on the invoice isn't linked to a catalog product | `409` "Link every item on this purchase invoice to a product before creating its expense" |
| Deleting a purchase invoice that has an expense | `409` "This purchase invoice is used by an expense. Delete that expense first." |

Purchase invoices:

```text
GET    /api/invoice-products                     each invoice includes total and expenseId (null when none)
POST   /api/invoice-products                     multipart: file, products (JSON array), vendorId, purchaseDate, optional atcud
GET    /api/invoice-products/{documentId}/file
GET    /api/invoice-products/{documentId}/thumbnail  small JPEG (longest side at most 320 px); 204 when no thumbnail can be made
DELETE /api/invoice-products/{documentId}
```

**Thumbnails (#106).** The thumbnail is made on the server each time it is asked for and never stored: the first page of a PDF (PDFBox) or the image, read at a reduced resolution so a huge photo can't fill the memory, turned upright by its EXIF orientation, and shrunk so its longest side is at most 320 px. A file that isn't a readable PDF, JPEG or PNG (e.g. WebP) answers `204` and the page shows a file icon instead. The response has `Cache-Control: private, max-age=86400`, since a saved invoice's file never changes. Another account's document is a `404`, like its file.

**Duplicates (#17).** Each saved purchase invoice keeps the SHA-256 of its file and, when given, its ATCUD (trimmed, upper case, spaces removed; it must look like `ABCD1234-123`; `0` counts as none). Both are unique per account:

| Case | Response |
| --- | --- |
| The same file was already saved as a purchase invoice | `409` "This file was already saved as a purchase invoice (<vendor>, <date>)" |
| A purchase invoice with the same ATCUD was already saved | `409` "A purchase invoice with ATCUD <atcud> was already saved (<vendor>, <date>)" |
| The ATCUD doesn't look like one | `400` "ATCUD must look like ABCD1234-123" |

`POST /api/invoices/import-draft` returns the ATCUD it read (`atcud`, or `null`) and `duplicateOf`: `null`, or the saved purchase invoice with the same file or ATCUD (`documentId`, `vendorName`, `purchaseDate`, `reason`: `SAME_FILE` or `SAME_ATCUD`). Purchase invoices saved before #17 that repeat an earlier file of the same account keep no hash, so they don't block each other; the first of them still blocks new copies.

In the UI, each saved purchase invoice has **Create expense** (opens Expenses with that invoice chosen in *From purchase invoice*) or **View expense** once one exists.

Income:

```text
GET    /api/profits
POST   /api/profits
GET    /api/profits/{profitId}
PUT    /api/profits/{profitId}
DELETE /api/profits/{profitId}
```

Categories:

```text
GET    /api/categories?type=EXPENSE|INCOME     type is optional; any other value is a 400 listing the accepted ones
POST   /api/categories                         name, type, optional parentCategoryId and excludedFromCharts
PUT    /api/categories/{categoryId}
DELETE /api/categories/{categoryId}            409 while a catalog product uses it
```

Units, products and vendors (catalog):

```text
GET    /api/units                              the account's units; never creates any (#53)
POST   /api/units                              name
PUT    /api/units/{unitId}
DELETE /api/units/{unitId}                     409 while a catalog product uses it

GET    /api/products                           each with categoryPath, unitName and purchases per vendor
POST   /api/products                           name, categoryId (an expense category), unitId, optional defaultUnitPrice (up to 4 decimals) and notes
PUT    /api/products/{productId}
DELETE /api/products/{productId}

GET    /api/vendors                            each with purchaseInvoiceCount
POST   /api/vendors                            name, optional nif and location
PUT    /api/vendors/{vendorId}
DELETE /api/vendors/{vendorId}
```

Invoice reading (multipart uploads; only real PDF, JPEG, PNG and WebP files are accepted, #15):

```text
POST /api/invoices/import-draft                 file: a draft to review before saving a purchase invoice
POST /api/invoices/process                      file: the full local pipeline (OCR, fiscal QR data, optional AI stage,
                                                merchant recognition, validation) with a decision and warnings
POST /api/invoices/product-listing              image: OCR text and product lines only (not used by the pages)
```

AI invoice reader:

```text
POST /api/ai/invoice-reader multipart/form-data file=<PDF>
```

Example login request:

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"test@example.com","password":"TestPassword123!"}
```

Example authenticated expense request:

```bash
curl -X POST http://localhost:8080/api/expenses \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <token>" \
  -d w'{"amount":45.90,"date":"2026-07-23","category":"Groceries"}'
```

An expense's optional `invoiceReviewMetadata` (what was confirmed when an invoice was reviewed) must be a JSON object of at most 16 KB; anything else is rejected with 400 (#59).

## What This Demonstrates

- Full-stack Spring Boot application development.
- REST API design with DTO validation and centralized error handling.
- Authentication and authorization using Spring Security and JWT.
- Multi-user data isolation at service and repository boundaries.
- Relational modelling with users, categories, expenses, and income.
- Database migration management with Flyway.
- Integration testing with MockMvc and Testcontainers.
- Server-rendered UI with progressive JavaScript enhancement.
- Internationalization and PWA fundamentals.

## Demo account

To show the app to other people without showing your data, turn on the demo account (#96):

1. On the Pi, add `DEMO_ENABLED=true` to `/etc/my-wallet/my-wallet.env`.
2. `sudo systemctl restart my-wallet`.

The login page then shows **Try the demo**. It signs in to the account `demo@my-wallet.invalid` without a password (the
account has a random password nobody knows, 32 random bytes so it stays inside BCrypt's 72-byte limit, so it can't be
used any other way), and visitors can add, edit and delete
anything in it. The account holds about six months of expenses and incomes up to today, categories with
subcategories, units, three vendors, ten catalog products and two purchase invoices, one of them with its expense.

The demo account is a normal account, so nothing in it is shared with real accounts and nothing from real accounts
shows in it. Every night (04:30, `DEMO_RESET_CRON`) it is emptied and filled again with fresh dates; people who joined it
through an invite link are removed. When the app starts with the demo on and the account doesn't exist yet, it is
created and filled at once.

The reset only deletes rows whose account owner is the demo user, and it refuses to run unless the demo email ends in
`.invalid` (a domain reserved so that no real address can have it) and the demo user owns its account. Turning the demo
off (`DEMO_ENABLED=false`) hides the button and answers `404` on `POST /api/auth/demo`; the account and its data stay
until you turn it on again.

## Access from phones and laptops (Tailscale)

The Raspberry Pi is reached through [Tailscale](https://tailscale.com), at home and away, at a fixed HTTPS address with a real certificate and no router ports open (#85). HTTPS is also what lets the service worker, and so the installed PWA, work on phones.

- The app listens on `127.0.0.1:8080` only (`SERVER_ADDRESS=127.0.0.1` in `/etc/my-wallet/my-wallet.env`), so it is not reachable over plain HTTP from the home network.
- `tailscale serve` publishes it to the tailnet as `https://raspberry.<tailnet>.ts.net` (the Pi's MagicDNS name, with a certificate from Tailscale) and proxies every request to `http://127.0.0.1:8080`. It is tailnet only: Funnel is off, so the app is not on the public internet.
- Every phone or laptop that opens the app runs the Tailscale app, signed in to a tailnet that can reach the Pi.
- Because every request reaches the app from the proxy at `127.0.0.1`, the per-address login and register limits (#13) count all devices together; the per-account limit is the one that tells people apart.

One-time setup on the Pi, with Tailscale installed and signed in, and MagicDNS and HTTPS certificates turned on in the Tailscale admin console (DNS page):

```bash
sudo tailscale serve --bg 8080   # HTTPS on 443 for the tailnet, proxied to http://127.0.0.1:8080
tailscale serve status           # https://raspberry.<tailnet>.ts.net (tailnet only)  |-- / proxy http://127.0.0.1:8080
sudo ss -tlnp | grep 8080        # must show 127.0.0.1:8080, never *:8080 or 0.0.0.0:8080
```

After changing `SERVER_ADDRESS`, restart the app with `sudo systemctl restart my-wallet`; deploys don't touch `/etc/my-wallet/my-wallet.env`.

## Backups

On the Raspberry Pi, `deploy/backup.sh` (run nightly by `my-wallet-backup.timer`) dumps the database to a USB stick and keeps daily copies until Sunday, weekly copies until the first Sunday of the month, and monthly copies for a year; `deploy/deploy.sh` puts its pre-deploy backup there too, so backups add almost no writes to the microSD card. The script refuses to write anywhere but the stick. Setup, checks, a restore test and the full restore procedure are in [`docs/backup-and-restore.md`](docs/backup-and-restore.md).

## Continuous Integration

Every push and pull request to `main` runs `scripts/verify.sh` on GitHub Actions with Temurin JDK 21 and Node 22 (see [`.github/workflows/ci.yml`](.github/workflows/ci.yml)): the same suites as the pre-push hook. The JaCoCo report is uploaded as a build artifact, and the suite logs and Playwright report when something fails. A green push to `main` also publishes the JAR as a GitHub Release, which the Raspberry Pi deploys (see `deploy/`).

## Roadmap

- Replace the hand-written JWT implementation with a standard JWT library.
- Add a `docker-compose.yml` for a one-command PostgreSQL setup.

## License

Released under the [MIT License](LICENSE).
