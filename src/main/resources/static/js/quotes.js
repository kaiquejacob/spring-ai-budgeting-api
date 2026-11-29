import { getQuotes } from "./api.js";
import { expireSession } from "./auth.js";
import { element } from "./dom.js";
import { state } from "./state.js";

const workspace = document.querySelector("#quotes-workspace");
const scroll = workspace.querySelector(".conversation-scroll");
const title = document.querySelector("#quotes-title");
const status = document.querySelector("#quotes-status");
const error = document.querySelector("#quotes-error");
const retry = document.querySelector("#quotes-retry");
const content = document.querySelector("#quotes-content");
const cards = document.querySelector("#quotes-currencies");
const graph = document.querySelector("#quote-plot");
const axisValues = document.querySelector("#quote-axis-values");
const axisDates = document.querySelector("#quote-axis-dates");
const seriesTitle = document.querySelector("#quotes-series-title");
const details = document.querySelector("#quote-points");
const caption = document.querySelector("#quote-table-caption");
const tableBody = document.querySelector("#quote-table-body");

const names = { USD: "Dólar", EUR: "Euro", GBP: "Libra" };
const currency = new Intl.NumberFormat("pt-BR", {
    style: "currency", currency: "BRL", minimumFractionDigits: 4, maximumFractionDigits: 6
});
const percent = new Intl.NumberFormat("pt-BR", {
    style: "percent", signDisplay: "exceptZero", minimumFractionDigits: 2, maximumFractionDigits: 2
});
const civilDate = new Intl.DateTimeFormat("pt-BR", { dateStyle: "short", timeZone: "UTC" });
const collectionTime = new Intl.DateTimeFormat("pt-BR", {
    dateStyle: "short", timeStyle: "short", timeZone: "America/Sao_Paulo"
});
let pending;

function clearQuotes() {
    content.hidden = true;
    for (const node of [cards, graph, axisValues, axisDates, seriesTitle, caption, tableBody]) node.replaceChildren();
    details.open = false;
}

export function closeQuotes() {
    pending?.abort();
    pending = undefined;
    workspace.hidden = true;
    status.textContent = "";
    error.textContent = "";
    retry.hidden = true;
    clearQuotes();
}

export function openQuotes() {
    workspace.hidden = false;
    scroll.scrollTop = 0;
    title.focus();
    loadQuotes();
}

export function initializeQuotes() {
    retry.addEventListener("click", () => {
        title.focus();
        loadQuotes();
    });
}

async function loadQuotes() {
    const account = state.accountSession?.signal;
    if (!account || account.aborted || workspace.hidden) return;
    const request = new AbortController();
    pending = request;
    const signal = AbortSignal.any([account, request.signal]);

    retry.hidden = true;
    error.textContent = "";
    status.textContent = "Carregando cotações…";
    try {
        const data = await getQuotes(signal);
        if (signal.aborted) return;
        renderQuotes(data);
        status.textContent = data.status === "CACHED"
            ? `Dados em cache · Última consulta em ${collectionTime.format(new Date(data.fetchedAt))}.`
            : "";
    } catch (failure) {
        if (signal.aborted) return;
        if (failure.status === 401) {
            expireSession();
            return;
        }
        clearQuotes();
        status.textContent = "";
        error.textContent = "As cotações estão indisponíveis.";
        retry.hidden = false;
    } finally {
        if (pending === request) pending = undefined;
    }
}

function formatDate(date) {
    return civilDate.format(new Date(date));
}

function renderQuotes(data) {
    const buttons = data.quotes.map(quote => {
        const button = element("button", "quote-card");
        button.type = "button";
        button.setAttribute("aria-pressed", "false");
        const name = element("span", "quote-name", names[quote.code]);
        name.append(element("span", "quote-code", quote.code));
        const value = element("span", "quote-value dashboard-amount", currency.format(quote.value));
        const variation = element("span", "quote-variation", quote.changePercent === null
            ? "Sem fechamento anterior" : percent.format(quote.changePercent / 100));
        if (quote.changePercent !== null) variation.dataset.sign = Math.sign(quote.changePercent);
        const date = element("time", "quote-date", formatDate(quote.closingDate));
        date.dateTime = quote.closingDate;
        button.append(name, value, variation, date);
        button.addEventListener("click", () => selectQuote(quote, button));
        return button;
    });
    cards.replaceChildren(...buttons);
    const defaultIndex = data.quotes.findIndex(quote => quote.code === "USD");
    selectQuote(data.quotes[defaultIndex], buttons[defaultIndex]);
    content.hidden = false;
}

function selectQuote(quote, button) {
    for (const card of cards.children) card.setAttribute("aria-pressed", String(card === button));
    seriesTitle.textContent = `${names[quote.code]} · Fechamentos dos últimos 30 dias`;
    caption.textContent = seriesTitle.textContent;
    renderGraph(quote.series);
    tableBody.replaceChildren(...quote.series.map(point => {
        const row = element("tr");
        row.append(element("td", "", formatDate(point.date)), element("td", "dashboard-amount", currency.format(point.value)));
        return row;
    }));
}

function svgElement(tag, attributes) {
    const node = document.createElementNS("http://www.w3.org/2000/svg", tag);
    for (const [name, value] of Object.entries(attributes)) node.setAttribute(name, value);
    return node;
}

function renderGraph(series) {
    const values = series.map(point => point.value);
    const low = Math.min(...values);
    const high = Math.max(...values);
    const first = Date.parse(series[0].date);
    const last = Date.parse(series.at(-1).date);
    const points = series.map(point => [
        first === last ? 320 : 8 + 624 * ((Date.parse(point.date) - first) / (last - first)),
        low === high ? 80 : 152 - 144 * ((point.value - low) / (high - low))
    ]);
    const ticks = low === high ? [low] : [high, low];
    const guides = (low === high ? [80] : [8, 152])
        .map(y => svgElement("line", { x1: 0, x2: 640, y1: y, y2: y, class: "quote-guide" }));
    const seriesLine = points.length === 1
        ? svgElement("circle", { cx: points[0][0], cy: points[0][1], r: 5, class: "quote-dot" })
        : svgElement("polyline", { points: points.map(point => point.join(",")).join(" "), class: "quote-line" });
    graph.replaceChildren(...guides, seriesLine);
    axisValues.replaceChildren(...ticks.map(value => element("span", "", currency.format(value))));
    const dates = first === last ? [series[0].date] : [series[0].date, series.at(-1).date];
    axisDates.replaceChildren(...dates.map(date => element("span", "", formatDate(date))));
}
