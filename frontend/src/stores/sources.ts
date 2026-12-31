import { reactive } from 'vue';
import { getJson } from '@/api/client';

export interface SourceEntry {
  form?: string;
  line?: string;
  act?: string;
  section?: string;
}

export interface OperationSources {
  request?: Record<string, SourceEntry[]>;
  response?: Record<string, SourceEntry[]>;
}

export interface ApiNames {
  provinces?: Record<string, string>;
  jurisdictions?: Record<string, string>;
  lockedInJurisdictions?: Record<string, string>;
  salesTaxes?: Record<string, string>;
  forms?: Record<string, string>;
  acts?: Record<string, string>;
}

const sourcesCache = reactive<Record<string, OperationSources>>({});
const inFlightSources = new Map<string, Promise<OperationSources | null>>();

export const apiNames = reactive<ApiNames>({});
let namesPromise: Promise<ApiNames> | null = null;

export async function loadNames(): Promise<ApiNames> {
  if (namesPromise) {
    return namesPromise;
  }
  namesPromise = getJson<ApiNames>('/api/v1/names')
    .then((data) => {
      Object.assign(apiNames, data);
      return apiNames;
    })
    .catch(() => apiNames);
  return namesPromise;
}

export async function loadOperationSources(operationId: string): Promise<OperationSources | null> {
  if (sourcesCache[operationId]) {
    return sourcesCache[operationId];
  }
  const existing = inFlightSources.get(operationId);
  if (existing) {
    return existing;
  }
  const req = Promise.all([
    loadNames(),
    getJson<OperationSources>(`/api/v1/sources/${encodeURIComponent(operationId)}`),
  ])
    .then(([, data]) => {
      sourcesCache[operationId] = data;
      return data;
    })
    .catch(() => null)
    .finally(() => {
      inFlightSources.delete(operationId);
    });
  inFlightSources.set(operationId, req);
  return req;
}

export function formatSourceLabel(
  operationId: string,
  side: 'request' | 'response',
  path: string,
): string | null {
  const op = sourcesCache[operationId];
  const entries = op?.[side]?.[path];
  if (!entries || entries.length === 0) {
    return null;
  }
  return entries
    .map((entry) => {
      if (entry.form && entry.line) {
        const formName = apiNames.forms?.[entry.form] ?? entry.form;
        return `${formName} ${entry.line}`;
      }
      if (entry.act && entry.section) {
        const actName = apiNames.acts?.[entry.act] ?? entry.act;
        return `${actName} s. ${entry.section}`;
      }
      return '';
    })
    .filter(Boolean)
    .join(', ') || null;
}

export function provinceName(code: string | null | undefined): string {
  if (!code) {
    return '';
  }
  return apiNames.provinces?.[code] ?? code;
}

export function statuteLabel(act: string | null | undefined, section: string | null | undefined): string {
  if (!act && !section) {
    return '';
  }
  const actName = act ? (apiNames.acts?.[act] ?? act) : '';
  return section ? `${actName} s. ${section}`.trim() : actName;
}


export function salesTaxName(code: string | null | undefined): string {
  if (!code) {
    return '';
  }
  return apiNames.salesTaxes?.[code] ?? code;
}
