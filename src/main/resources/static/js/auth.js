import { getAccount, invalidateCsrf, login, logout, registerAccount } from "./api.js";
import { dom, errorMessage, showError } from "./dom.js";
import { clearConversation } from "./render.js";
import { state } from "./state.js";
import { cancelRecording } from "./recording.js";
import { clearHistory, refreshRecent } from "./history.js";

const app = document.querySelector("#assistant-app");
const access = document.querySelector("#access");
const publicHome = document.querySelector("#public-home");
const publicStatus = document.querySelector("#public-status");
const publicRegister = document.querySelector("#public-register");
const publicLogin = document.querySelector("#public-login");
const accessHome = document.querySelector("#access-home");
const title = document.querySelector("#access-title");
const status = document.querySelector("#access-status");
const error = document.querySelector("#access-error");
const retry = document.querySelector("#access-retry");
const form = document.querySelector("#access-form");
const nameField = document.querySelector("#access-name-field");
const displayName = document.querySelector("#access-display-name");
const email = document.querySelector("#access-email");
const password = document.querySelector("#access-password");
const passwordOptions = document.querySelector("#access-password-options");
const passwordToggle = document.querySelector("#access-password-toggle");
const submit = document.querySelector("#access-submit");
const switchMode = document.querySelector("#access-switch");
const userName = document.querySelector("#user-name");
const avatar = document.querySelector("#user-avatar");
const logoutButton = document.querySelector("#logout");

let registering = false;
let submitting = false;
let returnFocusTarget = null;

function feedback(node, message = "") {
    node.textContent = message;
    node.hidden = !message;
}

function setPasswordVisible(visible) {
    password.type = visible ? "text" : "password";
    passwordToggle.textContent = visible ? "Ocultar senha" : "Mostrar senha";
}

function setMode(createAccount) {
    registering = createAccount;
    title.textContent = registering ? "Crie sua conta" : "Entre no seu assistente";
    submit.textContent = registering ? "Criar minha conta" : "Entrar";
    switchMode.textContent = registering ? "Voltar para entrar" : "Criar conta";
    password.autocomplete = registering ? "new-password" : "current-password";
    nameField.hidden = !registering;
    displayName.disabled = !registering;
    displayName.required = registering;
    displayName.value = "";
    passwordOptions.hidden = !registering;
    if (registering) {
        password.minLength = 8;
        password.maxLength = 72;
        password.setAttribute("aria-describedby", "access-password-hint");
    } else {
        password.removeAttribute("minlength");
        password.removeAttribute("maxlength");
        password.removeAttribute("aria-describedby");
    }
    password.value = "";
    setPasswordVisible(false);
    feedback(error);
    feedback(status);
}

function showLogin(message = "") {
    publicHome.hidden = true;
    access.hidden = false;
    form.hidden = false;
    accessHome.hidden = false;
    retry.hidden = true;
    setMode(false);
    feedback(status, message);
    email.focus();
}

function showAccess(createAccount, trigger) {
    returnFocusTarget = trigger;
    publicHome.hidden = true;
    access.hidden = false;
    form.hidden = false;
    accessHome.hidden = false;
    retry.hidden = true;
    setMode(createAccount);
    (createAccount ? displayName : email).focus();
}

function showHome(message = "", focusTarget = null) {
    publicHome.hidden = false;
    access.hidden = true;
    form.hidden = true;
    accessHome.hidden = true;
    feedback(publicStatus, message);
    if (focusTarget?.isConnected) {
        focusTarget.focus();
    }
}

function showAccount(account) {
    state.accountSession = new AbortController();
    userName.textContent = account.displayName;
    userName.title = account.displayName;
    avatar.textContent = String.fromCodePoint(account.displayName.codePointAt(0)).toLocaleUpperCase("pt-BR");
    logoutButton.disabled = false;
    form.reset();
    access.hidden = true;
    publicHome.hidden = true;
    app.hidden = false;
    dom.input.focus();
    refreshRecent();
}

function endSession(message, returnToPublicHome = false) {
    state.accountSession?.abort();
    state.accountSession = null;
    invalidateCsrf();
    app.hidden = true;
    clearHistory();
    clearConversation();
    userName.textContent = "";
    userName.removeAttribute("title");
    avatar.textContent = "";
    form.reset();
    access.hidden = false;
    if (returnToPublicHome) {
        showHome(message);
    } else {
        showLogin(message);
    }
}

export function expireSession() {
    endSession("Sua sessão expirou. Entre novamente.");
}

async function sessionExpiredAfterLogoutFailure(failure) {
    if (failure.status === 401) return true;
    if (failure.status !== 403) return false;
    try {
        await getAccount();
        return false;
    } catch (verificationFailure) {
        return verificationFailure.status === 401;
    }
}

async function restoreSession(showPublicHomeOnMissing = false) {
    form.hidden = true;
    retry.hidden = true;
    feedback(error);
    feedback(status, "Verificando sessão…");
    try {
        showAccount(await getAccount());
    } catch (failure) {
        if (failure.status === 401) {
            if (showPublicHomeOnMissing) {
                showHome();
            } else {
                showLogin();
            }
            return;
        }
        feedback(status);
        feedback(error, "Não foi possível verificar sua sessão. Tente novamente.");
        retry.hidden = false;
        retry.focus();
    }
}

export function initializeAuth() {
    retry.addEventListener("click", () => restoreSession(true));
    publicRegister.addEventListener("click", event => {
        showAccess(true, event.currentTarget);
    });
    publicLogin.addEventListener("click", event => {
        showAccess(false, event.currentTarget);
    });
    accessHome.addEventListener("click", () => {
        const focusTarget = returnFocusTarget;
        returnFocusTarget = null;
        showHome("", focusTarget);
    });
    switchMode.addEventListener("click", () => {
        setMode(!registering);
        (registering ? displayName : email).focus();
    });
    passwordToggle.addEventListener("click", () => setPasswordVisible(password.type === "password"));
    form.addEventListener("submit", async (event) => {
        event.preventDefault();
        if (submitting) return;

        submitting = true;
        submit.disabled = true;
        switchMode.disabled = true;
        form.setAttribute("aria-busy", "true");
        feedback(error);
        feedback(status, registering ? "Criando conta…" : "Entrando…");
        const submittedEmail = email.value;
        const submittedPassword = password.value;
        password.value = "";
        setPasswordVisible(false);
        try {
            if (registering) {
                const account = await registerAccount(submittedEmail, submittedPassword, displayName.value.trim());
                email.value = account.email;
                showLogin("Conta criada. Entre com sua senha.");
            } else {
                await login(submittedEmail, submittedPassword);
                await restoreSession();
            }
        } catch (failure) {
            feedback(status);
            feedback(error,
                failure.code === "INVALID_CREDENTIALS" ? "E-mail ou senha inválidos." :
                failure.status === 409 ? "Este e-mail já está cadastrado." : errorMessage(failure));
            password.focus();
        } finally {
            submitting = false;
            submit.disabled = false;
            switchMode.disabled = false;
            form.setAttribute("aria-busy", "false");
        }
    });
    logoutButton.addEventListener("click", async () => {
        const signal = state.accountSession?.signal;
        if (!signal || logoutButton.disabled) return;
        logoutButton.disabled = true;
        cancelRecording();
        try {
            await logout(signal);
            if (!signal.aborted) endSession("Você saiu da sua conta.", true);
        } catch (failure) {
            if (signal.aborted) return;
            const expired = await sessionExpiredAfterLogoutFailure(failure);
            if (signal.aborted) return;
            if (expired) {
                expireSession();
            } else {
                showError(errorMessage(failure));
                logoutButton.disabled = false;
                logoutButton.focus();
            }
        }
    });
    return restoreSession(true);
}
