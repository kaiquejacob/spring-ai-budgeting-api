import { getDashboardSummary } from "./api.js";
import { expireSession } from "./auth.js";
import { element } from "./dom.js";
import { categoryNames, formatAmount, formatOccurrence, formatType } from "./render.js";
import { state } from "./state.js";

const workspace = document.querySelector("#dashboard-workspace");
const scroll = workspace.querySelector(".conversation-scroll");
const title = document.querySelector("#dashboard-title");
const period = document.querySelector("#dashboard-period");
const status = document.querySelector("#dashboard-status");
const error = document.querySelector("#dashboard-error");
const retry = document.querySelector("#dashboard-retry");
const summary = document.querySelector("#dashboard-summary");
const income = document.querySelector("#dashboard-income");
const expense = document.querySelector("#dashboard-expense");
const balance = document.querySelector("#dashboard-balance");
const categories = document.querySelector("#dashboard-categories");
const transactions = document.querySelector("#dashboard-transactions");
const noExpenses = document.querySelector("#dashboard-no-expenses");
const noTransactions = document.querySelector("#dashboard-no-transactions");
let pending;

function clearSummary() {
    summary.hidden = true;
    period.hidden = true;
    period.textContent = "";
    for (const node of [income, expense, balance, categories, transactions]) node.replaceChildren();
    delete balance.dataset.sign;
}

export function closeDashboard() {
    pending?.abort();
    pending = undefined;
    workspace.hidden = true;
    status.textContent = "";
    error.textContent = "";
    retry.hidden = true;
    clearSummary();
}

export function openDashboard() {
    workspace.hidden = false;
    scroll.scrollTop = 0;
    title.focus();
    loadSummary();
}

export function initializeDashboard() {
    retry.addEventListener("click", () => {
        title.focus();
        loadSummary();
    });
}

async function loadSummary() {
    const account = state.accountSession?.signal;
    if (!account || account.aborted || workspace.hidden) return;
    pending?.abort();
    const request = new AbortController();
    pending = request;
    const signal = AbortSignal.any([account, request.signal]);
    clearSummary();
    retry.hidden = true;
    error.textContent = "";
    status.textContent = "Carregando resumo…";

    try {
        const data = await getDashboardSummary(signal);
        if (signal.aborted) return;
        renderSummary(data);
        status.textContent = "";
    } catch (failure) {
        if (signal.aborted) return;
        if (failure.status === 401) {
            expireSession();
            return;
        }
        clearSummary();
        status.textContent = "";
        error.textContent = "Não foi possível carregar o resumo.";
        retry.hidden = false;
    } finally {
        if (pending === request) pending = undefined;
    }
}

function categoryLabel(category) {
    return Object.hasOwn(categoryNames, category) ? categoryNames[category] : "Sem categoria";
}

function categoryBar(label, cents, total) {
    const item = element("li");
    const detail = element("div", "dashboard-category-detail");
    detail.append(element("span", "", label), element("span", "dashboard-amount", formatAmount(cents / 100)));
    const track = element("div", "dashboard-bar");
    track.setAttribute("aria-hidden", "true");
    const fill = element("span");
    fill.style.inlineSize = `${total > 0 ? cents / total * 100 : 0}%`;
    track.append(fill);
    item.append(detail, track);
    return item;
}

function transactionRow(transaction) {
    const item = element("li");
    const detail = element("div", "dashboard-transaction-detail");
    detail.append(
        element("span", "dashboard-description", transaction.description),
        element("span", "dashboard-transaction-meta", `${categoryLabel(transaction.category)} · ${formatType(transaction.type)}`)
    );
    const figures = element("div", "dashboard-transaction-figures");
    const date = element("time", "dashboard-transaction-meta", formatOccurrence(transaction.occurredAt));
    date.dateTime = transaction.occurredAt;
    figures.append(element("span", "dashboard-amount", formatAmount(transaction.amountInCents / 100)), date);
    item.append(detail, figures);
    return item;
}

function renderSummary(data) {
    const firstDay = formatOccurrence(data.period.fromInclusive);
    const lastDay = formatOccurrence(new Date(Date.parse(data.period.toExclusive) - 1).toISOString());
    period.textContent = firstDay === lastDay ? firstDay : `${firstDay} a ${lastDay}`;
    income.textContent = formatAmount(data.incomeInCents / 100);
    expense.textContent = formatAmount(data.expenseInCents / 100);
    balance.textContent = formatAmount(data.balanceInCents / 100);
    balance.dataset.sign = Math.sign(data.balanceInCents);

    const categoryRows = data.expensesByCategory.map(({ category, amountInCents }) =>
        categoryBar(categoryLabel(category), amountInCents, data.expenseInCents));
    const categorized = data.expensesByCategory.reduce((sum, row) => sum + row.amountInCents, 0);
    const uncategorized = data.expenseInCents - categorized;
    if (uncategorized > 0) categoryRows.push(categoryBar("Sem categoria", uncategorized, data.expenseInCents));
    categories.replaceChildren(...categoryRows);
    noExpenses.hidden = categoryRows.length > 0;

    const recentRows = data.recentTransactions.slice(0, 5).map(transactionRow);
    transactions.replaceChildren(...recentRows);
    noTransactions.hidden = recentRows.length > 0;
    period.hidden = false;
    summary.hidden = false;
}
