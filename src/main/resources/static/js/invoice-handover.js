/*
 * Hands a receipt from the AI Invoice Reader over to Invoice products (#117). The reader keeps the file in this
 * browser (IndexedDB) and opens Invoice products, which takes it on load and deletes it; nothing is sent anywhere.
 * A file left behind (the second page never opened) is ignored after a few minutes and replaced by the next one.
 */
(function () {
    const DATABASE = "my-wallet-handover";
    const STORE = "files";
    const KEY = "invoice-products";
    const MAX_AGE_MS = 10 * 60 * 1000;

    function open() {
        return new Promise((resolve, reject) => {
            const request = window.indexedDB.open(DATABASE, 1);
            request.onupgradeneeded = () => request.result.createObjectStore(STORE);
            request.onsuccess = () => resolve(request.result);
            request.onerror = () => reject(request.error);
        });
    }

    function finished(transaction) {
        return new Promise((resolve, reject) => {
            transaction.oncomplete = () => resolve();
            transaction.onerror = () => reject(transaction.error);
            transaction.onabort = () => reject(transaction.error);
        });
    }

    /** Keeps the file for Invoice products to take. */
    async function keep(file) {
        const database = await open();
        try {
            const transaction = database.transaction(STORE, "readwrite");
            transaction.objectStore(STORE).put({blob: file, name: file.name, type: file.type, keptAt: Date.now()}, KEY);
            await finished(transaction);
        } finally {
            database.close();
        }
    }

    /** The file kept by the reader, deleted as it is taken; null when there is none, or it is too old. */
    async function take() {
        const database = await open();
        try {
            const transaction = database.transaction(STORE, "readwrite");
            const store = transaction.objectStore(STORE);
            let entry = null;
            const request = store.get(KEY);
            request.onsuccess = () => {
                entry = request.result || null;
                store.delete(KEY);
            };
            await finished(transaction);
            if (!entry || !entry.blob || Date.now() - entry.keptAt > MAX_AGE_MS) {
                return null;
            }
            return new File([entry.blob], entry.name || "receipt", {type: entry.type || entry.blob.type});
        } finally {
            database.close();
        }
    }

    window.invoiceHandover = {keep, take};
})();
