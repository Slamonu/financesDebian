const {test, expect} = require("../support/test");

// Issue #94: a shared account. The owner invites someone with a one-time link; both see the same records. Every
// expense and income has a Person, says who added and edited it, and the lists can be filtered per person.

const ANA = {id: 2, name: "Ana", email: "ana@example.com", accountOwner: false, you: false};

function shareTheAccount(api) {
    api.state.members.push({...ANA});
}

function addRecords(api) {
    api.state.expenses.push(
        {id: 701, amount: 12.50, date: "2026-10-02", category: "Bebidas", categoryId: 21, description: "Café",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false, personId: 1,
            createdByName: "E2E", createdAt: "2026-10-02T09:30:00Z"},
        {id: 702, amount: 40.00, date: "2026-11-03", category: "Combustível", categoryId: 30, description: "Gasolina",
            invoiceProductDocumentId: null, hasInvoiceAttachment: false, personId: 2,
            createdByName: "Ana", createdAt: "2026-11-03T18:00:00Z", updatedByName: "E2E", updatedAt: "2026-11-04T08:00:00Z"}
    );
    api.state.profits.push(
        {id: 601, amount: 1500.00, date: "2026-10-01", category: "Subsídio de alimentação", categoryId: 11, description: "José",
            personId: 1, createdByName: "E2E"},
        {id: 602, amount: 1200.00, date: "2026-11-01", category: "Subsídio de alimentação", categoryId: 11, description: "Ana",
            personId: 2, createdByName: "E2E"}
    );
}

/** Ids of the rows a table shows, sorted, so the assertions don't depend on the table's order. */
async function shownIds(page, tableBodyId) {
    const ids = await page.locator(`#${tableBodyId} tr[data-record-id]`)
        .evaluateAll(rows => rows.map(row => Number(row.dataset.recordId)));
    return ids.sort((first, second) => first - second);
}

const expenseRow = (page, id) => page.locator(`#expensesTableBody tr[data-record-id="${id}"]`);

test.describe("expenses of a shared account", () => {
    test.beforeEach(async ({page, api}) => {
        shareTheAccount(api);
        addRecords(api);
        await page.goto("/expenses");
        await expect(page.locator("#expensesTableBody tr[data-record-id]")).toHaveCount(2);
    });

    test("each row says whose it is and who added and edited it", async ({page}) => {
        const person = expenseRow(page, 702).locator(".record-person-cell");

        await expect(person.locator(".record-person")).toHaveText("Ana");
        await expect(person.locator(".record-audit")).toHaveText([/^Added by Ana · /, /^Edited by E2E · /]);
    });

    test("a new expense is for the signed-in user unless another person is chosen", async ({page}) => {
        await expect(page.locator("#expensePersonSelect")).toBeVisible();
        await expect(page.locator("#expensePersonSelect")).toHaveValue("1");
        await expect(page.locator("#expensePersonSelect option")).toHaveText(["E2E (you)", "Ana"]);
    });

    test("the chosen person is sent with the new expense", async ({page, api}) => {
        await page.locator("#expenseAmount").fill("9.90");
        await page.locator("#expenseDate").fill("2026-11-05");
        await page.locator("#expenseCategorySelect").selectOption("6");
        await page.locator("#expensePersonSelect").selectOption("2");
        await page.locator('#expenseForm [type="submit"]').click();

        await expect.poll(() => api.requestsTo("POST", "/api/expenses").length).toBe(1);
        expect(api.requestsTo("POST", "/api/expenses")[0].body).toMatchObject({amount: 9.9, personId: 2});
    });

    test("the Person filter shows only that person's expenses and their total", async ({page}) => {
        await page.locator("#expenseFilterPersonSelect").selectOption("2");

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702]);
        await expect(page.locator("#expensesTableTotal")).toHaveText("€40.00");
    });

    test("Clear shows everyone's expenses again", async ({page}) => {
        await page.locator("#expenseFilterPersonSelect").selectOption("2");
        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([702]);

        await page.locator('#expenseFilterForm [type="reset"]').click();

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([701, 702]);
    });

    test("Edit can change the person", async ({page, api}) => {
        await expenseRow(page, 701).locator("[data-record-edit]").click();
        await expenseRow(page, 701).locator("[data-edit-person]").selectOption("2");
        await expenseRow(page, 701).locator("[data-record-save]").click();

        await expect.poll(() => api.requestsTo("PUT", "/api/expenses/701").length).toBe(1);
        expect(api.requestsTo("PUT", "/api/expenses/701")[0].body).toMatchObject({personId: 2});
    });

    test("the list opens on a person from the address, as a dashboard bar does", async ({page}) => {
        await page.goto("/expenses?personFilter=1");

        await expect.poll(() => shownIds(page, "expensesTableBody")).toEqual([701]);
    });
});

test.describe("incomes of a shared account", () => {
    test("the Person filter shows only that person's incomes", async ({page, api}) => {
        shareTheAccount(api);
        addRecords(api);
        await page.goto("/incomes");
        await expect(page.locator("#profitsTableBody tr[data-record-id]")).toHaveCount(2);

        await page.locator("#profitFilterPersonSelect").selectOption("2");

        await expect.poll(() => shownIds(page, "profitsTableBody")).toEqual([602]);
    });
});

/** The periods (x-axis labels) a dashboard chart currently shows. */
function labelsOf(page, containerId) {
    return page.evaluate(id => {
        const canvas = document.querySelector(`#${id} canvas`);
        const chart = canvas ? window.Chart.getChart(canvas) : null;
        return chart ? [...chart.data.labels] : [];
    }, containerId);
}

test.describe("dashboard of a shared account", () => {
    test.beforeEach(async ({page, api}) => {
        shareTheAccount(api);
        addRecords(api);
        await page.goto("/dashboard");
        await expect(page.locator("#dashboardPersonFilter")).toBeVisible();
        // The overview chart opens on the current year; Clear shows every year.
        await page.locator('#financeChartFilters [type="reset"]').click();
        await expect.poll(() => labelsOf(page, "financeChart")).toEqual(["2026-10", "2026-11"]);
    });

    test("everyone's records count until a person is chosen", async ({page}) => {
        await expect(page.locator("#totalExpenses")).toHaveText("€52.50");
        await expect(page.locator("#totalProfits")).toHaveText("€2,700.00");
    });

    test("the Person filter narrows the totals", async ({page}) => {
        await page.locator("#dashboardPersonFilter").selectOption("2");

        await expect(page.locator("#totalExpenses")).toHaveText("€40.00");
        await expect(page.locator("#totalProfits")).toHaveText("€1,200.00");
        await expect(page.locator("#netSavings")).toHaveText("€1,160.00");
    });

    test("the Person filter narrows the transactions table", async ({page}) => {
        await page.locator("#dashboardPersonFilter").selectOption("2");

        await expect(page.locator("#transactionsTableBody tr")).toHaveCount(2);
        await expect(page.locator("#transactionsTableBody .record-person")).toHaveText(["Ana", "Ana"]);
    });

    test("the Person filter narrows the charts", async ({page}) => {
        await page.locator("#dashboardPersonFilter").selectOption("2");

        await expect.poll(() => labelsOf(page, "financeChart")).toEqual(["2026-11"]);
        await expect.poll(() => labelsOf(page, "monthlyExpenseChart")).toEqual(["2026-11"]);
    });

    test("Everyone brings every record back", async ({page}) => {
        await page.locator("#dashboardPersonFilter").selectOption("2");
        await expect.poll(() => labelsOf(page, "financeChart")).toEqual(["2026-11"]);

        await page.locator("#dashboardPersonFilter").selectOption("");

        await expect.poll(() => labelsOf(page, "financeChart")).toEqual(["2026-10", "2026-11"]);
        await expect(page.locator("#totalExpenses")).toHaveText("€52.50");
    });
});

/** The Per person table's rows, cell by cell. */
function breakdownRows(page, sectionId) {
    return page.locator(`#${sectionId} tr`).evaluateAll(rows =>
        rows.map(row => [...row.cells].map(cell => cell.textContent.trim())));
}

test.describe("who earned and spent what (#119)", () => {
    const EACH = [
        ["E2E (you)", "€1,500.00", "55.6%", "€12.50", "€1,487.50"],
        ["Ana", "€1,200.00", "44.4%", "€40.00", "€1,160.00"]
    ];

    test("the dashboard puts every member side by side", async ({page, api}) => {
        shareTheAccount(api);
        addRecords(api);
        await page.goto("/dashboard");

        await expect(page.locator("#personBreakdown")).toBeVisible();
        await expect.poll(() => breakdownRows(page, "personBreakdownTableBody")).toEqual(EACH);
    });

    test("the last row is the account's total", async ({page, api}) => {
        shareTheAccount(api);
        addRecords(api);
        await page.goto("/dashboard");

        await expect.poll(() => breakdownRows(page, "personBreakdownTableFoot"))
            .toEqual([["Total", "€2,700.00", "100%", "€52.50", "€2,647.50"]]);
    });

    test("the Person filter doesn't change it", async ({page, api}) => {
        shareTheAccount(api);
        addRecords(api);
        await page.goto("/dashboard");
        await expect(page.locator("#totalProfits")).toHaveText("€2,700.00");

        await page.locator("#dashboardPersonFilter").selectOption("2");

        await expect(page.locator("#totalProfits")).toHaveText("€1,200.00");
        expect(await breakdownRows(page, "personBreakdownTableBody")).toEqual(EACH);
    });

    test("there is no share while nobody has an income", async ({page, api}) => {
        shareTheAccount(api);
        api.state.profits.length = 0;
        await page.goto("/dashboard");

        await expect(page.locator('#personBreakdownTableBody tr[data-person-id="2"] td').nth(1)).toHaveText("–");
    });

    test("an account of one doesn't show it", async ({page, api}) => {
        addRecords(api);
        await page.goto("/dashboard");
        await expect(page.locator("#totalProfits")).toHaveText("€2,700.00");

        await expect(page.locator("#personBreakdownTableFoot tr")).toHaveCount(1);
        await expect(page.locator("#personBreakdown")).toBeHidden();
    });
});

test.describe("an account of one", () => {
    test("shows no Person picker or filter", async ({page, api}) => {
        addRecords(api);
        await page.goto("/expenses");
        await expect(page.locator("#expensesTableBody tr[data-record-id]")).toHaveCount(2);

        await expect(page.locator("#expensePersonSelect")).toBeHidden();
        await expect(page.locator("#expenseFilterPersonSelect")).toBeHidden();
    });

    test("doesn't send a person with a new expense", async ({page, api}) => {
        await page.goto("/expenses");
        await expect(page.locator("#expenseCategorySelect option")).not.toHaveCount(1);
        await page.locator("#expenseAmount").fill("9.90");
        await page.locator("#expenseDate").fill("2026-11-05");
        await page.locator("#expenseCategorySelect").selectOption("6");
        await page.locator('#expenseForm [type="submit"]').click();

        await expect.poll(() => api.requestsTo("POST", "/api/expenses").length).toBe(1);
        expect(api.requestsTo("POST", "/api/expenses")[0].body).not.toHaveProperty("personId");
    });
});

test.describe("account page", () => {
    test("lists the members, owner first, with the signed-in one marked", async ({page, api}) => {
        shareTheAccount(api);
        await page.goto("/account");

        await expect(page.locator("#accountMembersTableBody tr")).toHaveText([/E2E\s*you\s*e2e@example.com\s*Owner/, /Ana\s*ana@example.com\s*Member/]);
    });

    test("the owner creates an invite link that opens the sign-up with the invite", async ({page}) => {
        await page.goto("/account");
        await page.locator("#createInvite").click();

        await expect(page.locator("#newInviteLink")).toHaveValue(/\/login\?invite=token-\d+$/);
        await expect(page.locator("#accountInvitesTableBody tr[data-invite-id]")).toHaveCount(1);
    });

    test("the owner can revoke a pending invite", async ({page, api}) => {
        api.state.invites.push({id: 77, createdAt: "2026-12-01T10:00:00Z", expiresAt: "2026-12-08T10:00:00Z"});
        await page.goto("/account");
        await expect(page.locator("#accountInvitesTableBody tr[data-invite-id]")).toHaveCount(1);
        page.once("dialog", dialog => dialog.accept());

        await page.locator('[data-revoke-invite="77"]').click();

        await expect(page.locator("#accountInvitesTableBody")).toHaveText("No pending invites.");
        expect(api.requestsTo("DELETE", "/api/account/invites/77")).toHaveLength(1);
    });

    test("a member sees the members but cannot invite", async ({page, api}) => {
        api.state.members = [
            {id: 1, name: "José", email: "jose@example.com", accountOwner: true, you: false},
            {...ANA, you: true}
        ];
        await page.goto("/account");
        await expect(page.locator("#accountMembersTableBody tr")).toHaveCount(2);

        await expect(page.locator("#accountInvitesPanel")).toBeHidden();
        await expect(page.locator("#accountMemberNote")).toBeVisible();
        expect(api.requestsTo("GET", "/api/account/invites")).toHaveLength(0);
    });
});

test.describe("history page", () => {
    test.beforeEach(async ({api}) => {
        shareTheAccount(api);
        api.state.history.push(
            {id: 3, occurredAt: "2026-11-04T08:00:00Z", action: "UPDATED", entityType: "EXPENSE", entityId: 702,
                entityLabel: "2026-11-03 · Gasolina", actorId: 1, actorName: "E2E",
                changes: [{field: "amount", before: "35.00", after: "40.00"}]},
            {id: 2, occurredAt: "2026-11-03T18:00:00Z", action: "CREATED", entityType: "EXPENSE", entityId: 702,
                entityLabel: "2026-11-03 · Gasolina", actorId: 2, actorName: "Ana",
                changes: [{field: "amount", before: null, after: "35.00"}]},
            {id: 1, occurredAt: "2026-11-01T10:00:00Z", action: "CREATED", entityType: "MEMBER", entityId: 2,
                entityLabel: "Ana", actorId: 2, actorName: "Ana",
                changes: [{field: "name", before: null, after: "Ana"}]}
        );
    });

    test("lists who did what and the values before and after, newest first", async ({page}) => {
        await page.goto("/history");

        const rows = page.locator("#historyTableBody tr[data-history-id]");
        await expect(rows).toHaveCount(3);
        await expect(rows.nth(0)).toContainText("E2E");
        await expect(rows.nth(0)).toContainText("Expense · changed");
        await expect(rows.nth(0)).toContainText("2026-11-03 · Gasolina");
        await expect(rows.nth(0).locator(".history-changes li")).toHaveText(/Amount\s*35\.00\s*→\s*40\.00/);
        await expect(rows.nth(2)).toContainText("Member · created");
    });

    test("filters by who did it", async ({page, api}) => {
        await page.goto("/history");
        await expect(page.locator("#historyTableBody tr[data-history-id]")).toHaveCount(3);

        await page.locator("#historyPersonFilter").selectOption("2");

        await expect(page.locator("#historyTableBody tr[data-history-id]")).toHaveCount(2);
        expect(api.requests.some(request => request.path === "/api/history" && request.method === "GET")).toBe(true);
    });

    test("filters by kind of record", async ({page}) => {
        await page.goto("/history");
        await expect(page.locator("#historyTableBody tr[data-history-id]")).toHaveCount(3);

        await page.locator("#historyTypeFilter").selectOption("MEMBER");

        await expect(page.locator("#historyTableBody tr[data-history-id]")).toHaveCount(1);
    });
});

test.describe("invite link", () => {
    test("opens Create account with a note and registers into the shared account", async ({page}) => {
        // Not signed in when the invite link is opened; the dashboard it leads to is not under test here.
        await page.addInitScript(() => {
            if (window.location.search.includes("invite=")) {
                window.localStorage.clear();
            }
        });
        await page.route("**/dashboard", route => route.fulfill({status: 200, contentType: "text/html", body: "<p>Dashboard</p>"}));
        let registration = null;
        await page.route("**/api/auth/register", route => {
            registration = JSON.parse(route.request().postData());
            return route.fulfill({
                status: 201,
                contentType: "application/json",
                body: JSON.stringify({accessToken: "e2e-token", tokenType: "Bearer",
                    user: {id: 2, name: "Ana", email: "ana@example.com", role: "ROLE_USER", accountOwner: false}})
            });
        });
        await page.goto("/login?invite=abc123");

        await expect(page.locator("#registerPanel")).toBeVisible();
        await expect(page.locator("#inviteNotice")).toBeVisible();

        await page.locator("#registerName").fill("Ana");
        await page.locator("#registerEmail").fill("ana@example.com");
        await page.locator("#registerPassword").fill("StrongPassword123!");
        await page.locator('#registerAccountForm [type="submit"]').click();

        await expect(page).toHaveURL(/\/dashboard$/);
        expect(registration).toMatchObject({name: "Ana", inviteToken: "abc123"});
    });
});
