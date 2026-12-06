(function () {
    const messages = (window.financeI18n && window.financeI18n.messages) || {};
    const loginForm = document.getElementById("loginForm");
    const registerForm = document.getElementById("registerAccountForm");
    const statusText = document.getElementById("authStatus");
    const loginPanel = document.getElementById("loginPanel");
    const registerPanel = document.getElementById("registerPanel");
    const showLoginButton = document.getElementById("showLogin");
    const showRegisterButton = document.getElementById("showRegister");
    const inviteNotice = document.getElementById("inviteNotice");
    // Shown only when the demo account is on (#96).
    const tryDemoButton = document.getElementById("tryDemo");
    // /login?invite=<token>: someone was invited to a shared account and registers into it (#94).
    const inviteToken = new URLSearchParams(window.location.search).get("invite");

    function init() {
        if (window.financeAuth.getToken() && !inviteToken) {
            window.financeAuth.redirectAfterLogin();
            return;
        }

        loginForm.addEventListener("submit", login);
        registerForm.addEventListener("submit", register);
        showLoginButton.addEventListener("click", function () {
            setMode("login");
        });
        showRegisterButton.addEventListener("click", function () {
            setMode("register");
        });
        if (tryDemoButton) {
            tryDemoButton.addEventListener("click", function () {
                authenticate("/api/auth/demo", {}, t("signingIn", "Signing in..."));
            });
        }
        if (inviteToken) {
            setMode("register");
            if (inviteNotice) {
                inviteNotice.hidden = false;
            }
        }
    }

    function setMode(mode) {
        const isLogin = mode === "login";
        loginPanel.hidden = !isLogin;
        registerPanel.hidden = isLogin;
        showLoginButton.classList.toggle("is-active", isLogin);
        showRegisterButton.classList.toggle("is-active", !isLogin);
        setStatus("");
    }

    async function login(event) {
        event.preventDefault();
        const formData = new FormData(loginForm);
        await authenticate("/api/auth/login", {
            email: formData.get("email"),
            password: formData.get("password")
        }, t("signingIn", "Signing in..."));
    }

    async function register(event) {
        event.preventDefault();
        const formData = new FormData(registerForm);
        const requestBody = {
            name: formData.get("name"),
            email: formData.get("email"),
            password: formData.get("password")
        };
        if (inviteToken) {
            requestBody.inviteToken = inviteToken;
        }
        await authenticate("/api/auth/register", requestBody, t("creatingAccount", "Creating account..."));
    }

    async function authenticate(path, requestBody, pendingMessage) {
        setStatus(pendingMessage);

        try {
            const response = await fetch(path, {
                method: "POST",
                headers: {
                    "Content-Type": "application/json"
                },
                body: JSON.stringify(requestBody)
            });

            const body = await response.json();
            if (!response.ok) {
                throw new Error(authenticationErrorMessage(response, body));
            }

            window.financeAuth.setSession(body);
            if (inviteToken) {
                // The invite is used up; don't send it back to the login page with it.
                window.location.replace("/dashboard");
                return;
            }
            window.financeAuth.redirectAfterLogin();
        } catch (error) {
            setStatus(error.message, "error");
        }
    }

    function setStatus(message, type) {
        statusText.textContent = message;
        statusText.classList.toggle("is-error", type === "error");
    }

    function t(key, fallback) {
        return messages[key] || fallback;
    }

    function authenticationErrorMessage(response, body) {
        if (response.status === 401) {
            return t("authenticationFailed", "Authentication failed");
        }
        if (response.status === 400 && inviteToken && body && body.message === "This invite link is invalid, already used or expired") {
            return t("inviteInvalid", "This invite link is invalid, already used or expired");
        }
        if (response.status === 409) {
            return t("emailAlreadyRegistered", "An account with this email already exists");
        }
        if (response.status === 429) {
            // Too many sign-in or sign-up attempts (#13); Retry-After says how many seconds to wait.
            const seconds = Number(response.headers.get("Retry-After")) || 60;
            const minutes = Math.max(1, Math.ceil(seconds / 60));
            return t("tooManyAttempts", "Too many attempts. Try again in {0} min.").replace("{0}", String(minutes));
        }
        return body && body.message ? body.message : t("authenticationFailed", "Authentication failed");
    }

    init();
})();
