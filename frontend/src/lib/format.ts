/*
 * Shared display formatters for Money, Rate, Factor, Count, Year, Month, and Day.
 * Formatting only — no arithmetic, totals, or comparisons (docs/ui.md).
 */
const CAD_WHOLE = new Intl.NumberFormat('en-CA', {
  style: 'currency',
  currency: 'CAD',
  minimumFractionDigits: 0,
  maximumFractionDigits: 0,
});

const CAD_CENTS = new Intl.NumberFormat('en-CA', {
  style: 'currency',
  currency: 'CAD',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

const INT = new Intl.NumberFormat('en-CA', {
  maximumFractionDigits: 0,
});

const YEAR = new Intl.NumberFormat('en-CA', {
  useGrouping: false,
  maximumFractionDigits: 0,
});

const EMPTY = '—';

export const Money = {
  format(value: number | null | undefined, options?: { cents?: boolean }): string {
    if (value === null || value === undefined || Number.isNaN(value)) {
      return EMPTY;
    }
    const hasCents = options?.cents ?? !Number.isInteger(value);
    return (hasCents ? CAD_CENTS : CAD_WHOLE).format(value);
  },
};

export const Rate = {
  format(value: number | null | undefined, decimals = 2): string {
    if (value === null || value === undefined || Number.isNaN(value)) {
      return EMPTY;
    }
    const pct = new Intl.NumberFormat('en-CA', {
      style: 'percent',
      minimumFractionDigits: 0,
      maximumFractionDigits: decimals,
    });
    return pct.format(value);
  },
};

export const Factor = {
  format(value: number | null | undefined, decimals = 4): string {
    if (value === null || value === undefined || Number.isNaN(value)) {
      return EMPTY;
    }
    return new Intl.NumberFormat('en-CA', {
      minimumFractionDigits: 0,
      maximumFractionDigits: decimals,
    }).format(value);
  },
};

export const Count = {
  format(value: number | null | undefined): string {
    if (value === null || value === undefined || Number.isNaN(value)) {
      return EMPTY;
    }
    return INT.format(value);
  },
};

export const Year = {
  format(value: number | null | undefined): string {
    if (value === null || value === undefined || Number.isNaN(value)) {
      return EMPTY;
    }
    return YEAR.format(Math.trunc(value));
  },
};

export const Day = {
  format(isoDate: string | null | undefined): string {
    return isoDate && isoDate.length > 0 ? isoDate : EMPTY;
  },
};

export const Month = {
  format(isoMonth: string | null | undefined): string {
    return isoMonth && isoMonth.length > 0 ? isoMonth : EMPTY;
  },
};

const KNOWN_ACRONYMS: Record<string, string> = {
  RRSP: 'RRSP',
  RRIF: 'RRIF',
  TFSA: 'TFSA',
  FHSA: 'FHSA',
  RESP: 'RESP',
  LIRA: 'LIRA',
  LIF: 'LIF',
  LRIF: 'LRIF',
  RLIF: 'RLIF',
  PRIF: 'PRIF',
  CPP: 'CPP',
  OAS: 'OAS',
  GIS: 'GIS',
  CESG: 'CESG',
  CLB: 'CLB',
  EAP: 'EAP',
  AIP: 'AIP',
  CDA: 'CDA',
  GRIP: 'GRIP',
  ERDTOH: 'ERDTOH',
  NERDTOH: 'NERDTOH',
  RDTOH: 'RDTOH',
  HELOC: 'HELOC',
  HST: 'HST',
  CCA: 'CCA',
  HBP: 'HBP',
  LLP: 'LLP',
  TOSI: 'TOSI',
  AMT: 'AMT',
  ISC: 'ISC',
  ACB: 'ACB',
  FMV: 'FMV',
  USD: 'USD',
  CAD: 'CAD',
};

/**
 * Formats an API enum token into readable sentence case (preserving known acronyms).
 * Optional lookup map is checked first (e.g. from /api/v1/names or /api/v1/plan-amounts).
 */
export function enumLabel(
  value: string | null | undefined,
  labels?: Record<string, string>,
): string {
  if (!value) {
    return EMPTY;
  }
  if (labels && labels[value]) {
    return labels[value];
  }
  const words = value.split('_').filter(Boolean);
  if (words.length === 0) {
    return value;
  }
  return words
    .map((word, idx) => {
      const upper = word.toUpperCase();
      if (KNOWN_ACRONYMS[upper]) {
        return KNOWN_ACRONYMS[upper];
      }
      const lower = word.toLowerCase();
      return idx === 0 ? lower.charAt(0).toUpperCase() + lower.slice(1) : lower;
    })
    .join(' ');
}

/** Converts an optional numeric input value to a finite number or undefined. */
export function optNum(value: number | string | null | undefined): number | undefined {
  if (typeof value === 'number') {
    return Number.isFinite(value) ? value : undefined;
  }
  if (typeof value === 'string' && value.trim() !== '') {
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : undefined;
  }
  return undefined;
}

/** Converts an optional integer input value to an integer or undefined. */
export function parseOptionalInt(value: number | string | null | undefined): number | undefined {
  const num = optNum(value);
  return num === undefined ? undefined : Math.trunc(num);
}
