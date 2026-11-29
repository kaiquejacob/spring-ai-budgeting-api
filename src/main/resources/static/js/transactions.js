import { getTransactions } from "./api.js";
import { expireSession } from "./auth.js";
import { state } from "./state.js";
import { transactionRow } from "./transaction-row.js";

const workspace = document.querySelector("#transactions-workspace");
const scroll = workspace.querySelector(".conversation-scroll");
const title = document.querySelector("#transactions-title");
const filters = document.querySelector("#transaction-filters");
const items = document.querySelector("#transactions-items");
const status = document.querySelector("#transactions-status");
const error = document.querySelector("#transactions-error");
const more = document.querySelector("#transactions-more");

let pending;
let nextPage = 0;

function clearResults() {
    pending?.abort();
    pending = undefined;
    nextPage = 0;
    items.replaceChildren();
    status.textContent = "";
    error.textContent = "";
    more.hidden = true;
    more.removeAttribute("aria-disabled");
    more.textContent = "Carregar mais";
}

export function closeTransactions() {
    workspace.hidden = true;
    filters.reset();
    clearResults();
}

export function openTransactions() {
    workspace.hidden = false;
    scroll.scrollTop = 0;
    title.focus();
    loadPage();
}

export function initializeTransactions() {
    filters.addEventListener("change", () => {
        clearResults();
        loadPage();
    });
    more.addEventListener("click", () => {
        if (!pending) loadPage();
    });
}

async function loadPage() {
    const account = state.accountSession?.signal;
    if (!account || account.aborted || workspace.hidden) return;
    const page = nextPage;
    const request = new AbortController();
    pending = request;
    const signal = AbortSignal.any([account, request.signal]);

    status.textContent = page ? "Carregando mais movimentações…" : "Carregando movimentações…";
    error.textContent = "";
    more.setAttribute("aria-disabled", "true");

    try {
        const data = await getTransactions(new FormData(filters), page, signal);
        if (signal.aborted) return;

        const rows = data.items.map(transactionRow);
        if (page === 0) items.replaceChildren(...rows);
        else items.append(...rows);
        nextPage = data.page + 1;
        status.textContent = items.childElementCount ? "" : "Nenhuma movimentação para estes filtros.";
        more.textContent = "Carregar mais";
        if (!data.hasNext && document.activeElement === more) {
            const target = rows[0] ?? items.lastElementChild ?? title;
            target.tabIndex = -1;
            target.focus();
        }
        more.hidden = !data.hasNext;
    } catch (failure) {
        if (signal.aborted) return;
        if (failure.status === 401) {
            expireSession();
            return;
        }
        status.textContent = "";
        error.textContent = page ? "Não foi possível carregar mais movimentações." :
            "Não foi possível carregar as movimentações.";
        more.textContent = "Tentar novamente";
        more.hidden = false;
    } finally {
        if (pending === request) {
            pending = undefined;
            more.removeAttribute("aria-disabled");
        }
    }
}
