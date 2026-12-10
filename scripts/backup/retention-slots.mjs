const vietnamInstant = value => new Date(Date.parse(value) + 7 * 60 * 60 * 1000);

function week(value) {
    const local = vietnamInstant(value);
    local.setUTCDate(local.getUTCDate() - (local.getUTCDay() + 6) % 7);
    return local.toISOString().slice(0, 10);
}

function month(value) {
    return vietnamInstant(value).toISOString().slice(0, 7);
}

function retain(rows, slot, count) {
    const selected = new Map();
    for (const row of rows) {
        const name = slot(row.cutoff);
        if (!selected.has(name)) selected.set(name, row.id);
        if (selected.size === count) break;
    }
    return Object.fromEntries(selected);
}

export function retentionSlots(verified) {
    const byCutoff = [...verified].sort((a, b) => Date.parse(b.cutoff) - Date.parse(a.cutoff));
    return { weekly: retain(byCutoff, week, 8), monthly: retain(byCutoff, month, 12) };
}
