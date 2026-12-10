import assert from 'node:assert/strict';
import { test } from 'node:test';
import { retentionSlots } from '../../scripts/backup/retention-slots.mjs';

test('retain eight weekly and twelve monthly references, sharing objects across policies', () => {
    const end = Date.parse('2026-12-08T02:00:00Z');
    const week = 7 * 24 * 60 * 60 * 1000;
    const slots = retentionSlots(Array.from({ length: 62 }, (_, i) => ({
        id: String(i),
        cutoff: new Date(end - i * week).toISOString(),
    })).reverse());
    assert.equal(Object.keys(slots.weekly).length, 8);
    assert.equal(Object.keys(slots.monthly).length, 12);
    assert.equal(slots.weekly['2026-12-07'], '0');
    assert.equal(slots.monthly['2026-12'], '0');
    assert.equal(slots.monthly['2026-01'] !== undefined, true);
    assert.equal(slots.monthly['2025-12'], undefined);
    assert.ok(Object.values(slots.monthly).some(id => !Object.values(slots.weekly).includes(id)));
});

test('weekly and monthly boundaries follow Vietnam time with newest verified object selected', () => {
    assert.deepEqual(retentionSlots([
        { id: 'first', cutoff: '2026-11-30T03:00:00Z' },
        { id: 'sunday', cutoff: '2026-11-29T16:59:59Z' },
        { id: 'monday', cutoff: '2026-11-29T17:00:00Z' },
        { id: 'december', cutoff: '2026-11-30T17:00:00Z' },
    ]), {
        weekly: { '2026-11-30': 'december', '2026-11-23': 'sunday' },
        monthly: { '2026-12': 'december', '2026-11': 'first' },
    });
});
