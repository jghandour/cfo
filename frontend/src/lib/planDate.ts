import type { components } from '@/api/schema';

export type PlanDate = components['schemas']['PlanDate'];
export type ProjectionRequest = components['schemas']['ProjectionRequest'];

export type PlanDateType = Exclude<PlanDate['_type'], 'YEAR_AFTER'>;

export interface PlanDateOption {
  key: string;
  label: string;
  type: PlanDateType;
  needsDate?: boolean;
  needsAge?: boolean;
  build: (param?: string | number) => PlanDate;
}

export interface PlanDateContext {
  allowedTypes?: readonly PlanDateType[];
  excludeCorporationId?: string;
}

export function unwrapYearAfter(value: PlanDate | null | undefined): {
  inner: Exclude<PlanDate, { _type: 'YEAR_AFTER' }> | null;
  yearAfter: boolean;
} {
  if (!value) {
    return { inner: null, yearAfter: false };
  }
  if (value._type === 'YEAR_AFTER') {
    const inner = value.event._type === 'YEAR_AFTER' ? null : value.event;
    return { inner, yearAfter: true };
  }
  return { inner: value, yearAfter: false };
}

export function wrapYearAfter(
  inner: Exclude<PlanDate, { _type: 'YEAR_AFTER' }> | null,
  yearAfter: boolean,
): PlanDate | null {
  if (!inner) {
    return null;
  }
  if (yearAfter && inner._type !== 'DATE') {
    return { _type: 'YEAR_AFTER', event: inner };
  }
  return inner;
}

export function buildPlanDateOptions(
  plan: Partial<ProjectionRequest> | null | undefined,
  context?: PlanDateContext,
): PlanDateOption[] {
  const allow = (t: PlanDateType): boolean =>
    !context?.allowedTypes || context.allowedTypes.includes(t);

  const options: PlanDateOption[] = [];
  const allPeople = plan?.people ?? [];
  const people = allPeople.filter((p) => p._type === 'TAXPAYER');
  const dependants = allPeople.filter((p) => p._type === 'DEPENDANT');
  const accounts = plan?.accounts ?? [];
  const corporations = plan?.corporations ?? [];
  const properties = plan?.properties ?? [];

  if (allow('DATE')) {
    options.push({
      key: 'DATE',
      label: 'A date…',
      type: 'DATE',
      needsDate: true,
      build: (date) => ({ _type: 'DATE', date: String(date || plan?.startDate || '') }),
    });
  }

  if (allow('AGE')) {
    for (const p of people) {
      if (!p.id) continue;
      const name = p.name || p.id;
      options.push({
        key: `AGE:${p.id}`,
        label: `${name} turns…`,
        type: 'AGE',
        needsAge: true,
        build: (age) => ({ _type: 'AGE', personId: p.id, age: Number(age || 65) }),
      });
    }
  }

  if (allow('YOUNGEST_DEPENDANT_AGE') && dependants.length > 0) {
    options.push({
      key: 'YOUNGEST_DEPENDANT_AGE',
      label: 'Youngest dependant turns…',
      type: 'YOUNGEST_DEPENDANT_AGE',
      needsAge: true,
      build: (age) => ({ _type: 'YOUNGEST_DEPENDANT_AGE', age: Number(age || 18) }),
    });
  }

  if (allow('RETIREMENT')) {
    for (const p of people) {
      if (!p.id) continue;
      const name = p.name || p.id;
      options.push({
        key: `RETIREMENT:${p.id}`,
        label: `${name} retires`,
        type: 'RETIREMENT',
        build: () => ({ _type: 'RETIREMENT', personId: p.id }),
      });
    }
  }

  if (allow('PENSION_START')) {
    for (const p of people) {
      if (!p.id) continue;
      const name = p.name || p.id;
      options.push({
        key: `PENSION_START:${p.id}:CPP`,
        label: `${name}'s CPP starts`,
        type: 'PENSION_START',
        build: () => ({ _type: 'PENSION_START', personId: p.id, pension: 'CPP' }),
      });
      options.push({
        key: `PENSION_START:${p.id}:OAS`,
        label: `${name}'s OAS starts`,
        type: 'PENSION_START',
        build: () => ({ _type: 'PENSION_START', personId: p.id, pension: 'OAS' }),
      });
    }
  }

  if (allow('DEATH')) {
    for (const p of people) {
      if (!p.id) continue;
      const name = p.name || p.id;
      options.push({
        key: `DEATH:${p.id}`,
        label: `${name}'s death`,
        type: 'DEATH',
        build: () => ({ _type: 'DEATH', personId: p.id }),
      });
    }
  }

  if (allow('FIRST_DEATH') && people.length > 1) {
    options.push({
      key: 'FIRST_DEATH',
      label: 'First death',
      type: 'FIRST_DEATH',
      build: () => ({ _type: 'FIRST_DEATH' }),
    });
  }

  if (allow('LAST_DEATH') && people.length > 1) {
    options.push({
      key: 'LAST_DEATH',
      label: 'Last death',
      type: 'LAST_DEATH',
      build: () => ({ _type: 'LAST_DEATH' }),
    });
  }

  if (allow('CONVERSION')) {
    for (const acc of accounts) {
      if (!acc.id || (acc._type !== 'RRSP' && acc._type !== 'LIRA')) continue;
      const name = acc.name || acc.id;
      const target = acc._type === 'LIRA' ? 'LIF' : 'RRIF';
      options.push({
        key: `CONVERSION:${acc.id}`,
        label: `${name} converts to ${target}`,
        type: 'CONVERSION',
        build: () => ({ _type: 'CONVERSION', accountId: acc.id }),
      });
    }
  }

  if (allow('CLOSING')) {
    for (const corp of corporations) {
      if (!corp.id || corp.id === context?.excludeCorporationId) continue;
      const name = corp.name || corp.id;
      options.push({
        key: `CLOSING:${corp.id}`,
        label: `${name} closes`,
        type: 'CLOSING',
        build: () => ({ _type: 'CLOSING', corporationId: corp.id }),
      });
    }
  }

  if (allow('SALE')) {
    for (const prop of properties) {
      if (!prop.id) continue;
      const name = prop.name || prop.id;
      options.push({
        key: `SALE:${prop.id}`,
        label: `${name} is sold`,
        type: 'SALE',
        build: () => ({ _type: 'SALE', propertyId: prop.id }),
      });
    }
  }

  return options;
}

export function optionKeyOf(value: PlanDate | null | undefined): string {
  const { inner } = unwrapYearAfter(value);
  if (!inner) return '';
  switch (inner._type) {
    case 'DATE':
      return 'DATE';
    case 'AGE':
      return `AGE:${inner.personId}`;
    case 'YOUNGEST_DEPENDANT_AGE':
      return 'YOUNGEST_DEPENDANT_AGE';
    case 'RETIREMENT':
      return `RETIREMENT:${inner.personId}`;
    case 'PENSION_START':
      return `PENSION_START:${inner.personId}:${inner.pension}`;
    case 'DEATH':
      return `DEATH:${inner.personId}`;
    case 'FIRST_DEATH':
      return 'FIRST_DEATH';
    case 'LAST_DEATH':
      return 'LAST_DEATH';
    case 'CONVERSION':
      return `CONVERSION:${inner.accountId}`;
    case 'CLOSING':
      return `CLOSING:${inner.corporationId}`;
    case 'SALE':
      return `SALE:${inner.propertyId}`;
  }
}

export function formatPlanDate(
  value: PlanDate | null | undefined,
  plan: Partial<ProjectionRequest> | null | undefined,
  emptyLabel = '—',
): string {
  const { inner, yearAfter } = unwrapYearAfter(value);
  if (!inner) {
    return emptyLabel;
  }
  const personName = (id: string) => plan?.people?.find((p) => p.id === id)?.name || id;
  const accountName = (id: string) => plan?.accounts?.find((a) => a.id === id)?.name || id;
  const corpName = (id: string) => plan?.corporations?.find((c) => c.id === id)?.name || id;
  const propName = (id: string) => plan?.properties?.find((p) => p.id === id)?.name || id;

  let base: string;
  switch (inner._type) {
    case 'DATE':
      return inner.date || emptyLabel;
    case 'AGE':
      base = `${personName(inner.personId)} age ${inner.age}`;
      break;
    case 'YOUNGEST_DEPENDANT_AGE':
      base = `Youngest turns ${inner.age}`;
      break;
    case 'RETIREMENT':
      base = `${personName(inner.personId)} retires`;
      break;
    case 'PENSION_START':
      base = `${personName(inner.personId)} ${inner.pension}`;
      break;
    case 'DEATH':
      base = `${personName(inner.personId)}'s death`;
      break;
    case 'FIRST_DEATH':
      base = 'First death';
      break;
    case 'LAST_DEATH':
      base = 'Last death';
      break;
    case 'CONVERSION':
      base = `${accountName(inner.accountId)} converts`;
      break;
    case 'CLOSING':
      base = `${corpName(inner.corporationId)} closes`;
      break;
    case 'SALE':
      base = `${propName(inner.propertyId)} sold`;
      break;
  }
  return yearAfter ? `Jan after ${base}` : base;
}
