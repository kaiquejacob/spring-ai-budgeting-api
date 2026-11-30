export function parseAmountInCents(value) {
    const text = String(value).trim();
    let whole;
    let fraction;

    if (text.includes(",")) {
        const match = /^((?:\d+|\d{1,3}(?:\.\d{3})+))(?:,(\d{1,2}))?$/.exec(text);
        if (!match) return null;
        whole = match[1].replaceAll(".", "");
        fraction = match[2] ?? "";
    } else {
        const match = /^(\d+)(?:\.(\d{1,2}))?$/.exec(text);
        if (!match) return null;
        whole = match[1];
        fraction = match[2] ?? "";
    }

    const cents = BigInt(whole) * 100n + BigInt(fraction.padEnd(2, "0") || "0");
    return cents > 0n && cents <= BigInt(Number.MAX_SAFE_INTEGER)
        ? Number(cents)
        : null;
}

export function formatAmountInReais(cents) {
    if (!Number.isSafeInteger(cents) || cents <= 0) return "";
    const amount = BigInt(cents);
    return `${amount / 100n},${String(amount % 100n).padStart(2, "0")}`;
}
