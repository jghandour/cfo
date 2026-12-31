import { computed, ref, watch } from 'vue';
import { ApiError, deleteJson, getJson, postJson, putJson, type ProblemDetail } from '@/api/client';
import type { components } from '@/api/schema';
import { loadNames } from '@/stores/sources';
import { currentPlan } from '@/stores/planStore';

export type ReconcileRequest = components['schemas']['ReconcileRequest'];
export type ReconcileResponse = components['schemas']['ReconcileResponse'];
export type FiledReturn = components['schemas']['FiledReturn'];
export type CorporateTaxYear = components['schemas']['CorporateTaxYear'];
export type ComplianceRequest = components['schemas']['ComplianceRequest'];
export type ComplianceResponse = components['schemas']['ComplianceResponse'];
export type DividendEvent = components['schemas']['ComplianceRequest.DividendEvent'];
export type RedemptionEvent = components['schemas']['ComplianceRequest.RedemptionEvent'];
export type EstateFreezeEvent = components['schemas']['ComplianceRequest.EstateFreezeEvent'];
export type WindUpEvent = components['schemas']['ComplianceRequest.WindUpEvent'];
export type GifiRequest = components['schemas']['GifiRequest'];
export type GifiResponse = components['schemas']['GifiResponse'];
export type GifiLine = components['schemas']['GifiRequest.GifiLine'];
export type CalculatorYears = components['schemas']['CalculatorYears'];
export type ProvinceCode = NonNullable<ComplianceRequest['province']>;

export interface LocalBook {
  file: string;
  name?: string | null;
}

export interface BooksFiscalYear {
  id: string;
  label: string;
  year: number;
  taxYearStart: string;
  taxYearEnd: string;
  corporateTaxYear: CorporateTaxYear;
  filed: FiledReturn;
  compliance: {
    specifiedForeignPropertyCost: number;
    hasShareholdersTenPercentOrMore: boolean;
    hasRelatedOrAssociatedCorporations: boolean;
    dividends: DividendEvent[];
    redemptions: RedemptionEvent[];
    estateFreeze: EstateFreezeEvent | null;
    windUp: WindUpEvent | null;
  };
  completedFilings: Record<string, boolean>;
  completedMinuteBook: Record<string, boolean>;
  gifi: {
    assets: GifiLine[];
    liabilities: GifiLine[];
    equity: GifiLine[];
    revenue: GifiLine[];
    expenses: GifiLine[];
    incomeTaxes: GifiLine[];
    roundingLine: string;
    schedule1LineA: number | null;
    lineLabels: Record<string, string>;
  };
}

export interface CorporateBooksDocument {
  name: string;
  corporationId: string;
  corporationName: string;
  province: ProvinceCode | '';
  businessNumber: string;
  fiscalYears: BooksFiscalYear[];
}

const STORAGE_KEY = 'cfo.books.active.v1';
const FILE_STORAGE_KEY = 'cfo.books.activeFile.v1';

export const defaultBookYear = ref<number>(new Date().getFullYear());

export function createDefaultFiscalYear(year: number, corporationId: string): BooksFiscalYear {
  return {
    id: `fy-${year}`,
    label: `FY ${year}`,
    year,
    taxYearStart: `${year}-01-01`,
    taxYearEnd: `${year}-12-31`,
    corporateTaxYear: {
      id: corporationId,
      activeBusinessIncome: 100000,
      investmentIncome: {
        interest: 20000,
      },
    },
    filed: {},
    compliance: {
      specifiedForeignPropertyCost: 0,
      hasShareholdersTenPercentOrMore: true,
      hasRelatedOrAssociatedCorporations: false,
      dividends: [],
      redemptions: [],
      estateFreeze: null,
      windUp: null,
    },
    completedFilings: {},
    completedMinuteBook: {},
    gifi: {
      assets: [
        { code: '1001', amount: 50000.0 },
        { code: '1180', amount: 100000.0 },
      ],
      liabilities: [{ code: '2620', amount: 20000.0 }],
      equity: [
        { code: '3500', amount: 100.0 },
        { code: '3600', amount: 129900.0 },
      ],
      revenue: [{ code: '8090', amount: 20000.0 }],
      expenses: [{ code: '8860', amount: 2500.0 }],
      incomeTaxes: [],
      roundingLine: '3600',
      schedule1LineA: null,
      lineLabels: {
        '1001': 'Cash and deposits',
        '1180': 'Short-term investments',
        '2620': 'Accounts payable and accrued liabilities',
        '3500': 'Common shares',
        '3600': 'Retained earnings',
        '8090': 'Investment revenue',
        '8860': 'Professional fees',
      },
    },
  };
}

function createZeroedFiscalYear(year: number, corporationId: string): BooksFiscalYear {
  return {
    id: `fy-${year}`,
    label: `FY ${year}`,
    year,
    taxYearStart: `${year}-01-01`,
    taxYearEnd: `${year}-12-31`,
    corporateTaxYear: {
      id: corporationId,
    },
    filed: {},
    compliance: {
      specifiedForeignPropertyCost: 0,
      hasShareholdersTenPercentOrMore: true,
      hasRelatedOrAssociatedCorporations: false,
      dividends: [],
      redemptions: [],
      estateFreeze: null,
      windUp: null,
    },
    completedFilings: {},
    completedMinuteBook: {},
    gifi: {
      assets: [],
      liabilities: [],
      equity: [],
      revenue: [],
      expenses: [],
      incomeTaxes: [],
      roundingLine: '3600',
      schedule1LineA: null,
      lineLabels: {},
    },
  };
}

function normalizeFiscalYear(raw: Partial<BooksFiscalYear> | null | undefined, corpId: string): BooksFiscalYear {
  const year = typeof raw?.year === 'number' && Number.isFinite(raw.year) ? raw.year : defaultBookYear.value;
  const base = createZeroedFiscalYear(year, corpId);
  const comp = raw?.compliance;
  const gifi = raw?.gifi;
  return {
    id: typeof raw?.id === 'string' && raw.id.trim().length > 0 ? raw.id : base.id,
    label: typeof raw?.label === 'string' && raw.label.trim().length > 0 ? raw.label : base.label,
    year,
    taxYearStart: typeof raw?.taxYearStart === 'string' && raw.taxYearStart ? raw.taxYearStart : base.taxYearStart,
    taxYearEnd: typeof raw?.taxYearEnd === 'string' && raw.taxYearEnd ? raw.taxYearEnd : base.taxYearEnd,
    corporateTaxYear:
      raw?.corporateTaxYear && typeof raw.corporateTaxYear === 'object'
        ? { ...base.corporateTaxYear, ...raw.corporateTaxYear, id: corpId }
        : base.corporateTaxYear,
    filed: raw?.filed && typeof raw.filed === 'object' ? { ...raw.filed } : {},
    compliance: {
      specifiedForeignPropertyCost:
        typeof comp?.specifiedForeignPropertyCost === 'number' ? comp.specifiedForeignPropertyCost : 0,
      hasShareholdersTenPercentOrMore:
        typeof comp?.hasShareholdersTenPercentOrMore === 'boolean' ? comp.hasShareholdersTenPercentOrMore : true,
      hasRelatedOrAssociatedCorporations:
        typeof comp?.hasRelatedOrAssociatedCorporations === 'boolean'
          ? comp.hasRelatedOrAssociatedCorporations
          : false,
      dividends: Array.isArray(comp?.dividends) ? comp.dividends : [],
      redemptions: Array.isArray(comp?.redemptions) ? comp.redemptions : [],
      estateFreeze: comp?.estateFreeze ?? null,
      windUp: comp?.windUp ?? null,
    },
    completedFilings:
      raw?.completedFilings && typeof raw.completedFilings === 'object' ? { ...raw.completedFilings } : {},
    completedMinuteBook:
      raw?.completedMinuteBook && typeof raw.completedMinuteBook === 'object' ? { ...raw.completedMinuteBook } : {},
    gifi: {
      assets: Array.isArray(gifi?.assets) ? gifi.assets : base.gifi.assets,
      liabilities: Array.isArray(gifi?.liabilities) ? gifi.liabilities : base.gifi.liabilities,
      equity: Array.isArray(gifi?.equity) ? gifi.equity : base.gifi.equity,
      revenue: Array.isArray(gifi?.revenue) ? gifi.revenue : base.gifi.revenue,
      expenses: Array.isArray(gifi?.expenses) ? gifi.expenses : base.gifi.expenses,
      incomeTaxes: Array.isArray(gifi?.incomeTaxes) ? gifi.incomeTaxes : base.gifi.incomeTaxes,
      roundingLine: typeof gifi?.roundingLine === 'string' ? gifi.roundingLine : base.gifi.roundingLine,
      schedule1LineA: typeof gifi?.schedule1LineA === 'number' ? gifi.schedule1LineA : null,
      lineLabels:
        gifi?.lineLabels && typeof gifi.lineLabels === 'object' ? { ...gifi.lineLabels } : base.gifi.lineLabels,
    },
  };
}

export function createBlankBooks(defaultProvince: ProvinceCode | '' = ''): CorporateBooksDocument {
  const year = defaultBookYear.value;
  const corpId = 'holdco';
  return {
    name: `HoldCo ${year}`,
    corporationId: corpId,
    corporationName: 'HoldCo Inc.',
    province: defaultProvince,
    businessNumber: '',
    fiscalYears: [createDefaultFiscalYear(year, corpId)],
  };
}

export const currentBooks = ref<CorporateBooksDocument>(createBlankBooks());
export const currentBooksFile = ref<string | null>(null);
export const activeFiscalYearId = ref<string>(currentBooks.value.fiscalYears[0]?.id ?? `fy-${defaultBookYear.value}`);
export const savedBooks = ref<LocalBook[]>([]);
export const serverBooksEnabled = ref<boolean>(false);
export const availableProvinces = ref<ProvinceCode[]>([]);
export const availableYears = ref<number[]>([defaultBookYear.value]);

export const reconcileResponse = ref<ReconcileResponse | null>(null);
export const reconcileProblem = ref<ProblemDetail | null>(null);
export const reconcileRunning = ref<boolean>(false);
export const reconcileDirty = ref<boolean>(false);

export const complianceResponse = ref<ComplianceResponse | null>(null);
export const complianceProblem = ref<ProblemDetail | null>(null);
export const complianceRunning = ref<boolean>(false);

export const gifiResponse = ref<GifiResponse | null>(null);
export const gifiProblem = ref<ProblemDetail | null>(null);
export const gifiRunning = ref<boolean>(false);
export const gifiDirty = ref<boolean>(false);

let reconcileAbort: AbortController | null = null;
let reconcileSeq = 0;
let complianceAbort: AbortController | null = null;
let complianceSeq = 0;
let gifiAbort: AbortController | null = null;
let gifiSeq = 0;
let booksEditedByUser = false;
let suppressUserEditTracking = false;

function isAbortError(err: unknown): boolean {
  return err instanceof DOMException && err.name === 'AbortError';
}

function cleanOptionalDate(value: string | null | undefined): string | undefined {
  if (!value) return undefined;
  const trimmed = value.trim();
  return trimmed.length > 0 ? trimmed : undefined;
}

export function clearActiveResults(): void {
  reconcileAbort?.abort();
  complianceAbort?.abort();
  gifiAbort?.abort();
  reconcileResponse.value = null;
  reconcileProblem.value = null;
  reconcileRunning.value = false;
  reconcileDirty.value = false;
  complianceResponse.value = null;
  complianceProblem.value = null;
  complianceRunning.value = false;
  gifiResponse.value = null;
  gifiProblem.value = null;
  gifiRunning.value = false;
  gifiDirty.value = false;
}

export const activeFiscalYear = computed<BooksFiscalYear>(() => {
  const found = currentBooks.value.fiscalYears.find((fy) => fy.id === activeFiscalYearId.value);
  return found ?? currentBooks.value.fiscalYears[0]!;
});

export const activeCorporationReconciliation = computed(() => {
  const corpId = currentBooks.value.corporationId;
  return reconcileResponse.value?.reconciliations?.[corpId] ?? null;
});

export const activeCorporationTax = computed(() => {
  const corpId = currentBooks.value.corporationId;
  return reconcileResponse.value?.calculated?.corporations?.[corpId] ?? null;
});

function persistLocal(): void {
  if (typeof window === 'undefined') return;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(currentBooks.value));
    if (currentBooksFile.value) {
      window.localStorage.setItem(FILE_STORAGE_KEY, currentBooksFile.value);
    } else {
      window.localStorage.removeItem(FILE_STORAGE_KEY);
    }
  } catch {
    // Ignore storage quota errors
  }
}

watch(
  currentBooks,
  () => {
    if (!suppressUserEditTracking) {
      booksEditedByUser = true;
    }
    persistLocal();
  },
  { deep: true, flush: 'sync' },
);
watch(currentBooksFile, persistLocal);

watch(
  [activeFiscalYearId, () => currentBooks.value.province, () => currentBooks.value.corporationId],
  () => {
    if (!suppressUserEditTracking) {
      booksEditedByUser = true;
    }
    clearActiveResults();
  },
  { flush: 'sync' },
);

watch(
  () => [activeFiscalYear.value.corporateTaxYear, activeFiscalYear.value.filed, activeFiscalYear.value.taxYearStart, activeFiscalYear.value.taxYearEnd],
  () => {
    if (reconcileResponse.value) {
      reconcileDirty.value = true;
    }
  },
  { deep: true },
);

watch(
  () => activeFiscalYear.value.gifi,
  () => {
    if (gifiResponse.value) {
      gifiDirty.value = true;
    }
  },
  { deep: true },
);

export function loadBooksDocument(doc: Partial<CorporateBooksDocument>, file: string | null): void {
  const fallback = createBlankBooks(availableProvinces.value[0] ?? '');
  const corpId =
    typeof doc.corporationId === 'string' && doc.corporationId.trim().length > 0
      ? doc.corporationId.trim()
      : fallback.corporationId;
  const years =
    Array.isArray(doc.fiscalYears) && doc.fiscalYears.length > 0
      ? doc.fiscalYears.map((fy) => normalizeFiscalYear(fy, corpId))
      : fallback.fiscalYears;
  currentBooks.value = {
    name: typeof doc.name === 'string' && doc.name.trim().length > 0 ? doc.name : fallback.name,
    corporationId: corpId,
    corporationName:
      typeof doc.corporationName === 'string' && doc.corporationName.trim().length > 0
        ? doc.corporationName
        : fallback.corporationName,
    province: (doc.province as ProvinceCode | '' | undefined) || fallback.province,
    businessNumber: typeof doc.businessNumber === 'string' ? doc.businessNumber : '',
    fiscalYears: years,
  };
  currentBooksFile.value = file;
  activeFiscalYearId.value = years[0]!.id;
  clearActiveResults();
}

export function createNewBooks(): void {
  loadBooksDocument(createBlankBooks(availableProvinces.value[0] ?? ''), null);
}

export function addFiscalYear(year: number): void {
  const existing = currentBooks.value.fiscalYears.find((fy) => fy.year === year);
  if (existing) {
    activeFiscalYearId.value = existing.id;
    return;
  }
  const fy = createDefaultFiscalYear(year, currentBooks.value.corporationId);
  const nextOpening = activeCorporationReconciliation.value?.nextOpening;
  if (nextOpening && year === activeFiscalYear.value.year + 1) {
    fy.corporateTaxYear = {
      ...fy.corporateTaxYear,
      opening: JSON.parse(JSON.stringify(nextOpening)),
    };
  }
  currentBooks.value.fiscalYears.push(fy);
  currentBooks.value.fiscalYears.sort((a, b) => b.year - a.year);
  activeFiscalYearId.value = fy.id;
}

export async function refreshSavedBooks(): Promise<void> {
  try {
    const list = await getJson<LocalBook[]>('/api/v1/books');
    savedBooks.value = list;
    serverBooksEnabled.value = true;
  } catch (err) {
    savedBooks.value = [];
    if (err instanceof ApiError && err.status === 404) {
      serverBooksEnabled.value = false;
    } else {
      serverBooksEnabled.value = false;
    }
  }
}

export async function openSavedBooks(file: string): Promise<void> {
  const doc = await getJson<Partial<CorporateBooksDocument>>(`/api/v1/books/${encodeURIComponent(file)}`);
  loadBooksDocument(doc, file);
}

export async function reloadCurrentBooks(): Promise<void> {
  if (!currentBooksFile.value) return;
  await openSavedBooks(currentBooksFile.value);
}

export async function saveCurrentBooks(file: string): Promise<void> {
  const clean = file.endsWith('.json') ? file : `${file}.json`;
  await putJson(`/api/v1/books/${encodeURIComponent(clean)}`, currentBooks.value);
  currentBooksFile.value = clean;
  await refreshSavedBooks();
}

export async function deleteSavedBooks(file: string): Promise<void> {
  await deleteJson(`/api/v1/books/${encodeURIComponent(file)}`);
  if (currentBooksFile.value === file) {
    currentBooksFile.value = null;
  }
  await refreshSavedBooks();
}

export async function runReconcile(): Promise<void> {
  const fy = activeFiscalYear.value;
  const corpId = currentBooks.value.corporationId || 'holdco';
  const cleanedFiled: FiledReturn = {};
  for (const [k, v] of Object.entries(fy.filed)) {
    if (v !== null && v !== undefined) {
      (cleanedFiled as Record<string, number>)[k] = v;
    }
  }
  const request: ReconcileRequest = {
    taxReturn: {
      year: fy.year,
      corporations: [
        {
          ...fy.corporateTaxYear,
          id: corpId,
          province: currentBooks.value.province || undefined,
          taxYearStart: cleanOptionalDate(fy.taxYearStart),
          taxYearEnd: cleanOptionalDate(fy.taxYearEnd),
        },
      ],
    },
    filed: Object.keys(cleanedFiled).length > 0 ? { [corpId]: cleanedFiled } : {},
  };

  reconcileAbort?.abort();
  const controller = new AbortController();
  reconcileAbort = controller;
  const seq = ++reconcileSeq;

  reconcileRunning.value = true;
  reconcileProblem.value = null;
  try {
    const res = await postJson<ReconcileRequest, ReconcileResponse>(
      '/api/v1/accounting/reconcile',
      request,
      controller.signal,
    );
    if (seq !== reconcileSeq) return;
    reconcileResponse.value = res;
    reconcileDirty.value = false;
  } catch (err) {
    if (isAbortError(err) || seq !== reconcileSeq) return;
    reconcileResponse.value = null;
    reconcileProblem.value =
      err instanceof ApiError ? err.problem : { title: 'Reconciliation failed', detail: String(err) };
  } finally {
    if (seq === reconcileSeq) {
      reconcileRunning.value = false;
    }
  }
}

export async function runCompliance(): Promise<void> {
  const fy = activeFiscalYear.value;
  const start = cleanOptionalDate(fy.taxYearStart);
  const end = cleanOptionalDate(fy.taxYearEnd);
  if (!start || !end) {
    complianceResponse.value = null;
    complianceProblem.value = {
      title: 'Tax year dates required',
      detail: 'Enter both tax year start and tax year end dates.',
    };
    return;
  }

  const dividends: DividendEvent[] = [];
  for (const div of fy.compliance.dividends) {
    const payableDate = cleanOptionalDate(div.payableDate);
    if (!payableDate || typeof div.amount !== 'number' || div.amount <= 0) continue;
    dividends.push({
      type: div.type,
      payableDate,
      paidDate: cleanOptionalDate(div.paidDate),
      amount: div.amount,
    });
  }

  const redemptions: RedemptionEvent[] = [];
  for (const red of fy.compliance.redemptions) {
    const date = cleanOptionalDate(red.date);
    if (!date || typeof red.redemptionProceeds !== 'number' || red.redemptionProceeds <= 0) continue;
    redemptions.push({
      date,
      redemptionProceeds: red.redemptionProceeds,
      paidUpCapital: typeof red.paidUpCapital === 'number' ? red.paidUpCapital : 0,
    });
  }

  const efDate = cleanOptionalDate(fy.compliance.estateFreeze?.date);
  const estateFreeze =
    fy.compliance.estateFreeze && efDate
      ? { type: fy.compliance.estateFreeze.type, date: efDate }
      : undefined;

  const wuDate = cleanOptionalDate(fy.compliance.windUp?.resolutionDate);
  const windUp =
    fy.compliance.windUp && wuDate
      ? {
          type: fy.compliance.windUp.type,
          resolutionDate: wuDate,
          discontinuanceDate: cleanOptionalDate(fy.compliance.windUp.discontinuanceDate),
        }
      : undefined;

  const request: ComplianceRequest = {
    province: currentBooks.value.province || undefined,
    taxYearStart: start,
    taxYearEnd: end,
    specifiedForeignPropertyCost: fy.compliance.specifiedForeignPropertyCost ?? 0,
    hasShareholdersTenPercentOrMore: fy.compliance.hasShareholdersTenPercentOrMore,
    hasRelatedOrAssociatedCorporations: fy.compliance.hasRelatedOrAssociatedCorporations,
    dividends,
    redemptions,
    estateFreeze,
    windUp,
  };

  complianceAbort?.abort();
  const controller = new AbortController();
  complianceAbort = controller;
  const seq = ++complianceSeq;

  complianceRunning.value = true;
  complianceProblem.value = null;
  try {
    const res = await postJson<ComplianceRequest, ComplianceResponse>(
      '/api/v1/accounting/compliance',
      request,
      controller.signal,
    );
    if (seq !== complianceSeq) return;
    complianceResponse.value = res;
  } catch (err) {
    if (isAbortError(err) || seq !== complianceSeq) return;
    complianceResponse.value = null;
    complianceProblem.value =
      err instanceof ApiError ? err.problem : { title: 'Compliance check failed', detail: String(err) };
  } finally {
    if (seq === complianceSeq) {
      complianceRunning.value = false;
    }
  }
}

export async function runGifi(): Promise<void> {
  const fy = activeFiscalYear.value;
  const cleanLines = (lines: GifiLine[]) =>
    lines
      .filter((l) => typeof l.code === 'string' && l.code.trim().length > 0 && typeof l.amount === 'number')
      .map((l) => ({ code: l.code.trim(), amount: l.amount }));

  const assets = cleanLines(fy.gifi.assets);
  const liabilities = cleanLines(fy.gifi.liabilities);
  const equity = cleanLines(fy.gifi.equity);
  const bsCodes = new Set([...assets, ...liabilities, ...equity].map((l) => l.code));
  const roundingLine =
    fy.gifi.roundingLine && bsCodes.has(fy.gifi.roundingLine)
      ? fy.gifi.roundingLine
      : (equity[0]?.code ?? assets[0]?.code ?? liabilities[0]?.code ?? undefined);

  const request: GifiRequest = {
    assets,
    liabilities,
    equity,
    revenue: cleanLines(fy.gifi.revenue),
    expenses: cleanLines(fy.gifi.expenses),
    incomeTaxes: cleanLines(fy.gifi.incomeTaxes),
    roundingLine,
    schedule1LineA: fy.gifi.schedule1LineA ?? undefined,
  };

  gifiAbort?.abort();
  const controller = new AbortController();
  gifiAbort = controller;
  const seq = ++gifiSeq;

  gifiRunning.value = true;
  gifiProblem.value = null;
  try {
    const res = await postJson<GifiRequest, GifiResponse>('/api/v1/accounting/gifi', request, controller.signal);
    if (seq !== gifiSeq) return;
    gifiResponse.value = res;
    gifiDirty.value = false;
  } catch (err) {
    if (isAbortError(err) || seq !== gifiSeq) return;
    gifiResponse.value = null;
    gifiProblem.value = err instanceof ApiError ? err.problem : { title: 'GIFI generation failed', detail: String(err) };
  } finally {
    if (seq === gifiSeq) {
      gifiRunning.value = false;
    }
  }
}

export function carryOpeningToPlan(targetCorpId?: string): { carried: boolean; message: string } {
  const nextOpening = activeCorporationReconciliation.value?.nextOpening;
  if (!nextOpening) {
    return { carried: false, message: 'Run T2 Check & Balances first to compute next year opening balances.' };
  }
  const corpId = targetCorpId ?? currentBooks.value.corporationId;
  const corps = currentPlan.value.corporations ?? [];
  if (corps.length === 0) {
    return {
      carried: false,
      message: 'No corporation exists in the active Plan yet. Add a corporation in Plan → Businesses first.',
    };
  }
  const target = corps.find((c) => c.id === corpId);
  if (!target) {
    const ids = corps.map((c) => c.id).filter(Boolean).join(', ');
    return {
      carried: false,
      message: `No Plan corporation matches ID "${corpId}" (Plan has: ${ids || 'unnamed'}). Set Corporation ID in the Books sidebar to match.`,
    };
  }
  target.opening = JSON.parse(JSON.stringify(nextOpening));
  return {
    carried: true,
    message: `Carried opening balances into Plan corporation "${target.name || target.id}".`,
  };
}

export async function bootstrapBooks(): Promise<void> {
  if (!booksEditedByUser && typeof window !== 'undefined') {
    try {
      const saved = window.localStorage.getItem(STORAGE_KEY);
      const savedFile = window.localStorage.getItem(FILE_STORAGE_KEY);
      if (saved) {
        suppressUserEditTracking = true;
        try {
          loadBooksDocument(JSON.parse(saved) as Partial<CorporateBooksDocument>, savedFile);
        } finally {
          suppressUserEditTracking = false;
        }
      }
    } catch {
      // Ignore corrupt localStorage
    }
  }

  await loadNames();
  try {
    const meta = await getJson<CalculatorYears>('/api/v1/accounting/compliance/years');
    if (typeof meta.thisYear === 'number' && Number.isFinite(meta.thisYear)) {
      defaultBookYear.value = meta.thisYear;
    }
    const provSet = new Set<ProvinceCode>();
    for (const y of meta.years ?? []) {
      for (const p of y.provinces ?? []) {
        if (p.province) provSet.add(p.province as ProvinceCode);
      }
    }
    if (provSet.size > 0) {
      availableProvinces.value = Array.from(provSet);
      if (!currentBooks.value.province) {
        suppressUserEditTracking = true;
        try {
          currentBooks.value.province =
            (meta.defaultProvince as ProvinceCode | undefined) ?? availableProvinces.value[0]!;
        } finally {
          suppressUserEditTracking = false;
        }
      }
    }
    if (meta.years && meta.years.length > 0) {
      availableYears.value = meta.years.map((y) => y.year ?? defaultBookYear.value);
    }
  } catch {
    // Offline / test environment fallback
  }

  await refreshSavedBooks();
}
