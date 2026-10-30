// Shared Playwright fixtures:
// - `api`: an in-memory, stateful mock of /api/** seeded with support/fixtures.js; records every request.
// - a signed-in session (token in localStorage) so the pages skip the login redirect.
// - every test fails if the page throws an uncaught error or unhandled promise rejection.

const base = require("@playwright/test");
const {referenceData} = require("./fixtures");

const MINIMAL_PDF = Buffer.from(
    "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj 2 0 obj<</Type/Pages/Count 0/Kids[]>>endobj\n" +
    "trailer<</Root 1 0 R>>\n%%EOF\n"
);

class MockApi {
    constructor(data) {
        this.state = data;
        this.requests = [];
        this.nextId = 1000;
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
            "invoice-products": {items: this.state.invoiceDocuments, view: item => item}
        }[resource];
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

        if (resource === "auth" && id === "me") {
            return json(route, {id: 1, email: "e2e@example.com", name: "E2E", role: "ROLE_USER"});
        }
        const collection = this.collection(resource);
        if (!collection) {
            return json(route, {message: `Not mocked: ${method} ${url.pathname}`}, 404);
        }
        if (resource === "invoice-products" && sub === "file") {
            return route.fulfill({status: 200, contentType: "application/pdf", body: MINIMAL_PDF});
        }
        if (method === "GET" && !id) {
            return json(route, collection.items.map(collection.view));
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
