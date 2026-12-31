import { describe, expect, it } from 'vitest';
import { messDayKcal, messDishesFor } from '../messWeek';

describe('the shared mess week', () => {
  it('has all seven days', () => {
    for (let day = 0; day < 7; day++) {
      expect(messDishesFor(day).length).toBeGreaterThan(0);
    }
  });

  it('counts a day the same way the app does: one staple, not both', () => {
    // The number the Android Mess screen renders for Wednesday.
    expect(messDayKcal(2)).toBe(2748);
  });

  it('carries the dishes a meal is served with', () => {
    const wednesday = messDishesFor(2).map((d) => d.name);
    expect(wednesday).toContain('Rice');
    expect(wednesday).not.toContain('Roti');
  });
});
