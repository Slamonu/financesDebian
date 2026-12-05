// Fixed reference data served by the mocked API. Each test gets its own deep copy.

const categories = [
    {id: 6, name: "Supermercado", type: "EXPENSE", parentCategoryId: null},
    {id: 20, name: "Frutas e legumes", type: "EXPENSE", parentCategoryId: 6},
    {id: 21, name: "Bebidas", type: "EXPENSE", parentCategoryId: 6},
    {id: 3, name: "Transporte", type: "EXPENSE", parentCategoryId: null},
    {id: 30, name: "Combustível", type: "EXPENSE", parentCategoryId: 3},
    {id: 40, name: "Eletrónica e eletrodomésticos", type: "EXPENSE", parentCategoryId: null},
    {id: 41, name: "Acessórios eletrónicos", type: "EXPENSE", parentCategoryId: 40},
    {id: 8, name: "Reembolsos", type: "INCOME", parentCategoryId: null},
    {id: 12, name: "Reembolso de compras", type: "INCOME", parentCategoryId: 8},
    {id: 11, name: "Subsídio de alimentação", type: "INCOME", parentCategoryId: null}
];

const units = [
    {id: 1, name: "un."},
    {id: 2, name: "kg"},
    {id: 4, name: "l"}
];

const vendors = [
    {id: 10, name: "Mercadona Paços de Ferreira", nif: "514038942", location: "Paços de Ferreira", purchaseInvoiceCount: 2},
    {id: 20, name: "Lidl Penafiel", nif: "503340855", location: "Penafiel", purchaseInvoiceCount: 0},
    {id: 30, name: "Repsol Makro Gaia", nif: "503769959", location: null, purchaseInvoiceCount: 1}
];

function purchase(vendorId, vendorName, lastPurchaseDate, lastUnitPrice, lastPricePaidPerUnit, unit, purchaseCount = 1) {
    return {vendorId, vendorName, purchaseCount, lastPurchaseDate, lastUnitPrice, lastPricePaidPerUnit, unit};
}

const products = [
    {
        id: 101, name: "Banana", categoryId: 20, unitId: 2, defaultUnitPrice: 1.29, notes: "Madeira",
        purchases: [
            purchase(10, "Mercadona Paços de Ferreira", "2026-03-01", 1.29, 1.29, "kg", 2),
            purchase(20, "Lidl Penafiel", "2026-02-15", 1.65, 1.4833, "kg")
        ]
    },
    {
        id: 102, name: "Água 1 L", categoryId: 21, unitId: 1, defaultUnitPrice: 0.5, notes: null,
        purchases: [purchase(20, "Lidl Penafiel", "2026-02-15", 0.5, 0.5, "un.")]
    },
    {
        id: 103, name: "Gasolina 95", categoryId: 30, unitId: 4, defaultUnitPrice: 1.819, notes: null,
        purchases: [purchase(30, "Repsol Makro Gaia", "2026-01-10", 1.9392, 1.9392, "l")]
    },
    {id: 104, name: "Romã", categoryId: 20, unitId: 2, defaultUnitPrice: null, notes: null, purchases: []},
    {id: 105, name: "Cabo coaxial de antena", categoryId: 41, unitId: 1, defaultUnitPrice: 14.99, notes: null, purchases: []}
];

const invoiceDocuments = [
    {
        id: 501,
        originalFilename: "talao-mercadona.pdf",
        contentType: "application/pdf",
        sizeBytes: 2048,
        uploadedAt: "2026-03-01T18:30:00Z",
        vendorId: 10,
        vendorName: "Mercadona Paços de Ferreira",
        purchaseDate: "2026-03-01",
        productCount: 1,
        products: [
            {id: 9001, productId: 101, name: "Banana", quantity: 1.9, unit: "kg", unitPrice: 1.29, discountAmount: null, totalPrice: 2.45, notes: null}
        ]
    }
];

// Expenses and incomes start empty; specs that need some add them to api.state before opening the page.
const expenses = [];
const profits = [];

// The signed-in user owns an account of their own; shared-account specs (#94) add a second member.
const members = [
    {id: 1, name: "E2E", email: "e2e@example.com", accountOwner: true, you: true}
];
const invites = [];
const history = [];

function referenceData() {
    return structuredClone({categories, units, vendors, products, invoiceDocuments, expenses, profits, members, invites, history});
}

module.exports = {referenceData};
