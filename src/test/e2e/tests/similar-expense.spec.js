const {test, expect} = require("../support/test");

// Issue #100: when the server answers that a similar expense (same person, date and amount) is already recorded,
// the Expenses page asks whether to save it anyway and, if so, sends it again with allowDuplicate: true.
// The mock API gives the first record created in a test the id 1000.

const NEW_ID = 1000;
const POSSIBLE_DUPLICATE = {
    status: 409,
    error: "Conflict",
    code: "POSSIBLE_DUPLICATE_EXPENSE",
    message: "A similar expense is already recorded: same person, date and amount"
};

/** The first POST /api/expenses answers "possible duplicate"; later ones reach the mock API. Returns their bodies. */
async function answerFirstPostAsPossibleDuplicate(page) {
    const posts = [];
    await page.route("**/api/expenses", route => {
        if (route.request().method() !== "POST") {
            return route.fallback();
        }
        posts.push(route.request().postDataJSON());
        return posts.length === 1
            ? route.fulfill({status: 409, contentType: "application/json", body: JSON.stringify(POSSIBLE_DUPLICATE)})
            : route.fallback();
    });
    return posts;
}

async function createCoffee(page) {
    await page.locator("#expenseAmount").fill("0.80");
    await page.locator("#expenseDate").fill("2026-12-08");
    await page.locator("#expenseCategorySelect").selectOption("6");
    await page.locator("#expenseDescription").fill("Café");
    await page.locator('#expenseForm [type="submit"]').click();
}

test.beforeEach(async ({page}) => {
    await page.goto("/expenses");
});

test("asks before saving an expense like one already recorded", async ({page}) => {
    await answerFirstPostAsPossibleDuplicate(page);
    // The box blocks the page, so it is answered by a handler registered before the click (#103), never after
    // awaiting the click: when the 409 comes back quickly, the click would not finish until the box is answered.
    const questions = [];
    page.once("dialog", dialog => {
        questions.push({type: dialog.type(), message: dialog.message()});
        return dialog.dismiss();
    });

    await createCoffee(page);

    await expect.poll(() => questions).toEqual([{
        type: "confirm",
        message: "An expense with this amount and date is already recorded for this person. Save it anyway?"
    }]);
});

test("saving anyway sends it again with allowDuplicate and shows it", async ({page}) => {
    const posts = await answerFirstPostAsPossibleDuplicate(page);
    page.once("dialog", dialog => dialog.accept());

    await createCoffee(page);

    await expect(page.locator(`#expensesTableBody tr[data-record-id="${NEW_ID}"]`)).toBeVisible();
    await expect(page.locator("#financeRecordsStatus")).toHaveText("Expense created.");
    expect(posts).toHaveLength(2);
    expect(posts[0].allowDuplicate).toBeUndefined();
    expect(posts[1]).toEqual(expect.objectContaining({amount: 0.8, description: "Café", allowDuplicate: true}));
});

test("not saving it sends nothing more and says it wasn't saved", async ({page}) => {
    const posts = await answerFirstPostAsPossibleDuplicate(page);
    page.once("dialog", dialog => dialog.dismiss());

    await createCoffee(page);

    await expect(page.locator("#financeRecordsStatus")).toHaveText("Not saved: a similar expense is already recorded.");
    expect(posts).toHaveLength(1);
    await expect(page.locator("#expenseAmount")).toHaveValue("0.80");
});

test("other conflicts are shown without asking", async ({page}) => {
    let asked = false;
    page.on("dialog", dialog => {
        asked = true;
        return dialog.dismiss();
    });
    await page.route("**/api/expenses", route => route.request().method() === "POST"
        ? route.fulfill({status: 409, contentType: "application/json", body: JSON.stringify({status: 409, message: "Something else"})})
        : route.fallback());

    await createCoffee(page);

    await expect(page.locator("#financeRecordsStatus")).toHaveText("Something else");
    expect(asked).toBe(false);
});
