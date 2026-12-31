import { describe, expect, it, vi } from 'vitest';
import { downloadCsv, escapeCsvCell, toCsv } from '../csv';

describe('csv helpers', () => {
  it('escapes commas, quotes, newlines, and nullish values', () => {
    expect(escapeCsvCell(null)).toBe('');
    expect(escapeCsvCell(undefined)).toBe('');
    expect(escapeCsvCell(42)).toBe('42');
    expect(escapeCsvCell('plain')).toBe('plain');
    expect(escapeCsvCell('Smith, Alex')).toBe('"Smith, Alex"');
    expect(escapeCsvCell('Said "hi"')).toBe('"Said ""hi"""');
    expect(escapeCsvCell('line1\nline2')).toBe('"line1\nline2"');
  });

  it('formats headers and rows with trailing newline', () => {
    const csv = toCsv(
      ['Year', 'Account, Name', 'Closing'],
      [
        [2026, 'Maya TFSA', 12900],
        [2027, 'Family, RESP', null],
      ],
    );
    expect(csv).toBe('Year,"Account, Name",Closing\n2026,Maya TFSA,12900\n2027,"Family, RESP",\n');
  });

  it('appends .csv suffix, triggers a browser download, and revokes object URL', () => {
    const createObjectURL = vi.fn(() => 'blob:test-csv');
    const revokeObjectURL = vi.fn();
    vi.stubGlobal('URL', { ...URL, createObjectURL, revokeObjectURL });
    const click = vi.fn();
    let downloadedName = '';
    const originalCreate = document.createElement.bind(document);
    vi.spyOn(document, 'createElement').mockImplementation((tag: string) => {
      const el = originalCreate(tag);
      if (tag === 'a') {
        el.click = () => {
          downloadedName = (el as HTMLAnchorElement).download;
          click();
        };
      }
      return el;
    });

    downloadCsv('test', ['A'], [[1]]);

    expect(createObjectURL).toHaveBeenCalledTimes(1);
    expect(click).toHaveBeenCalledTimes(1);
    expect(downloadedName).toBe('test.csv');
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:test-csv');

    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });
});
