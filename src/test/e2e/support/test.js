// Shared Playwright fixtures:
// - `api`: an in-memory, stateful mock of /api/** seeded with support/fixtures.js; records every request.
// - a signed-in session (token in localStorage) so the pages skip the login redirect.
// - every test fails if the page throws an uncaught error or unhandled promise rejection.

const base = require("@playwright/test");
const {referenceData} = require("./fixtures");

/** A 1x1 PNG: what the mock answers for a purchase invoice's thumbnail (#106). */
const TINY_PNG = Buffer.from(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==", "base64"
);

const MINIMAL_PDF = Buffer.from(
    "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj 2 0 obj<</Type/Pages/Count 0/Kids[]>>endobj\n" +
    "trailer<</Root 1 0 R>>\n%%EOF\n"
);

class MockApi {
    constructor(data) {
        this.state = data;
        this.requests = [];
        this.nextId = 1000;
        // The signed-in user, as /api/auth/me answers; their theme is saved with PUT /api/auth/me/theme (#105).
        this.me = {id: 1, email: "e2e@example.com", name: "E2E", role: "ROLE_USER", accountOwner: true, theme: "SYSTEM"};
    }

    /** Requests with the given method whose path starts with `pathPrefix`, e.g. ("PUT", "/api/products/"). */
    requestsTo(method, pathPrefix) {
        return this.requests.filter(request => request.method === method && request.path.startsWith(pathPrefix));
    }

    categoryView(category) {
        const parent = this.state.categories.find(item => item.id === category.parentCategoryId);
        return {
            ...category,
            parentCategoryName: parent ? parent.name : null,
            categoryPath: parent ? `${parent.name} / ${category.name}` : category.name
        };
    }

    productView(product) {
        const category = this.state.categories.find(item => item.id === product.categoryId);
        const unit = this.state.units.find(item => item.id === product.unitId);
        const view = category ? this.categoryView(category) : null;
        return {
            ...product,
            categoryName: view ? view.name : null,
            categoryPath: view ? view.categoryPath : null,
            unitName: unit ? unit.name : null,
            purchases: product.purchases || []
        };
    }

    collection(resource) {
        return {
            categories: {items: this.state.categories, view: item => this.categoryView(item)},
            units: {items: this.state.units, view: item => item},
            vendors: {items: this.state.vendors, view: item => item},
            products: {items: this.state.products, view: item => this.productView(item)},
            "invoice-products": {items: this.state.invoiceDocuments, view: item => this.invoiceDocumentView(item)},
            expenses: {items: this.state.expenses, view: item => this.expenseView(item)},
            profits: {items: this.state.profits, view: item => this.personView(item)}
        }[resource];
    }

    /** Like the server: an expense or income carries its Person's name (#94). */
    personView(record) {
        const person = this.state.members.find(member => member.id === record.personId);
        return person ? {...record, personName: person.name} : record;
    }

    /**
     * Shared account (#94): GET /api/account/members; GET, POST and DELETE /api/account/invites; GET /api/history
     * (filtered by personId and entityType like the server).
     */
    handleAccount(route, method, id, sub, url) {
        if (id === "members" && method === "GET") {
            return json(route, this.state.members);
        }
        if (id === "invites" && method === "GET" && !sub) {
            return json(route, this.state.invites);
        }
        if (id === "invites" && method === "POST" && !sub) {
            const invite = {id: this.nextId++, createdAt: "2026-12-05T15:00:00Z", expiresAt: "2026-12-12T15:00:00Z"};
            this.state.invites.unshift(invite);
            return json(route, {...invite, token: `token-${invite.id}`}, 201);
        }
        if (id === "invites" && method === "DELETE" && sub) {
            this.state.invites = this.state.invites.filter(invite => String(invite.id) !== sub);
            return route.fulfill({status: 204});
        }
        return json(route, {message: `Not mocked: ${method} ${url.pathname}`}, 404);
    }

    history(url) {
        const personId = url.searchParams.get("personId");
        const entityType = url.searchParams.get("entityType");
        return this.state.history.filter(entry => (!personId || String(entry.actorId) === personId)
            && (!entityType || entry.entityType === entityType));
    }

    /** Like the server: each saved purchase invoice reports its total and the expense created from it. */
    invoiceDocumentView(document) {
        const expense = this.state.expenses.find(item => item.invoiceProductDocumentId === document.id);
        return {...document, total: invoiceTotal(document), expenseId: expense ? expense.id : null};
    }

    /**
     * Like the server: an expense created from a purchase invoice carries the invoice header and lines (#87),
     * has no category of its own, and each line carries its catalog product's category (#88).
     */
    expenseView(expense) {
        const document = this.state.invoiceDocuments.find(item => item.id === expense.invoiceProductDocumentId);
        const category = document ? null : this.state.categories.find(item => item.id === expense.categoryId);
        return {
            ...this.personView(expense),
            category: document ? null : (category ? category.name : expense.category),
            categoryId: document ? null : expense.categoryId,
            categoryPath: document ? null : (category ? this.categoryView(category).categoryPath : expense.category),
            parentCategoryId: category ? category.parentCategoryId : null,
            invoice: document ? {
                documentId: document.id,
                vendorName: document.vendorName,
                purchaseDate: document.purchaseDate,
                originalFilename: document.originalFilename,
                total: invoiceTotal(document),
                lines: (document.products || []).map(line => this.invoiceLineView(line))
            } : null
        };
    }

    /** An invoice line on an expense, with the category of the catalog product it is linked to. */
    invoiceLineView(line) {
        const product = this.state.products.find(item => item.id === line.productId);
        const category = product ? this.state.categories.find(item => item.id === product.categoryId) : null;
        return {
            ...line,
            categoryId: category ? category.id : null,
            parentCategoryId: category ? category.parentCategoryId : null,
            categoryPath: category ? this.categoryView(category).categoryPath : null
        };
    }

    /** POST /api/expenses with invoiceProductDocumentId: amount becomes the invoice total; one expense per invoice. */
    createExpense(body) {
        const documentId = body.invoiceProductDocumentId;
        if (documentId == null) {
            return {status: 201, item: {id: this.nextId++, ...body}};
        }
        const document = this.state.invoiceDocuments.find(item => item.id === documentId);
        if (!document) {
            return {status: 404, item: {message: "Purchase invoice not found"}};
        }
        if (this.state.expenses.some(item => item.invoiceProductDocumentId === documentId)) {
            return {status: 409, item: {message: "This purchase invoice already has an expense"}};
        }
        if ((document.products || []).some(line => line.productId == null)) {
            return {status: 409, item: {message: "Link every item on this purchase invoice to a product before creating its expense"}};
        }
        return {
            status: 201,
            item: {id: this.nextId++, ...body, amount: invoiceTotal(document), category: null, categoryId: null}
        };
    }

    async handle(route) {
        const request = route.request();
        const url = new URL(request.url());
        const method = request.method();
        const [resource, id, sub] = url.pathname.replace(/^\/api\//, "").split("/");
        const raw = request.postData();
        let body = null;
        try {
            body = raw ? JSON.parse(raw) : null;
        } catch {
            body = null; // multipart upload
        }
        this.requests.push({method, path: url.pathname, body, raw});

        if (resource === "auth" && id === "me" && sub === "theme" && method === "PUT") {
            if (!["SYSTEM", "LIGHT", "DARK"].includes(body && body.theme)) {
                return json(route, {message: "Choose a theme"}, 400);
            }
            this.me = {...this.me, theme: body.theme};
            return json(route, this.me);
        }
        if (resource === "auth" && id === "me") {
            return json(route, this.me);
        }
        if (resource === "account") {
            return this.handleAccount(route, method, id, sub, url);
        }
        if (resource === "history" && method === "GET") {
            return json(route, this.history(url));
        }
        const collection = this.collection(resource);
        if (!collection) {
            return json(route, {message: `Not mocked: ${method} ${url.pathname}`}, 404);
        }
        // A document with `hasThumbnail: false` has none, like a WebP on the server (#106).
        if (resource === "invoice-products" && sub === "thumbnail") {
            const item = collection.items.find(document => String(document.id) === id);
            if (!item) {
                return json(route, {message: "Not found"}, 404);
            }
            return item.hasThumbnail === false
                ? route.fulfill({status: 204})
                : route.fulfill({status: 200, contentType: "image/png", body: TINY_PNG});
        }
        if (resource === "invoice-products" && sub === "file") {
            return route.fulfill({status: 200, contentType: "application/pdf", body: MINIMAL_PDF});
        }
        if (method === "GET" && !id) {
            return json(route, collection.items.map(collection.view));
        }
        if (resource === "expenses" && method === "POST" && !id) {
            const {status, item} = this.createExpense(body || {});
            if (status !== 201) {
                return json(route, item, status);
            }
            collection.items.push(item);
            return json(route, collection.view(item), 201);
        }
        if (method === "POST" && !id) {
            const item = resource === "invoice-products" ? this.invoiceDocumentFromUpload(raw) : {id: this.nextId++, ...body};
            collection.items.push(item);
            return json(route, collection.view(item), 201);
        }
        const index = collection.items.findIndex(item => String(item.id) === id);
        if (index < 0) {
            return json(route, {message: "Not found"}, 404);
        }
        if (method === "PUT") {
            collection.items[index] = {...collection.items[index], ...body};
            return json(route, collection.view(collection.items[index]));
        }
        if (method === "DELETE") {
            if (resource === "invoice-products" && this.state.expenses.some(item => String(item.invoiceProductDocumentId) === id)) {
                return json(route, {message: "This purchase invoice is used by an expense. Delete that expense first."}, 409);
            }
            collection.items.splice(index, 1);
            return route.fulfill({status: 204});
        }
        return json(route, {message: `Not mocked: ${method} ${url.pathname}`}, 404);
    }

    invoiceDocumentFromUpload(raw) {
        const fields = multipartFields(raw || "");
        const vendor = this.state.vendors.find(item => String(item.id) === fields.vendorId);
        const lines = JSON.parse(fields.products || "[]");
        return {
            id: this.nextId++,
            originalFilename: "upload.pdf",
            contentType: "application/pdf",
            sizeBytes: 100,
            uploadedAt: new Date().toISOString(),
            vendorId: vendor ? vendor.id : null,
            vendorName: vendor ? vendor.name : null,
            purchaseDate: fields.purchaseDate || null,
            productCount: lines.length,
            products: lines.map((line, index) => ({id: 9100 + index, productId: null, ...line}))
        };
    }
}

function invoiceTotal(document) {
    const cents = (document.products || []).reduce((sum, line) => sum + Math.round(Number(line.totalPrice) * 100), 0);
    return cents / 100;
}

/** Text fields of a multipart/form-data body, keyed by field name (file parts are skipped). */
function multipartFields(raw) {
    const fields = {};
    const pattern = /name="([^"]+)"(?:; filename="[^"]*")?\r?\n(?:Content-Type: [^\r\n]+\r?\n)?\r?\n([\s\S]*?)\r?\n--/g;
    let match;
    while ((match = pattern.exec(raw)) !== null) {
        if (!/filename=/.test(match[0])) {
            fields[match[1]] = match[2];
        }
    }
    return fields;
}

function json(route, body, status = 200) {
    return route.fulfill({status, contentType: "application/json", body: JSON.stringify(body)});
}

const test = base.test.extend({
    // auto: every test is signed in and talks to the mock, even when it does not use `api` directly.
    api: [async ({page}, use) => {
        const api = new MockApi(referenceData());
        await page.addInitScript(() => {
            window.localStorage.setItem("finance.jwt", "e2e-token");
            window.localStorage.setItem("finance.user", JSON.stringify({id: 1, email: "e2e@example.com", name: "E2E"}));
        });
        await page.route("**/api/**", route => api.handle(route));
        await use(api);
    }, {auto: true}],
    pageErrors: [async ({page}, use) => {
        const errors = [];
        page.on("pageerror", error => errors.push(error.message));
        await use(errors);
        base.expect(errors, "uncaught errors in the page").toEqual([]);
    }, {auto: true}]
});

module.exports = {test, expect: base.expect, multipartFields, MINIMAL_PDF};
