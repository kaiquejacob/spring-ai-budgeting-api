import { askEducation } from "./api.js";
import { expireSession } from "./auth.js";
import { element } from "./dom.js";
import { state } from "./state.js";

const panel = document.querySelector("#education-workspace");
const form = document.querySelector("#education-form");
const input = document.querySelector("#education-question");
const submit = document.querySelector("#education-submit");
const status = document.querySelector("#education-status");
const feedback = document.querySelector("#education-feedback");
const result = document.querySelector("#education-result");
const waiting = document.querySelector("#education-waiting");
let pending = null;

function updateControls() {
    const busy = pending !== null;
    submit.setAttribute("aria-disabled", String(busy || !input.value.trim()));
    input.readOnly = busy;
    form.setAttribute("aria-busy", String(busy));
    waiting.hidden = !busy;
}

export function openEducation() {
    panel.hidden = false;
    panel.querySelector(".conversation-scroll").scrollTop = 0;
    input.focus();
}

export function closeEducation() {
    pending?.abort();
    pending = null;
    panel.hidden = true;
    form.reset();
    status.textContent = "";
    feedback.textContent = "";
    result.replaceChildren();
    updateControls();
}

function sourceDetails(reference) {
    const title = element("strong", "education-source-title", reference.title);
    if (typeof reference.url === "string") {
        try {
            const url = new URL(reference.url);
            if (url.protocol === "https:" && !url.username && !url.password) {
                const link = element("a", "education-source-title", reference.title);
                link.href = url.href;
                link.target = "_blank";
                link.rel = "noopener noreferrer";
                return [link, ...sourceMetadata(reference)];
            }
        } catch {
            // An invalid URL leaves the source visible as text.
        }
    }
    return [title, ...sourceMetadata(reference)];
}

function sourceMetadata({ institution, section }) {
    return [element("span", "education-source-meta", institution),
        element("span", "education-source-meta", section)];
}

function renderResult(data) {
    if (data.status === "INSUFFICIENT_EVIDENCE") {
        status.textContent = "A base de educação financeira ainda não cobre essa pergunta.";
        return;
    }

    if (data.status === "ANSWERED") {
        const sources = element("ul", "education-sources");
        for (const reference of data.references) {
            const item = element("li", "education-source");
            item.append(...sourceDetails(reference));
            sources.append(item);
        }
        result.append(element("h2", null, "Resposta"),
            element("p", "education-answer", data.answer),
            element("h2", null, "Fontes"), sources);
        status.textContent = "Resposta disponível.";
        return;
    }

    if (data.status === "ANSWER_NOT_GENERATED") {
        const passages = element("ul", "education-sources");
        for (const passage of data.passages) {
            const item = element("li", "education-source");
            const reference = data.references.find(source => source.id === passage.id);
            item.append(element("p", "education-answer", passage.text));
            if (reference) item.append(...sourceDetails(reference));
            passages.append(item);
        }
        result.append(element("h2", null, "Trechos encontrados"), passages);
        status.textContent = "Não foi possível gerar a resposta. Consulte os trechos e suas fontes.";
        return;
    }

    throw new Error("Estado de educação financeira desconhecido.");
}

export function initializeEducation() {
    updateControls();
    input.addEventListener("input", updateControls);
    input.addEventListener("keydown", (event) => {
        if (event.key === "Enter" && !event.shiftKey && !event.isComposing) {
            event.preventDefault();
            form.requestSubmit();
        }
    });
    form.addEventListener("submit", async (event) => {
        event.preventDefault();
        const account = state.accountSession?.signal;
        const question = input.value.trim();
        if (!account || account.aborted || panel.hidden || pending || !question || question.length > input.maxLength) return;

        pending = new AbortController();
        const signal = AbortSignal.any([account, pending.signal]);
        feedback.textContent = "";
        result.replaceChildren();
        status.textContent = "Consultando a base pública… A primeira resposta pode levar cerca de 25 segundos.";
        updateControls();

        try {
            const data = await askEducation(question, signal);
            if (!signal.aborted) renderResult(data);
        } catch (error) {
            if (signal.aborted) return;
            if (error.status === 401) {
                expireSession();
                return;
            }
            status.textContent = "";
            feedback.textContent = error.status === 503
                ? "A busca local está indisponível. Use Perguntar para tentar novamente."
                : "Não foi possível concluir a consulta. Use Perguntar para tentar novamente.";
        } finally {
            if (!signal.aborted) {
                pending = null;
                updateControls();
            }
        }
    });
}
