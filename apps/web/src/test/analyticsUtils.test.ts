import { describe, expect, it } from 'vitest';

import {
  resolveDateWindow,
  toDateInputValue,
} from '@/components/store/analytics/analyticsUtils';

describe('analyticsUtils', () => {
  it('resolves today preset using local day boundaries instead of UTC date', () => {
    const lateLocal = new Date(2026, 11, 28, 22, 30, 0, 0);
    const window = resolveDateWindow('today', '', '', lateLocal);

    expect(window).not.toBeNull();
    const from = new Date(window!.from);
    const to = new Date(window!.to);

    expect(toDateInputValue(from)).toBe('2026-12-28');
    expect(toDateInputValue(to)).toBe('2026-12-28');
    expect(from.getHours()).toBe(0);
    expect(from.getMinutes()).toBe(0);
    expect(to.getHours()).toBe(23);
    expect(to.getMinutes()).toBe(59);
  });

  it('resolves custom range on local day boundaries and rejects windows over 92 days', () => {
    const valid = resolveDateWindow('custom', '2026-12-01', '2026-12-10');
    expect(valid).not.toBeNull();
    expect(toDateInputValue(new Date(valid!.from))).toBe('2026-12-01');
    expect(toDateInputValue(new Date(valid!.to))).toBe('2026-12-10');

    expect(resolveDateWindow('custom', '2026-01-01', '2026-05-01')).toBeNull();
    expect(resolveDateWindow('custom', '2026-12-10', '2026-12-01')).toBeNull();
  });
});
