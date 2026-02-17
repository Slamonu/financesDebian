(function () {

    function init() {
        document.getElementById("transactionForm").addEventListener("submit", function (event) {
            event.preventDefault();

            const formData = new FormData(event.target);

            const data = {
                type: formData.get("type"),
                amount: parseFloat(formData.get("amount")),
                date: Utils.formatDate(formData.get("date"), "dd/MM/yyyy", "yyyy-MM-ddTHH:mm:ss"),
                paymentMethod: formData.get("paymentMethod"),
                note: formData.get("note")
            };

            fetch("http://localhost:8080/register", {
                method: "POST",
                headers: {
                    "Content-Type": "application/json"
                },
                body: JSON.stringify(data)
            })
                .then(async response => {
                    const result = await response.json();

                    if (!response.ok) {
                        throw new Error(result.message || "Something went wrong");
                    }

                    return result;
                })
                .then(data => {
                    document.getElementById("responseMessage").innerText = "Submetido com sucesso!";
                })
                .catch(error => {
                    document.getElementById("responseMessage").innerText = "Ocorreu um erro na submissão: " + error.message;
                });
        });
    }

    init();
})();