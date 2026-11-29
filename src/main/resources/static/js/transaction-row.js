import { element } from "./dom.js";
import { categoryNames, formatAmount, formatOccurrence, formatType } from "./render.js";

export function categoryLabel(category) {
    return Object.hasOwn(categoryNames, category) ? categoryNames[category] : "Sem categoria";
}

export function transactionRow(transaction) {
    const item = element("li");
    const detail = element("div", "transaction-row-detail");
    detail.append(
        element("span", "transaction-row-description", transaction.description),
        element("span", "transaction-row-meta", `${categoryLabel(transaction.category)} · ${formatType(transaction.type)}`)
    );
    const figures = element("div", "transaction-row-figures");
    const date = transaction.occurredAt
        ? element("time", "transaction-row-meta", formatOccurrence(transaction.occurredAt))
        : element("span", "transaction-row-meta", formatOccurrence(null));
    if (transaction.occurredAt) date.dateTime = transaction.occurredAt;
    figures.append(element("span", "dashboard-amount", formatAmount(transaction.amountInCents / 100)), date);
    item.append(detail, figures);
    return item;
}
