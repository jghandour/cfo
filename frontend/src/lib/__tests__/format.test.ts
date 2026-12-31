import { describe, expect, it } from 'vitest';
import { Count, Day, Factor, Money, Month, Rate, Year } from '../format';

describe('format helpers', () => {
  it('formats whole-dollar and cent Money values', () => {
    expect(Money.format(0)).toBe('$0');
    expect(Money.format(1234567)).toBe('$1,234,567');
    expect(Money.format(1234.5)).toBe('$1,234.50');
    expect(Money.format(100, { cents: true })).toBe('$100.00');
    expect(Money.format(null)).toBe('—');
    expect(Money.format(undefined)).toBe('—');
    expect(Money.format(Number.NaN)).toBe('—');
  });

  it('formats Rate fractions as percentages', () => {
    expect(Rate.format(0)).toBe('0%');
    expect(Rate.format(0.025)).toBe('2.5%');
    expect(Rate.format(0.4341, 2)).toBe('43.41%');
    expect(Rate.format(null)).toBe('—');
  });

  it('formats Factor, Count, Year, Day, and Month values', () => {
    expect(Factor.format(0.7)).toBe('0.7');
    expect(Factor.format(1.42567, 4)).toBe('1.4257');
    expect(Factor.format(null)).toBe('—');
    expect(Count.format(1200)).toBe('1,200');
    expect(Count.format(null)).toBe('—');
    expect(Year.format(2026)).toBe('2026');
    expect(Year.format(2026.9)).toBe('2026');
    expect(Year.format(null)).toBe('—');
    expect(Year.format(undefined)).toBe('—');
    expect(Year.format(Number.NaN)).toBe('—');
    expect(Day.format('2026-01-01')).toBe('2026-01-01');
    expect(Day.format('')).toBe('—');
    expect(Month.format('2026-07')).toBe('2026-07');
    expect(Month.format(null)).toBe('—');
  });
});
