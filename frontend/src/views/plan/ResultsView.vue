<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import type { EChartsOption } from 'echarts';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import EChart from '@/components/ui/EChart.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import { Count, Money, Year, enumLabel } from '@/lib/format';
import {
  buildMilestoneAxisTooltip,
  buildMilestoneMarkLine,
  extractChartMilestones,
} from '@/lib/chartMilestones';
import { selectPlanView } from '@/stores/navigation';
import {
  clearInspectedStressCase,
  currentPlan,
  inspectedStressCase,
  isStressStale,
  planVersion,
  projectionResult,
  runForecast,
  stressResult,
} from '@/stores/planStore';
import { dollarBasis, themeMode } from '@/stores/theme';
import type { components } from '@/api/schema';

type ResultsTab = 'overview' | 'years' | 'spending' | 'room' | 'accounts' | 'businesses' | 'estate';
type DependantTab = 'overview' | 'years' | 'accounts' | 'tax';
type DependantYearFilter = 'all' | 'minor' | 'adult';
type YearColumnGroupId = 'income' | 'tax' | 'cashFlow' | 'accounts' | 'corporate' | 'estate';
type YearProjection = components['schemas']['YearProjection'];
type Dependant = components['schemas']['Dependant'];
type PlanAccount = components['schemas']['Account'];
type Estate = components['schemas']['Estate'];

interface DependantAccountRow {
  account: PlanAccount;
  isBeneficiaryResp: boolean;
  sharedResp: boolean;
}

interface DependantShareholdingRow {
  key: string;
  corporationName: string;
  shareClassLabel: string;
  shares: number | null;
}

const DEPENDANT_TABS: ReadonlyArray<{ id: DependantTab; label: string }> = [
  { id: 'overview', label: 'Overview' },
  { id: 'years', label: 'Years' },
  { id: 'accounts', label: 'Accounts' },
  { id: 'tax', label: 'Tax & Dividends' },
];

interface YearColumnDef {
  key: string;
  label: string;
  badge?: string;
  group: YearColumnGroupId;
  bold?: boolean;
  value: (y: YearProjection, basis: 'nominal' | 'real') => number | undefined;
}

const COLUMN_GROUP_LABELS: Record<YearColumnGroupId, string> = {
  income: 'Income',
  tax: 'Tax',
  cashFlow: 'Cash flow',
  accounts: 'Accounts',
  corporate: 'Corporate',
  estate: 'Estate',
};

const YEAR_COLUMNS: readonly YearColumnDef[] = [
  { key: 'income', label: 'Income', group: 'income', value: (y, b) => y[b]?.income },
  { key: 'divEligible', label: 'Eligible div.', badge: 'T5 24', group: 'income', value: (y, b) => y[b]?.dividends?.eligible },
  { key: 'divNonEligible', label: 'Non-elig. div.', badge: 'T5 10', group: 'income', value: (y, b) => y[b]?.dividends?.nonEligible },
  { key: 'divCapital', label: 'Capital div.', badge: 'ITA s. 83(2)', group: 'income', value: (y, b) => y[b]?.dividends?.capital },
  { key: 'cpp', label: 'CPP', group: 'income', value: (y, b) => y[b]?.governmentPensions?.cpp?.total },
  { key: 'oas', label: 'OAS (net)', group: 'income', value: (y, b) => y[b]?.governmentPensions?.oas?.net },
  { key: 'gis', label: 'GIS', group: 'income', value: (y, b) => y[b]?.governmentPensions?.gis?.total },

  { key: 'personalTax', label: 'Personal tax', badge: 'T1 43500', group: 'tax', value: (y, b) => y[b]?.personalTax },
  { key: 'corporateTax', label: 'Corp tax', badge: 'T2 770', group: 'tax', value: (y, b) => y[b]?.corporateTax },
  { key: 'trustTax', label: 'Trust tax', group: 'tax', value: (y, b) => y[b]?.trustTax },
  { key: 'taxWithheld', label: 'Tax withheld', group: 'tax', value: (y, b) => y[b]?.taxWithheld },
  { key: 'taxInstalments', label: 'Instalments', group: 'tax', value: (y, b) => y[b]?.taxInstalments },
  { key: 'taxOwing', label: 'Tax owing', group: 'tax', value: (y, b) => y[b]?.taxOwing },

  { key: 'spending', label: 'Spending', group: 'cashFlow', value: (y, b) => y[b]?.spending },
  { key: 'transfers', label: 'Transfers', group: 'cashFlow', value: (y, b) => y[b]?.transfers },
  { key: 'withdrawals', label: 'Withdrawals', group: 'cashFlow', value: (y, b) => y[b]?.withdrawals },
  { key: 'shortfall', label: 'Shortfall', group: 'cashFlow', value: (y, b) => y[b]?.shortfall },

  { key: 'cashBalance', label: 'Cash', group: 'accounts', value: (y, b) => y[b]?.cashBalance },
  { key: 'accountBalances', label: 'Accounts', group: 'accounts', value: (y, b) => y[b]?.accountBalances },
  { key: 'debts', label: 'Debts', group: 'accounts', value: (y, b) => y[b]?.debts },
  { key: 'netWorth', label: 'Net worth', group: 'accounts', bold: true, value: (y, b) => y[b]?.netWorth?.total },

  { key: 'corpReassessedTax', label: 'Corp reassessed', group: 'corporate', value: (y, b) => y[b]?.corporateReassessedTax },
  { key: 'corpPaidSpending', label: 'Corp-paid spending', group: 'corporate', value: (y, b) => y[b]?.spendingPaidByCorporations },
  { key: 'shareholderLoans', label: 'Shareholder loans', group: 'corporate', value: (y, b) => y[b]?.shareholderLoans },
  { key: 'owedToCorps', label: 'Owed to corps', group: 'corporate', value: (y, b) => y[b]?.owedToCorporations },
  { key: 'nwCorps', label: 'Corp net worth', group: 'corporate', value: (y, b) => y[b]?.netWorth?.corporations },

  { key: 'probate', label: 'Probate', group: 'estate', value: (y, b) => y[b]?.probate },
  { key: 'realEstateDeathTax', label: 'Property death tax', group: 'estate', value: (y, b) => y[b]?.realEstateFinalReturnTax },
  { key: 'sharesFinalTax', label: 'Shares final tax', group: 'estate', value: (y, b) => y[b]?.sharesFinalReturnTax },
  { key: 'sharesEstateTax', label: 'Shares estate tax', group: 'estate', value: (y, b) => y[b]?.sharesEstateTax },
  { key: 'giftsByWill', label: 'Gifts by will', group: 'estate', value: (y, b) => y[b]?.charitableGiftsByWill },
  {
    key: 'afterTaxEstate',
    label: 'After-tax estate',
    group: 'estate',
    bold: true,
    value: (y, b) => {
      const rowVal = y[b]?.netWorth?.afterTaxEstate;
      if (rowVal !== undefined && rowVal !== null) return rowVal;
      const last = activeProjection.value?.years?.[activeProjection.value.years.length - 1];
      if (last && y.year === last.year) {
        const end = activeProjection.value?.summary?.milestones?.find((m) => m.type === 'END_OF_PLAN');
        return end?.[b]?.afterTaxEstate;
      }
      return undefined;
    },
  },
];

const activeTab = ref<ResultsTab>('overview');
const selectedScope = ref<string>('household');
const activeDependantTab = ref<DependantTab>('overview');
const dependantYearFilter = ref<DependantYearFilter>('all');
const yearFilter = ref<'all' | 'working' | 'retirement'>('all');
const showChartMilestones = ref(true);
const roomDetailMode = ref<'summary' | 'full'>('summary');
const notionalMode = ref<'closing' | 'movements'>('closing');
const selectedRoomPerson = ref<string>('all');
const selectedCorpId = ref<string>('');
const selectedEstatePersonId = ref<string>('');

watch(planVersion, () => {
  selectedRoomPerson.value = 'all';
  selectedScope.value = 'household';
  activeDependantTab.value = 'overview';
  dependantYearFilter.value = 'all';
  selectedCorpId.value = '';
  selectedEstatePersonId.value = '';
});

const activeProjection = computed(() => inspectedStressCase.value?.projection ?? projectionResult.value);
const summary = computed(() => activeProjection.value?.summary ?? null);

const stressAllFunded = computed(
  () => Boolean(stressResult.value) && (stressResult.value?.summary?.shortRuns?.length ?? 0) === 0,
);

function backToStressTest(): void {
  const target = inspectedStressCase.value?.source ?? 'stress';
  clearInspectedStressCase();
  selectPlanView(target);
}

const totals = computed(() => summary.value?.totals?.[dollarBasis.value] ?? null);
const firstShortfallYear = computed(() => summary.value?.totals?.firstShortfallYear ?? null);
const years = computed(() => activeProjection.value?.years ?? []);

const accountIds = computed(() => {
  const set = new Set<string>();
  for (const y of years.value) {
    for (const id of Object.keys(y.household?.accounts ?? {})) {
      set.add(id);
    }
  }
  return [...set];
});

const respAccountIds = computed(() => {
  const set = new Set<string>();
  for (const y of years.value) {
    for (const [id, val] of Object.entries(y.household?.accounts ?? {})) {
      if (val[dollarBasis.value]?.type === 'RESP' || val.nominal?.type === 'RESP') {
        set.add(id);
      }
    }
  }
  return [...set];
});

const roomPersonIds = computed(() => {
  const set = new Set<string>();
  for (const y of years.value) {
    for (const id of Object.keys(y.household?.contributionRoom ?? {})) {
      set.add(id);
    }
  }
  return [...set];
});

const displayedRoomPersonIds = computed(() =>
  selectedRoomPerson.value === 'all'
    ? roomPersonIds.value
    : roomPersonIds.value.filter((id) => id === selectedRoomPerson.value),
);

const corporationIds = computed(() => {
  const set = new Set<string>();
  for (const y of years.value) {
    for (const id of Object.keys(y.corporations ?? {})) {
      set.add(id);
    }
  }
  return [...set];
});

function personLabel(personId: string): string {
  const person = (currentPlan.value.people ?? []).find((p) => p.id === personId);
  return person?.name || personId;
}

function corpLabel(corpId: string): string {
  const corp = (currentPlan.value.corporations ?? []).find((c) => c.id === corpId);
  return corp?.name || corpId;
}

function accountLabel(accountId: string): string {
  const acc = (currentPlan.value.accounts ?? []).find((a) => a.id === accountId);
  return acc?.name || accountId;
}

function propertyLabel(propertyId: string): string {
  const personal = (currentPlan.value.properties ?? []).find((p) => p.id === propertyId);
  if (personal?.name) return personal.name;
  for (const corp of currentPlan.value.corporations ?? []) {
    const corpProp = (corp.properties ?? []).find((p) => p.id === propertyId);
    if (corpProp?.name) return corpProp.name;
  }
  return propertyId;
}

const filteredYears = computed(() => {
  const retireYear = summary.value?.retirementStartDate
    ? Number(summary.value.retirementStartDate.slice(0, 4))
    : null;
  if (yearFilter.value === 'all' || !retireYear) {
    return years.value;
  }
  return years.value.filter((y) =>
    yearFilter.value === 'working' ? (y.year ?? 0) < retireYear : (y.year ?? 0) >= retireYear,
  );
});

const todayMilestone = computed(() =>
  (summary.value?.milestones ?? []).find((m) => m.type === 'TODAY') ?? null,
);
const retirementMilestone = computed(() =>
  (summary.value?.milestones ?? []).find((m) => m.type === 'RETIREMENT') ?? null,
);
const endOfPlanMilestone = computed(() => {
  const milestones = summary.value?.milestones ?? [];
  return milestones.find((m) => m.type === 'END_OF_PLAN') ?? milestones[milestones.length - 1] ?? null;
});
const endOfPlanNetWorth = computed(() => endOfPlanMilestone.value?.[dollarBasis.value] ?? null);

const heroToHeirs = computed(
  () => endOfPlanNetWorth.value?.toHeirs ?? endOfPlanNetWorth.value?.afterTaxEstate ?? null,
);

const firstYear = computed<YearProjection | null>(() => years.value[0] ?? null);
const lastYear = computed<YearProjection | null>(() => years.value[years.value.length - 1] ?? null);

const dependants = computed<Dependant[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Dependant => p._type === 'DEPENDANT'),
);

const selectedDependant = computed<Dependant | null>(() => {
  if (selectedScope.value === 'household') {
    return null;
  }
  return dependants.value.find((d) => d.id === selectedScope.value) ?? null;
});

const householdScopeFigure = computed(() => {
  if (heroToHeirs.value !== null && heroToHeirs.value !== undefined) {
    return { value: heroToHeirs.value, label: 'To heirs' };
  }
  return {
    value: lastYear.value?.[dollarBasis.value]?.netWorth?.total,
    label: 'Closing net worth',
  };
});

const selectedDependantTotals = computed(() => {
  const dep = selectedDependant.value;
  if (!dep) return null;
  return summary.value?.totals?.dependants?.[dep.id]?.[dollarBasis.value] ?? null;
});

const dependantAccounts = computed<DependantAccountRow[]>(() => {
  const dep = selectedDependant.value;
  if (!dep) return [];
  const owned: DependantAccountRow[] = [];
  const beneficiaryResps: DependantAccountRow[] = [];
  for (const account of currentPlan.value.accounts ?? []) {
    if (account.ownerId === dep.id) {
      owned.push({ account, isBeneficiaryResp: false, sharedResp: false });
    } else if (account._type === 'RESP' && (account.beneficiaryIds ?? []).includes(dep.id)) {
      beneficiaryResps.push({
        account,
        isBeneficiaryResp: true,
        sharedResp: (account.beneficiaryIds?.length ?? 0) > 1,
      });
    }
  }
  return [...owned, ...beneficiaryResps];
});

const dependantShareholdings = computed<DependantShareholdingRow[]>(() => {
  const dep = selectedDependant.value;
  if (!dep) return [];
  const rows: DependantShareholdingRow[] = [];
  for (const corp of currentPlan.value.corporations ?? []) {
    const corpName = corp.name || corp.id;
    const classes = corp.shareClasses ?? [];
    for (const shareholder of corp.shareholders ?? []) {
      if (shareholder.holderId !== dep.id) continue;
      const holdings = shareholder.holdings ?? [];
      if (holdings.length === 0) {
        rows.push({
          key: `${corp.id}-default`,
          corporationName: corpName,
          shareClassLabel: '—',
          shares: null,
        });
      } else {
        for (const [idx, holding] of holdings.entries()) {
          const shareClass = classes.find((sc) => sc.id === holding.shareClassId);
          rows.push({
            key: `${corp.id}-${holding.shareClassId}-${idx}`,
            corporationName: corpName,
            shareClassLabel: shareClass?.name || (shareClass ? enumLabel(shareClass._type) : holding.shareClassId),
            shares: holding.shares,
          });
        }
      }
    }
  }
  return rows;
});

const dependantHasBeneficiaryResp = computed(() =>
  dependantAccounts.value.some((row) => row.isBeneficiaryResp),
);

const filteredDependantYears = computed<YearProjection[]>(() => {
  const dep = selectedDependant.value;
  if (!dep || dependantYearFilter.value === 'all') {
    return years.value;
  }
  return years.value.filter((y) => {
    const age = y.ages?.[dep.id];
    if (age === undefined) return false;
    return dependantYearFilter.value === 'minor' ? age < 18 : age >= 18;
  });
});

const dependantAccountsOption = computed<EChartsOption>(() => {
  const dep = selectedDependant.value;
  if (!dep) return {};
  const basis = dollarBasis.value;
  const xs = years.value.map((y) => {
    const age = y.ages?.[dep.id];
    return age !== undefined ? `${Year.format(y.year)} (Age ${Count.format(age)})` : Year.format(y.year);
  });
  const registered = years.value.map((y) => y.household?.dependants?.[dep.id]?.[basis]?.registered ?? null);
  const nonRegistered = years.value.map((y) => y.household?.dependants?.[dep.id]?.[basis]?.nonRegistered ?? null);
  const cash = years.value.map((y) => y.household?.dependants?.[dep.id]?.[basis]?.cash ?? null);
  return {
    tooltip: {
      trigger: 'axis',
      valueFormatter: (v) => (typeof v === 'number' ? Money.format(v) : '—'),
    },
    legend: { bottom: 0 },
    grid: { left: 82, right: 20, top: 20, bottom: 44 },
    xAxis: { type: 'category', data: xs },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series: [
      {
        name: 'Registered (TFSA)',
        type: 'line',
        stack: 'accounts',
        smooth: true,
        showSymbol: false,
        areaStyle: { opacity: 0.25 },
        color: '#2563eb',
        data: registered,
      },
      {
        name: 'Non-Registered / In-Trust',
        type: 'line',
        stack: 'accounts',
        smooth: true,
        showSymbol: false,
        areaStyle: { opacity: 0.25 },
        color: '#4f46e5',
        data: nonRegistered,
      },
      {
        name: 'Cash & Savings',
        type: 'line',
        stack: 'accounts',
        smooth: true,
        showSymbol: false,
        areaStyle: { opacity: 0.25 },
        color: '#0f766e',
        data: cash,
      },
    ],
  };
});

const dependantCashFlowOption = computed<EChartsOption>(() => {
  const dep = selectedDependant.value;
  if (!dep) return {};
  const basis = dollarBasis.value;
  const xs = years.value.map((y) => {
    const age = y.ages?.[dep.id];
    return age !== undefined ? `${Year.format(y.year)} (Age ${Count.format(age)})` : Year.format(y.year);
  });
  const deposits = years.value.map((y) => y.household?.dependants?.[dep.id]?.[basis]?.deposits ?? null);
  const withdrawals = years.value.map((y) => y.household?.dependants?.[dep.id]?.[basis]?.withdrawals ?? null);
  const dividendsAndTrust = years.value.map(
    (y) => y.household?.dependants?.[dep.id]?.[basis]?.totalDistributions ?? null,
  );
  const tax = years.value.map((y) => y.household?.dependants?.[dep.id]?.[basis]?.tax ?? null);
  return {
    tooltip: {
      trigger: 'axis',
      valueFormatter: (v) => (typeof v === 'number' ? Money.format(v) : '—'),
    },
    legend: { bottom: 0 },
    grid: { left: 82, right: 20, top: 20, bottom: 44 },
    xAxis: { type: 'category', data: xs },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series: [
      { name: 'Deposits', type: 'bar', data: deposits, color: '#2563eb' },
      { name: 'Withdrawals', type: 'bar', data: withdrawals, color: '#0f766e' },
      { name: 'Dividends & trust', type: 'bar', data: dividendsAndTrust, color: '#4f46e5' },
      { name: 'Tax paid', type: 'bar', data: tax, color: '#64748b' },
    ],
  };
});

function selectScope(scope: string): void {
  selectedScope.value = scope;
  if (scope !== 'household') {
    activeDependantTab.value = 'overview';
    dependantYearFilter.value = 'all';
  }
}

function dependantName(dep: Dependant): string {
  return dep.name || dep.id;
}

function dependantScopeSubtitle(dep: Dependant): string {
  const role = enumLabel(dep.type ?? 'CHILD');
  const startAge = firstYear.value?.ages?.[dep.id];
  const endAge = lastYear.value?.ages?.[dep.id];
  if (startAge !== undefined && endAge !== undefined) {
    return `${role} · Age ${Count.format(startAge)} → ${Count.format(endAge)}`;
  }
  if (endAge !== undefined) {
    return `${role} · Age ${Count.format(endAge)}`;
  }
  if (startAge !== undefined) {
    return `${role} · Age ${Count.format(startAge)}`;
  }
  return role;
}

function dependantClosing(depId: string): number | undefined {
  return summary.value?.totals?.dependants?.[depId]?.[dollarBasis.value]?.closing;
}

function dependantYearData(y: YearProjection, depId: string) {
  return y.household?.dependants?.[depId]?.[dollarBasis.value] ?? null;
}

function dependantTaxData(y: YearProjection, depId: string) {
  return y.household?.dependantTaxes?.[depId]?.[dollarBasis.value] ?? null;
}

function dependantDividendData(y: YearProjection, depId: string) {
  return y.household?.dividends?.[depId]?.[dollarBasis.value] ?? null;
}

const chartYearLabels = computed(() => years.value.map((y) => Year.format(y.year)));

const chartMilestones = computed(() =>
  extractChartMilestones(summary.value, chartYearLabels.value, {
    person: personLabel,
    corporation: corpLabel,
    account: accountLabel,
    property: propertyLabel,
  }),
);

const hasMajorMilestones = computed(() => chartMilestones.value.majorByYear.size > 0);

const netWorthOption = computed<EChartsOption>(() => {
  const xs = chartYearLabels.value;
  const dark = themeMode.value === 'dark';
  const totalSeries = years.value.map((y) => y[dollarBasis.value]?.netWorth?.total ?? null);
  const liquidSeries = years.value.map((y) => y[dollarBasis.value]?.accountBalances ?? null);
  const markLine = showChartMilestones.value
    ? buildMilestoneMarkLine(xs, chartMilestones.value.majorByYear, dark)
    : undefined;
  return {
    tooltip: buildMilestoneAxisTooltip(chartMilestones.value.allByYear, dark),
    legend: { bottom: 0 },
    grid: { left: 82, right: 24, top: markLine ? 48 : 20, bottom: 40 },
    xAxis: { type: 'category', data: xs },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series: [
      {
        name: 'Net worth',
        type: 'line',
        smooth: true,
        showSymbol: false,
        data: totalSeries,
        color: '#2563eb',
        ...(markLine ? { markLine } : {}),
      },
      { name: 'Accounts', type: 'line', smooth: true, showSymbol: false, data: liquidSeries, color: '#0f766e' },
    ],
  };
});

const cashFlowOption = computed<EChartsOption>(() => {
  const xs = chartYearLabels.value;
  const dark = themeMode.value === 'dark';
  const incomeSeries = years.value.map((y) => y[dollarBasis.value]?.income ?? null);
  const spendingSeries = years.value.map((y) => y[dollarBasis.value]?.spending ?? null);
  const taxSeries = years.value.map((y) => y[dollarBasis.value]?.personalTax ?? null);
  const markLine = showChartMilestones.value
    ? buildMilestoneMarkLine(xs, chartMilestones.value.majorByYear, dark)
    : undefined;
  return {
    tooltip: buildMilestoneAxisTooltip(chartMilestones.value.allByYear, dark),
    legend: { bottom: 0 },
    grid: { left: 82, right: 24, top: markLine ? 48 : 20, bottom: 40 },
    xAxis: { type: 'category', data: xs },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series: [
      {
        name: 'Income',
        type: 'bar',
        data: incomeSeries,
        color: '#2563eb',
        ...(markLine ? { markLine } : {}),
      },
      { name: 'Spending', type: 'bar', data: spendingSeries, color: '#0f766e' },
      { name: 'Personal tax', type: 'bar', data: taxSeries, color: '#64748b' },
    ],
  };
});

const ACCOUNT_SERIES_COLORS = [
  '#2563eb',
  '#0f766e',
  '#4f46e5',
  '#15803d',
  '#7c3aed',
  '#0284c7',
  '#475569',
  '#0891b2',
  '#be123c',
  '#059669',
] as const;

const spendingChartOption = computed<EChartsOption>(() => {
  const xs = chartYearLabels.value;
  const dark = themeMode.value === 'dark';
  const basis = dollarBasis.value;
  const markLine = showChartMilestones.value
    ? buildMilestoneMarkLine(xs, chartMilestones.value.majorByYear, dark)
    : undefined;
  const series: NonNullable<EChartsOption['series']> = [
    {
      name: 'Spending',
      type: 'bar',
      stack: 'spending',
      data: years.value.map((y) => y[basis]?.spending ?? null),
      color: '#2563eb',
      ...(markLine ? { markLine } : {}),
    },
    {
      name: 'Transfers',
      type: 'bar',
      stack: 'spending',
      data: years.value.map((y) => y[basis]?.transfers ?? null),
      color: '#0f766e',
    },
    {
      name: 'Corp-paid spending',
      type: 'bar',
      stack: 'spending',
      data: years.value.map((y) => y[basis]?.spendingPaidByCorporations ?? null),
      color: '#4f46e5',
    },
  ];
  if (firstShortfallYear.value !== null) {
    series.push({
      name: 'Shortfall',
      type: 'bar',
      stack: 'spending',
      data: years.value.map((y) => y[basis]?.shortfall ?? null),
      color: '#dc2626',
    });
  }
  return {
    tooltip: buildMilestoneAxisTooltip(chartMilestones.value.allByYear, dark),
    legend: { bottom: 0 },
    grid: { left: 82, right: 24, top: markLine ? 48 : 20, bottom: 40 },
    xAxis: { type: 'category', data: xs },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series,
  };
});

const accountsChartOption = computed<EChartsOption>(() => {
  const xs = chartYearLabels.value;
  const dark = themeMode.value === 'dark';
  const basis = dollarBasis.value;
  const markLine = showChartMilestones.value
    ? buildMilestoneMarkLine(xs, chartMilestones.value.majorByYear, dark)
    : undefined;
  const series = accountIds.value.map((id, idx) => ({
    name: accountLabel(id),
    type: 'line' as const,
    stack: 'accounts',
    smooth: true,
    showSymbol: false,
    areaStyle: { opacity: 0.25 },
    color: ACCOUNT_SERIES_COLORS[idx % ACCOUNT_SERIES_COLORS.length],
    data: years.value.map((y) => y.household?.accounts?.[id]?.[basis]?.closing ?? null),
    ...(idx === 0 && markLine ? { markLine } : {}),
  }));
  return {
    tooltip: buildMilestoneAxisTooltip(chartMilestones.value.allByYear, dark),
    legend: { bottom: 0, type: 'scroll' },
    grid: { left: 82, right: 24, top: markLine ? 48 : 20, bottom: 44 },
    xAxis: { type: 'category', data: xs },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (val: number) => Money.format(val) },
    },
    series,
  };
});

function agesLabel(ages: Record<string, number> | undefined): string {
  if (!ages) return '—';
  return Object.values(ages)
    .map((age) => Count.format(age))
    .join(' / ');
}

const fmtMoney = (v: unknown) => Money.format(typeof v === 'number' ? v : undefined);
const fmtCount = (v: unknown) => Count.format(typeof v === 'number' ? v : undefined);
const fmtYear = (v: unknown) => Year.format(typeof v === 'number' ? v : undefined);

function moneyCol<T>(
  key: string,
  label: string,
  value: (row: T) => number | undefined,
  opts?: Partial<DataTableColumn<T>>,
): DataTableColumn<T> {
  return { key, label, align: 'right', value, format: fmtMoney, ...opts };
}

const householdYearColumns = computed<ReadonlyArray<DataTableColumn<YearProjection>>>(() => {
  const basis = dollarBasis.value;
  return [
    { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (y) => y.year, format: fmtYear },
    { key: 'ages', label: 'Ages', tabular: true, value: (y) => agesLabel(y.ages) },
    { key: 'status', label: 'Status', value: (y) => (y.funded ? 'Funded' : 'Shortfall') },
    ...YEAR_COLUMNS.map((col) =>
      moneyCol<YearProjection>(col.key, col.label, (y) => col.value(y, basis), {
        badge: col.badge,
        bold: col.bold,
        group: COLUMN_GROUP_LABELS[col.group],
        defaultHidden: col.group === 'corporate' || col.group === 'estate',
      }),
    ),
  ];
});

const spendingColumns = computed<ReadonlyArray<DataTableColumn<YearProjection>>>(() => {
  const basis = dollarBasis.value;
  return [
    { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (y) => y.year, format: fmtYear },
    { key: 'ages', label: 'Ages', tabular: true, value: (y) => agesLabel(y.ages) },
    moneyCol('spending', 'Spending', (y) => y[basis]?.spending),
    moneyCol('transfers', 'Transfers', (y) => y[basis]?.transfers),
    moneyCol('corpPaid', 'Corp-paid spending', (y) => y[basis]?.spendingPaidByCorporations),
    moneyCol('shortfall', 'Shortfall', (y) => y[basis]?.shortfall),
  ];
});

interface RoomRow {
  key: string;
  year?: number;
  personId: string;
  room: NonNullable<NonNullable<YearProjection['household']>['contributionRoom']>[string]['nominal'] | undefined;
}

const roomRows = computed<RoomRow[]>(() => {
  const basis = dollarBasis.value;
  return years.value.flatMap((y) =>
    displayedRoomPersonIds.value.map((pid) => ({
      key: `${y.year}-${pid}`,
      year: y.year,
      personId: pid,
      room: y.household?.contributionRoom?.[pid]?.[basis],
    })),
  );
});

const roomColumns = computed<ReadonlyArray<DataTableColumn<RoomRow>>>(() => {
  const base: DataTableColumn<RoomRow>[] = [
    { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (r) => r.year, format: fmtYear },
    { key: 'person', label: 'Person', value: (r) => personLabel(r.personId) },
  ];
  if (roomDetailMode.value === 'summary') {
    return [
      ...base,
      moneyCol('rrspRemaining', 'RRSP remaining', (r) => r.room?.rrsp?.roomRemaining),
      moneyCol('rrspContributed', 'RRSP contributed', (r) => r.room?.rrsp?.contributed),
      {
        key: 'rrspLimit',
        label: 'RRSP limit',
        value: (r) => (r.room?.rrsp ? (r.room.rrsp.overLimit ? 'Over' : 'OK') : undefined),
      },
      moneyCol('tfsaRemaining', 'TFSA remaining', (r) => r.room?.tfsa?.roomRemaining),
      moneyCol('tfsaContributed', 'TFSA contributed', (r) => r.room?.tfsa?.contributed),
      {
        key: 'tfsaLimit',
        label: 'TFSA limit',
        value: (r) => (r.room?.tfsa ? (r.room.tfsa.overLimit ? 'Over' : 'OK') : undefined),
      },
      moneyCol('fhsaRemaining', 'FHSA remaining', (r) => r.room?.fhsa?.roomRemaining),
      moneyCol('fhsaContributed', 'FHSA contributed', (r) => r.room?.fhsa?.contributed),
      {
        key: 'fhsaLimit',
        label: 'FHSA limit',
        value: (r) => (r.room?.fhsa ? (r.room.fhsa.overLimit ? 'Over' : 'OK') : undefined),
      },
    ];
  }
  return [
    ...base,
    moneyCol('rrspOpening', 'RRSP opening', (r) => r.room?.rrsp?.opening),
    moneyCol('rrspNewRoom', 'RRSP new room', (r) => r.room?.rrsp?.newRoom),
    moneyCol('rrspDeducted', 'RRSP deducted', (r) => r.room?.rrsp?.deducted),
    moneyCol('rrspRemaining', 'RRSP remaining', (r) => r.room?.rrsp?.roomRemaining),
    moneyCol('rrspExcessTax', 'RRSP excess tax', (r) => r.room?.rrsp?.overContributionTax),
    moneyCol('tfsaOpening', 'TFSA opening', (r) => r.room?.tfsa?.opening),
    moneyCol('tfsaNewRoom', 'TFSA new room', (r) => r.room?.tfsa?.newRoom),
    moneyCol('tfsaRemaining', 'TFSA remaining', (r) => r.room?.tfsa?.roomRemaining),
    moneyCol('tfsaExcessTax', 'TFSA excess tax', (r) => r.room?.tfsa?.overContributionTax),
    moneyCol('fhsaOpening', 'FHSA opening', (r) => r.room?.fhsa?.opening),
    moneyCol('fhsaNewRoom', 'FHSA new room', (r) => r.room?.fhsa?.newRoom),
    moneyCol('fhsaDeducted', 'FHSA deducted', (r) => r.room?.fhsa?.deducted),
    moneyCol('fhsaRemaining', 'FHSA remaining', (r) => r.room?.fhsa?.roomRemaining),
    moneyCol('fhsaExcessTax', 'FHSA excess tax', (r) => r.room?.fhsa?.overContributionTax),
  ];
});

interface RespRow {
  key: string;
  year?: number;
  accountId: string;
  flow: NonNullable<NonNullable<YearProjection['household']>['accounts']>[string]['nominal'] | undefined;
}

const respRows = computed<RespRow[]>(() => {
  const basis = dollarBasis.value;
  return years.value.flatMap((y) =>
    respAccountIds.value.map((accId) => ({
      key: `${y.year}-${accId}`,
      year: y.year,
      accountId: accId,
      flow: y.household?.accounts?.[accId]?.[basis],
    })),
  );
});

const respColumns: ReadonlyArray<DataTableColumn<RespRow>> = [
  { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (r) => r.year, format: fmtYear },
  { key: 'account', label: 'Account', value: (r) => accountLabel(r.accountId) },
  moneyCol('opening', 'Opening', (r) => r.flow?.opening),
  moneyCol('deposits', 'Deposits', (r) => r.flow?.deposits),
  moneyCol('withdrawals', 'Withdrawals', (r) => r.flow?.withdrawals),
  moneyCol('growth', 'Growth', (r) => r.flow?.growth),
  moneyCol('closing', 'Closing', (r) => r.flow?.closing, { bold: true }),
];

interface CorpRow {
  key: string;
  year?: number;
  corpId: string;
  corp: NonNullable<YearProjection['corporations']>[string]['nominal'] | undefined;
}

const effectiveCorpId = computed<string | null>(() => {
  if (corporationIds.value.length === 0) return null;
  if (selectedCorpId.value && corporationIds.value.includes(selectedCorpId.value)) {
    return selectedCorpId.value;
  }
  return corporationIds.value[0] ?? null;
});

const selectedCorpRows = computed<CorpRow[]>(() => {
  const id = effectiveCorpId.value;
  if (!id) return [];
  const basis = dollarBasis.value;
  return years.value.map((y) => ({
    key: `${y.year}-${id}`,
    year: y.year,
    corpId: id,
    corp: y.corporations?.[id]?.[basis],
  }));
});

const selectedCorpSummary = computed(() => {
  const id = effectiveCorpId.value;
  if (!id) return null;
  return summary.value?.totals?.corporations?.[id]?.[dollarBasis.value] ?? null;
});

const corpNotionalChartOption = computed<EChartsOption>(() => {
  const rows = selectedCorpRows.value;
  const labels = rows.map((r) => Year.format(r.year));
  const dark = themeMode.value === 'dark';
  const markLine = showChartMilestones.value
    ? buildMilestoneMarkLine(labels, chartMilestones.value.majorByYear, dark)
    : undefined;
  return {
    tooltip: buildMilestoneAxisTooltip(chartMilestones.value.allByYear, dark),
    legend: { bottom: 0 },
    grid: { left: 76, right: 24, top: markLine ? 48 : 20, bottom: 44 },
    xAxis: { type: 'category', data: labels },
    yAxis: {
      type: 'value',
      axisLabel: { formatter: (v: number) => Money.format(v) },
    },
    series: [
      {
        name: 'CDA',
        type: 'line',
        smooth: true,
        data: rows.map((r) => r.corp?.tax?.cda?.closing ?? 0),
        color: '#15803d',
        ...(markLine ? { markLine } : {}),
      },
      {
        name: 'GRIP',
        type: 'line',
        smooth: true,
        data: rows.map((r) => r.corp?.tax?.grip?.closing ?? 0),
        color: '#2563eb',
      },
      {
        name: 'eRDTOH',
        type: 'line',
        smooth: true,
        data: rows.map((r) => r.corp?.tax?.eligibleRdtoh?.closing ?? 0),
        color: '#0f766e',
      },
      {
        name: 'nRDTOH',
        type: 'line',
        smooth: true,
        data: rows.map((r) => r.corp?.tax?.nonEligibleRdtoh?.closing ?? 0),
        color: '#7c3aed',
      },
    ],
  };
});

const notionalColumns = computed<ReadonlyArray<DataTableColumn<CorpRow>>>(() => {
  const base: DataTableColumn<CorpRow>[] = [
    { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (r) => r.year, format: fmtYear },
  ];
  if (notionalMode.value === 'closing') {
    return [
      ...base,
      moneyCol('cda', 'CDA', (r) => r.corp?.tax?.cda?.closing, { badge: 'ITA s. 89(1)' }),
      moneyCol('grip', 'GRIP', (r) => r.corp?.tax?.grip?.closing, { badge: 'T2 Sch 53' }),
      moneyCol('erdtoh', 'eRDTOH', (r) => r.corp?.tax?.eligibleRdtoh?.closing, { badge: 'T2 530' }),
      moneyCol('nerdtoh', 'nRDTOH', (r) => r.corp?.tax?.nonEligibleRdtoh?.closing, { badge: 'ITA s. 129(4)' }),
      moneyCol('safeIncome', 'Safe income', (r) => r.corp?.tax?.safeIncomeOnHand?.closing),
    ];
  }
  return [
    ...base,
    moneyCol('cdaOpen', 'CDA open', (r) => r.corp?.tax?.cda?.opening),
    moneyCol('cdaAdd', 'CDA +', (r) => r.corp?.tax?.cda?.additions),
    moneyCol('cdaSub', 'CDA −', (r) => r.corp?.tax?.cda?.reductions),
    moneyCol('cdaClose', 'CDA close', (r) => r.corp?.tax?.cda?.closing, { bold: true }),
    moneyCol('gripOpen', 'GRIP open', (r) => r.corp?.tax?.grip?.opening),
    moneyCol('gripAdd', 'GRIP +', (r) => r.corp?.tax?.grip?.additions),
    moneyCol('gripSub', 'GRIP −', (r) => r.corp?.tax?.grip?.reductions),
    moneyCol('gripClose', 'GRIP close', (r) => r.corp?.tax?.grip?.closing, { bold: true }),
    moneyCol('erdtohOpen', 'eRDTOH open', (r) => r.corp?.tax?.eligibleRdtoh?.opening),
    moneyCol('erdtohAdd', 'eRDTOH +', (r) => r.corp?.tax?.eligibleRdtoh?.additions),
    moneyCol('erdtohSub', 'eRDTOH −', (r) => r.corp?.tax?.eligibleRdtoh?.reductions),
    moneyCol('erdtohClose', 'eRDTOH close', (r) => r.corp?.tax?.eligibleRdtoh?.closing, { bold: true }),
    moneyCol('nerdtohOpen', 'nRDTOH open', (r) => r.corp?.tax?.nonEligibleRdtoh?.opening),
    moneyCol('nerdtohAdd', 'nRDTOH +', (r) => r.corp?.tax?.nonEligibleRdtoh?.additions),
    moneyCol('nerdtohSub', 'nRDTOH −', (r) => r.corp?.tax?.nonEligibleRdtoh?.reductions),
    moneyCol('nerdtohClose', 'nRDTOH close', (r) => r.corp?.tax?.nonEligibleRdtoh?.closing, { bold: true }),
  ];
});

const householdAccountColumns = computed<ReadonlyArray<DataTableColumn<YearProjection>>>(() => {
  const basis = dollarBasis.value;
  return [
    { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (y) => y.year, format: fmtYear },
    ...accountIds.value.map((accId) =>
      moneyCol<YearProjection>(`acc-${accId}`, accountLabel(accId), (y) => y.household?.accounts?.[accId]?.[basis]?.closing),
    ),
    moneyCol('total', 'Total accounts', (y) => y[basis]?.accountBalances, { bold: true }),
  ];
});

const businessColumns: ReadonlyArray<DataTableColumn<CorpRow>> = [
  { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (r) => r.year, format: fmtYear },
  moneyCol('activeBusinessIncome', 'Active business income', (r) => r.corp?.activeBusinessIncome ?? r.corp?.businessIncome),
  moneyCol('investmentIncome', 'Investment income', (r) => r.corp?.investmentIncome),
  moneyCol('corpTax', 'Corporate tax', (r) => r.corp?.tax?.totalTax, { badge: 'T2 770' }),
  moneyCol('rdtohRefund', 'RDTOH refund', (r) => r.corp?.tax?.dividendRefund?.total, { badge: 'T2 784' }),
  moneyCol('divPeople', 'Dividends to people', (r) => r.corp?.dividendsPaid?.toPeople?.total),
  moneyCol('divCorps', 'Dividends to corps', (r) => r.corp?.dividendsPaid?.toCorporations?.total),
  moneyCol('netAssets', 'Net assets', (r) => r.corp?.netAssets, { bold: true }),
];

const SHARES_WAY_LABELS: Record<string, string> = {
  DOUBLE_TAX: 'Double tax',
  LOSS_CARRY_BACK: 'Loss carry-back (s. 164(6))',
  FIFTY_PERCENT_SOLUTION: '50% solution',
  PIPELINE: 'Pipeline',
};

const estates = computed<Estate[]>(() => {
  const basis = dollarBasis.value;
  return (summary.value?.estates ?? [])
    .map((entry) => entry[basis])
    .filter((e): e is Estate => Boolean(e));
});

const selectedEstate = computed<Estate | null>(() => {
  if (estates.value.length === 0) return null;
  if (selectedEstatePersonId.value) {
    const found = estates.value.find((e) => e.personId === selectedEstatePersonId.value);
    if (found) return found;
  }
  return estates.value[estates.value.length - 1] ?? null;
});

function estateAfterTax(e: Estate): number | undefined {
  if (e.afterTaxEstate != null) return e.afterTaxEstate;
  const terminal = estates.value[estates.value.length - 1];
  if (terminal && terminal.personId === e.personId) {
    return endOfPlanNetWorth.value?.afterTaxEstate ?? undefined;
  }
  return undefined;
}

const estateChartOption = computed<EChartsOption>(() => {
  const e = selectedEstate.value;
  if (!e) return {};
  const afterTax = estateAfterTax(e);
  const items: Array<{ name: string; value: number; color: string }> = [];
  if (e.hasPrimaryWill) items.push({ name: 'Primary will', value: e.primaryWill ?? 0, color: '#2563eb' });
  if (e.hasSecondaryWill) items.push({ name: 'Secondary will', value: e.secondaryWill ?? 0, color: '#0f766e' });
  if (e.hasOutsideEstate) items.push({ name: 'Outside estate', value: e.outsideEstate ?? 0, color: '#7c3aed' });
  if (e.hasProbateTax) items.push({ name: 'Probate tax', value: e.probateTaxOutflow ?? 0, color: '#dc2626' });
  if (e.hasTaxOnShares) items.push({ name: 'Tax on corp shares', value: e.taxOnSharesOutflow ?? 0, color: '#b91c1c' });
  if (e.hasOwedToCorporations) items.push({ name: 'Owed to corps', value: e.owedToCorporationsOutflow ?? 0, color: '#64748b' });
  if (afterTax != null) items.push({ name: 'After-tax to heirs', value: afterTax, color: '#15803d' });

  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      valueFormatter: (v) => (typeof v === 'number' ? Money.format(v) : '—'),
    },
    grid: { left: 150, right: 24, top: 16, bottom: 28 },
    xAxis: {
      type: 'value',
      axisLabel: { formatter: (v: number) => Money.format(v) },
    },
    yAxis: {
      type: 'category',
      inverse: true,
      data: items.map((i) => i.name),
    },
    series: [
      {
        type: 'bar',
        data: items.map((i) => ({ value: i.value, itemStyle: { color: i.color } })),
      },
    ],
  };
});

const estateTableColumns: ReadonlyArray<DataTableColumn<Estate>> = [
  { key: 'person', label: 'Person', sticky: true, bold: true, value: (e) => (e.personId ? personLabel(e.personId) : '—') },
  { key: 'date', label: 'Death date', tabular: true, value: (e) => e.date },
  moneyCol('primaryWill', 'Primary will', (e) => e.primaryWill),
  moneyCol('secondaryWill', 'Secondary will', (e) => e.secondaryWill),
  moneyCol('outsideEstate', 'Outside estate', (e) => e.outsideEstate),
  moneyCol('probate', 'Probate tax', (e) => e.probate?.tax),
  moneyCol('taxOnShares', 'Tax on corp shares', (e) => e.taxOnShares),
  moneyCol('owedToCorps', 'Owed to corps', (e) => e.owedToCorporations),
  moneyCol('afterTaxEstate', 'After-tax to heirs', (e) => estateAfterTax(e), { bold: true }),
];

const dependantOverviewAccountColumns = computed<ReadonlyArray<DataTableColumn<DependantAccountRow>>>(() => {
  const basis = dollarBasis.value;
  return [
    {
      key: 'account',
      label: 'Account',
      sticky: true,
      bold: true,
      value: (r) => r.account.name || r.account.id,
    },
    { key: 'type', label: 'Type', value: (r) => enumLabel(r.account._type) },
    moneyCol('opening', 'Opening', (r) => firstYear.value?.household?.accounts?.[r.account.id]?.[basis]?.opening),
    moneyCol('closing', 'Closing', (r) => lastYear.value?.household?.accounts?.[r.account.id]?.[basis]?.closing, {
      bold: true,
    }),
  ];
});

const dependantShareholdingColumns: ReadonlyArray<DataTableColumn<DependantShareholdingRow>> = [
  { key: 'corporation', label: 'Corporation', sticky: true, bold: true, value: (s) => s.corporationName },
  { key: 'shareClass', label: 'Share class', value: (s) => s.shareClassLabel },
  {
    key: 'shares',
    label: 'Shares',
    align: 'right',
    tabular: true,
    value: (s) => s.shares ?? undefined,
    format: fmtCount,
  },
];

const dependantYearColumns = computed<ReadonlyArray<DataTableColumn<YearProjection>>>(() => {
  const dep = selectedDependant.value;
  if (!dep) return [];
  const depId = dep.id;
  return [
    { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (y) => y.year, format: fmtYear },
    { key: 'age', label: 'Age', align: 'right', value: (y) => y.ages?.[depId], format: fmtCount },
    moneyCol('deposits', 'Deposits', (y) => dependantYearData(y, depId)?.deposits),
    moneyCol('withdrawals', 'Withdrawals', (y) => dependantYearData(y, depId)?.withdrawals),
    moneyCol('growth', 'Growth', (y) => dependantYearData(y, depId)?.growth),
    moneyCol('dividends', 'Dividends', (y) => dependantYearData(y, depId)?.dividends),
    moneyCol('trustDist', 'Trust Dist.', (y) => dependantYearData(y, depId)?.trustDistributions),
    moneyCol('income', 'Income', (y) => dependantYearData(y, depId)?.income),
    moneyCol('tax', 'Tax Paid', (y) => dependantYearData(y, depId)?.tax),
    moneyCol('cash', 'Cash', (y) => dependantYearData(y, depId)?.cash),
    moneyCol('registered', 'Registered', (y) => dependantYearData(y, depId)?.registered),
    moneyCol('nonReg', 'Non-Reg', (y) => dependantYearData(y, depId)?.nonRegistered),
    moneyCol('closing', 'Total Closing', (y) => dependantYearData(y, depId)?.closing, { bold: true }),
  ];
});

const dependantAccountColumns = computed<ReadonlyArray<DataTableColumn<YearProjection>>>(() => {
  const dep = selectedDependant.value;
  if (!dep) return [];
  const depId = dep.id;
  const basis = dollarBasis.value;
  return [
    { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (y) => y.year, format: fmtYear },
    { key: 'age', label: 'Age', align: 'right', value: (y) => y.ages?.[depId], format: fmtCount },
    ...dependantAccounts.value.map((row) =>
      moneyCol<YearProjection>(
        `acc-${row.account.id}`,
        row.account.name || row.account.id,
        (y) => y.household?.accounts?.[row.account.id]?.[basis]?.closing,
        row.isBeneficiaryResp
          ? { subtitle: row.sharedResp ? 'RESP (beneficiary · shared)' : 'RESP (beneficiary)' }
          : undefined,
      ),
    ),
    moneyCol(
      'total',
      dependantHasBeneficiaryResp.value ? 'Total owned' : 'Total accounts',
      (y) => dependantYearData(y, depId)?.closing,
      { bold: true },
    ),
  ];
});

const dependantTaxColumns = computed<ReadonlyArray<DataTableColumn<YearProjection>>>(() => {
  const dep = selectedDependant.value;
  if (!dep) return [];
  const depId = dep.id;
  return [
    { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (y) => y.year, format: fmtYear },
    { key: 'age', label: 'Age', align: 'right', value: (y) => y.ages?.[depId], format: fmtCount },
    moneyCol('totalIncome', 'Total Income', (y) => dependantTaxData(y, depId)?.totalIncome, { badge: 'T1 15000' }),
    moneyCol('taxableIncome', 'Taxable Income', (y) => dependantTaxData(y, depId)?.taxableIncome, { badge: 'T1 26000' }),
    moneyCol('eligibleDiv', 'Eligible Div.', (y) => dependantDividendData(y, depId)?.eligible, { badge: 'T5 24' }),
    moneyCol('nonEligibleDiv', 'Non-Elig. Div.', (y) => dependantDividendData(y, depId)?.nonEligible, { badge: 'T5 10' }),
    moneyCol('capitalDiv', 'Capital Div.', (y) => dependantDividendData(y, depId)?.capital, { badge: 'ITA s. 83(2)' }),
    moneyCol('fedTax', 'Federal Tax', (y) => dependantTaxData(y, depId)?.netFederalTax, { badge: 'T1 42000' }),
    moneyCol('provTax', 'Provincial Tax', (y) => dependantTaxData(y, depId)?.provincial?.total, { badge: 'T1 42800' }),
    moneyCol('totalTax', 'Total Tax', (y) => dependantTaxData(y, depId)?.totalTax, { badge: 'T1 43500', bold: true }),
  ];
});
</script>

<template>
  <div class="results-view">
    <PageHeader
      title="Results"
      subtitle="Projection overview, multi-year cash flows, taxes, contribution room, and net worth"
      guide="results"
      dollars
    />

    <div v-if="inspectedStressCase" class="stress-inspect-banner" role="status">
      <div class="stress-inspect-copy">
        <span class="icon icon-sm" aria-hidden="true">
          {{ inspectedStressCase.source === 'optimize' ? 'auto_awesome' : inspectedStressCase.source === 'compare' ? 'compare_arrows' : 'science' }}
        </span>
        <div>
          <strong>
            {{
              inspectedStressCase.source === 'optimize'
                ? 'Viewing optimizer candidate: '
                : inspectedStressCase.source === 'compare'
                  ? 'Viewing compared plan: '
                  : 'Viewing stress case: '
            }}{{ inspectedStressCase.label }}
          </strong>
          <span v-if="inspectedStressCase.description" class="stress-inspect-desc">
            · {{ inspectedStressCase.description }}
          </span>
        </div>
      </div>
      <div class="stress-inspect-actions">
        <button type="button" class="btn-secondary" @click="backToStressTest">
          {{
            inspectedStressCase.source === 'optimize'
              ? 'Back to Optimize'
              : inspectedStressCase.source === 'compare'
                ? 'Back to Compare'
                : 'Back to Stress Test'
          }}
        </button>
        <button
          v-if="projectionResult"
          type="button"
          class="btn-primary"
          @click="clearInspectedStressCase"
        >
          Return to baseline
        </button>
      </div>
    </div>

    <div v-if="!activeProjection" class="empty-card">
      <h2>No forecast yet</h2>
      <p>Run Forecast to calculate your household and corporate projection.</p>
      <button type="button" class="btn-primary" @click="runForecast">
        <span class="icon icon-sm" aria-hidden="true">play_arrow</span>
        <span>Run forecast</span>
      </button>
    </div>

    <template v-else>
      <div v-if="dependants.length > 0" class="scope-switcher" role="group" aria-label="Projection scope">
        <button
          type="button"
          class="scope-card"
          :class="{ active: !selectedDependant }"
          :aria-pressed="!selectedDependant"
          @click="selectScope('household')"
        >
          <span class="scope-meta">
            <span class="scope-name">Household</span>
            <span class="scope-sub">All taxpayers</span>
          </span>
          <span class="scope-metric">
            <span class="scope-value tabular-nums">{{ Money.format(householdScopeFigure.value) }}</span>
            <span class="scope-value-label">{{ householdScopeFigure.label }}</span>
          </span>
        </button>

        <button
          v-for="dep in dependants"
          :key="dep.id"
          type="button"
          class="scope-card"
          :class="{ active: selectedScope === dep.id }"
          :aria-pressed="selectedScope === dep.id"
          @click="selectScope(dep.id)"
        >
          <span class="scope-meta">
            <span class="scope-name">{{ dependantName(dep) }}</span>
            <span class="scope-sub">{{ dependantScopeSubtitle(dep) }}</span>
          </span>
          <span class="scope-metric">
            <span class="scope-value tabular-nums">{{ Money.format(dependantClosing(dep.id)) }}</span>
            <span class="scope-value-label">Closing accounts</span>
          </span>
        </button>
      </div>

      <div class="sub-tabs" role="tablist">
        <template v-if="!selectedDependant">
          <button
            v-for="tab in (['overview', 'years', 'spending', 'room', 'accounts', 'businesses', 'estate'] as const)"
            :key="tab"
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: activeTab === tab }"
            :aria-selected="activeTab === tab"
            @click="activeTab = tab"
          >
            {{ tab.charAt(0).toUpperCase() + tab.slice(1) }}
          </button>
        </template>
        <template v-else>
          <button
            v-for="tab in DEPENDANT_TABS"
            :key="tab.id"
            type="button"
            role="tab"
            class="tab-btn"
            :class="{ active: activeDependantTab === tab.id }"
            :aria-selected="activeDependantTab === tab.id"
            @click="activeDependantTab = tab.id"
          >
            {{ tab.label }}
          </button>
        </template>
      </div>

      <template v-if="!selectedDependant">

      <div v-if="activeTab === 'overview'" class="overview-stack">
        <section
          id="status"
          class="hero-banner"
          :class="firstShortfallYear ? 'shortfall' : 'funded'"
        >
          <div class="hero-main">
            <div class="hero-left">
              <div class="hero-status-row">
                <span class="icon" aria-hidden="true">
                  {{ firstShortfallYear ? 'error' : 'check_circle' }}
                </span>
                <h2>
                  {{
                    firstShortfallYear
                      ? `Shortfall starting in ${firstShortfallYear}`
                      : `Funded through ${summary?.lastYear ?? ''}`
                  }}
                </h2>
              </div>
              <p class="hero-sub">
                Plan starts {{ summary?.startDate ?? '' }}
                <template v-if="summary?.retirementStartDate">
                  · Retirement {{ summary.retirementStartDate }}
                </template>
              </p>
            </div>
            <div v-if="heroToHeirs !== null" class="hero-right">
              <span class="hero-kpi-value tabular-nums">{{ Money.format(heroToHeirs) }}</span>
              <span class="hero-kpi-label">To heirs · after tax at death</span>
            </div>
          </div>
          <div v-if="!inspectedStressCase" class="hero-actions">
            <button
              v-if="stressResult"
              type="button"
              class="stress-hero-pill tabular-nums"
              :class="stressAllFunded ? 'funded' : 'shortfall'"
              @click="selectPlanView('stress')"
            >
              <span class="icon icon-sm" aria-hidden="true">science</span>
              <span>
                Stress test: {{ Count.format(stressResult.summary?.funded ?? 0) }} of
                {{ Count.format(stressResult.cases?.length ?? 0) }} funded{{ isStressStale ? ' · Outdated' : '' }}
              </span>
              <span class="icon icon-xs" aria-hidden="true">arrow_forward</span>
            </button>
            <button
              v-else
              type="button"
              class="stress-hero-pill neutral"
              @click="selectPlanView('stress')"
            >
              <span class="icon icon-sm" aria-hidden="true">science</span>
              <span>Stress test</span>
              <span class="icon icon-xs" aria-hidden="true">arrow_forward</span>
            </button>
            <button
              type="button"
              class="stress-hero-pill neutral"
              @click="selectPlanView('optimize')"
            >
              <span class="icon icon-sm" aria-hidden="true">auto_awesome</span>
              <span>Optimize</span>
              <span class="icon icon-xs" aria-hidden="true">arrow_forward</span>
            </button>
          </div>
        </section>

        <div class="kpi-grid">
          <div class="kpi-tile">
            <span class="kpi-label">Total income</span>
            <span class="kpi-value tabular-nums">{{ Money.format(totals?.income) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Total spending</span>
            <span class="kpi-value tabular-nums">{{ Money.format(totals?.spending) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Personal tax</span>
            <span class="kpi-value tabular-nums">{{ Money.format(totals?.personalTax) }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Corporate tax</span>
            <span class="kpi-value tabular-nums">{{ Money.format(totals?.corporateTax) }}</span>
          </div>
        </div>

        <div
          v-if="todayMilestone || retirementMilestone || endOfPlanNetWorth"
          class="kpi-grid"
          aria-label="Net worth milestones"
        >
          <div class="kpi-tile">
            <span class="kpi-label">Today net worth</span>
            <span class="kpi-value tabular-nums">
              {{ Money.format(todayMilestone?.[dollarBasis]?.total) }}
            </span>
            <span v-if="todayMilestone?.date" class="kpi-sub">{{ todayMilestone.date }}</span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">Retirement net worth</span>
            <span class="kpi-value tabular-nums">
              {{ Money.format(retirementMilestone?.[dollarBasis]?.total) }}
            </span>
            <span v-if="retirementMilestone?.date" class="kpi-sub">
              {{ retirementMilestone.date }}
              <template v-if="retirementMilestone.ages"> · ages {{ agesLabel(retirementMilestone.ages) }}</template>
            </span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">After-tax estate</span>
            <span class="kpi-value tabular-nums">
              {{ Money.format(endOfPlanNetWorth?.afterTaxEstate) }}
            </span>
            <span v-if="endOfPlanMilestone?.date" class="kpi-sub">
              {{ endOfPlanMilestone.date }} · after final tax &amp; probate
            </span>
          </div>
          <div class="kpi-tile">
            <span class="kpi-label">
              {{ endOfPlanNetWorth?.hasFamilyShares ? 'Family shares & trusts' : 'End-of-plan net worth' }}
            </span>
            <span class="kpi-value tabular-nums">
              {{
                Money.format(
                  endOfPlanNetWorth?.hasFamilyShares
                    ? endOfPlanNetWorth.familyShares
                    : endOfPlanNetWorth?.total,
                )
              }}
            </span>
            <span class="kpi-sub">
              {{
                endOfPlanNetWorth?.hasFamilyShares
                  ? 'Outside estate · included in To heirs'
                  : 'Before terminal tax'
              }}
            </span>
          </div>
        </div>

        <SectionCard title="Net worth trajectory" subtitle="Combined household and corporate net worth">
          <template v-if="hasMajorMilestones" #actions>
            <button
              type="button"
              class="pill-btn"
              :class="{ active: showChartMilestones }"
              :aria-pressed="showChartMilestones"
              @click="showChartMilestones = !showChartMilestones"
            >
              Milestones
            </button>
          </template>
          <EChart :option="netWorthOption" height="320px" />
        </SectionCard>
      </div>

      <div v-else-if="activeTab === 'years'" class="overview-stack">
        <SectionCard title="Annual cash flow &amp; taxes" subtitle="Income, spending, and personal tax by year">
          <template v-if="hasMajorMilestones" #actions>
            <button
              type="button"
              class="pill-btn"
              :class="{ active: showChartMilestones }"
              :aria-pressed="showChartMilestones"
              @click="showChartMilestones = !showChartMilestones"
            >
              Milestones
            </button>
          </template>
          <EChart :option="cashFlowOption" height="300px" />
        </SectionCard>

        <SectionCard
          title="Year-by-year projection"
          subtitle="Annual income, taxes, cash flows, and net worth across the plan"
          guide="results"
        >
          <DataTable
            :columns="householdYearColumns"
            :rows="filteredYears"
            :row-key="(y) => y.year ?? 0"
            :csv-name="`cfo-years-${dollarBasis}`"
          >
            <template #toolbar>
              <div class="filter-pills">
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'all' }"
                  @click="yearFilter = 'all'"
                >
                  All years ({{ Count.format(years.length) }})
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'working' }"
                  @click="yearFilter = 'working'"
                >
                  Working
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'retirement' }"
                  @click="yearFilter = 'retirement'"
                >
                  Retirement
                </button>
              </div>
            </template>
            <template #cell-status="{ row, formatted }">
              <span class="status-pill" :class="row.funded ? 'funded' : 'shortfall'">
                {{ formatted }}
              </span>
            </template>
          </DataTable>
        </SectionCard>
      </div>

      <div v-else-if="activeTab === 'spending'" class="overview-stack">
        <SectionCard
          title="Annual spending &amp; shortfalls"
          subtitle="Personal spending, transfers, corporate-paid spending, and any funding shortfall"
        >
          <template v-if="hasMajorMilestones" #actions>
            <button
              type="button"
              class="pill-btn"
              :class="{ active: showChartMilestones }"
              :aria-pressed="showChartMilestones"
              @click="showChartMilestones = !showChartMilestones"
            >
              Milestones
            </button>
          </template>
          <EChart :option="spendingChartOption" height="300px" />
        </SectionCard>

        <SectionCard
          title="Annual spending &amp; funding"
          subtitle="Year-by-year household spending, taxes, and funding shortfalls"
          guide="results"
        >
          <DataTable
            :columns="spendingColumns"
            :rows="filteredYears"
            :row-key="(y) => y.year ?? 0"
            :csv-name="`cfo-spending-${dollarBasis}`"
          >
            <template #toolbar>
              <div class="filter-pills">
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'all' }"
                  @click="yearFilter = 'all'"
                >
                  All years ({{ Count.format(years.length) }})
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'working' }"
                  @click="yearFilter = 'working'"
                >
                  Working
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'retirement' }"
                  @click="yearFilter = 'retirement'"
                >
                  Retirement
                </button>
              </div>
            </template>
          </DataTable>
        </SectionCard>
      </div>

      <div v-else-if="activeTab === 'room'" class="room-stack">
        <SectionCard
          title="Personal contribution room"
          subtitle="RRSP, TFSA, and FHSA annual room statements"
          guide="results"
        >
          <template #actions>
            <select
              v-if="roomPersonIds.length > 1"
              v-model="selectedRoomPerson"
              class="text-input compact-select"
              aria-label="Filter person"
            >
              <option value="all">All people</option>
              <option v-for="pid in roomPersonIds" :key="pid" :value="pid">{{ personLabel(pid) }}</option>
            </select>
            <div class="filter-pills">
              <button
                type="button"
                class="pill-btn"
                :class="{ active: roomDetailMode === 'summary' }"
                @click="roomDetailMode = 'summary'"
              >
                Summary
              </button>
              <button
                type="button"
                class="pill-btn"
                :class="{ active: roomDetailMode === 'full' }"
                @click="roomDetailMode = 'full'"
              >
                Full statement
              </button>
            </div>
          </template>

          <DataTable
            :columns="roomColumns"
            :rows="roomRows"
            :row-key="(r) => r.key"
            :csv-name="`cfo-contribution-room-${dollarBasis}`"
            empty-text="No personal contribution room statements in this projection."
          >
            <template #cell-rrspLimit="{ row, value }">
              <span v-if="value" class="status-pill" :class="row.room?.rrsp?.overLimit ? 'shortfall' : 'funded'">
                {{ value }}
              </span>
              <span v-else>—</span>
            </template>
            <template #cell-tfsaLimit="{ row, value }">
              <span v-if="value" class="status-pill" :class="row.room?.tfsa?.overLimit ? 'shortfall' : 'funded'">
                {{ value }}
              </span>
              <span v-else>—</span>
            </template>
            <template #cell-fhsaLimit="{ row, value }">
              <span v-if="value" class="status-pill" :class="row.room?.fhsa?.overLimit ? 'shortfall' : 'funded'">
                {{ value }}
              </span>
              <span v-else>—</span>
            </template>
          </DataTable>
        </SectionCard>

        <SectionCard
          title="RESP account activity"
          subtitle="Account balances and flows · annual RESP room statements are not emitted in projection responses"
        >
          <DataTable
            :columns="respColumns"
            :rows="respRows"
            :row-key="(r) => r.key"
            :csv-name="`cfo-resp-activity-${dollarBasis}`"
            empty-text="No RESP accounts in this projection."
          />
        </SectionCard>
      </div>

      <div v-else-if="activeTab === 'accounts'" class="overview-stack">
        <SectionCard
          v-if="accountIds.length > 0"
          title="Account balances over time"
          subtitle="Stacked year-end closing balances across household accounts"
        >
          <template v-if="hasMajorMilestones" #actions>
            <button
              type="button"
              class="pill-btn"
              :class="{ active: showChartMilestones }"
              :aria-pressed="showChartMilestones"
              @click="showChartMilestones = !showChartMilestones"
            >
              Milestones
            </button>
          </template>
          <EChart :option="accountsChartOption" height="300px" />
        </SectionCard>

        <SectionCard
          title="Account balances by year"
          subtitle="Year-end closing balances across all household accounts"
          guide="results"
        >
          <DataTable
            :columns="householdAccountColumns"
            :rows="filteredYears"
            :row-key="(y) => y.year ?? 0"
            :csv-name="`cfo-accounts-${dollarBasis}`"
          >
            <template #toolbar>
              <div class="filter-pills">
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'all' }"
                  @click="yearFilter = 'all'"
                >
                  All years ({{ Count.format(years.length) }})
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'working' }"
                  @click="yearFilter = 'working'"
                >
                  Working
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: yearFilter === 'retirement' }"
                  @click="yearFilter = 'retirement'"
                >
                  Retirement
                </button>
              </div>
            </template>
          </DataTable>
        </SectionCard>
      </div>

      <div v-else-if="activeTab === 'businesses'" class="overview-stack">
        <template v-if="effectiveCorpId">
          <div v-if="corporationIds.length > 1" class="filter-pills" role="group" aria-label="Select corporation">
            <button
              v-for="corpId in corporationIds"
              :key="corpId"
              type="button"
              class="pill-btn"
              :class="{ active: effectiveCorpId === corpId }"
              @click="selectedCorpId = corpId"
            >
              {{ corpLabel(corpId) }}
            </button>
          </div>

          <div v-if="selectedCorpSummary" class="kpi-grid">
            <div class="kpi-tile">
              <span class="kpi-label">Closing net assets</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedCorpSummary.closingNetAssets) }}</span>
              <span v-if="selectedCorpSummary.closingCash !== undefined" class="kpi-sub tabular-nums">
                Cash {{ Money.format(selectedCorpSummary.closingCash) }}
              </span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Total corporate tax</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedCorpSummary.totalTax) }}</span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Dividends paid</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedCorpSummary.totalDividendsPaid) }}</span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Closing notional accounts</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedCorpSummary.closingNotionalTotal) }}</span>
              <span class="kpi-sub tabular-nums">
                CDA {{ Money.format(selectedCorpSummary.closingCda) }} · GRIP {{ Money.format(selectedCorpSummary.closingGrip) }} · RDTOH {{ Money.format(selectedCorpSummary.closingRdtoh) }}
              </span>
            </div>
          </div>

          <SectionCard
            :title="`Notional tax accounts over time · ${corpLabel(effectiveCorpId)}`"
            subtitle="CDA, GRIP, eligible RDTOH, and non-eligible RDTOH closing balances"
            guide="results"
          >
            <template v-if="hasMajorMilestones" #actions>
              <button
                type="button"
                class="pill-btn"
                :class="{ active: showChartMilestones }"
                :aria-pressed="showChartMilestones"
                @click="showChartMilestones = !showChartMilestones"
              >
                Milestones
              </button>
            </template>
            <EChart :option="corpNotionalChartOption" height="300px" />
          </SectionCard>

          <SectionCard
            title="Corporate notional accounts"
            subtitle="CDA, GRIP, eRDTOH, and nRDTOH balances"
            guide="results"
          >
            <template #actions>
              <div class="filter-pills">
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: notionalMode === 'closing' }"
                  @click="notionalMode = 'closing'"
                >
                  Closing balances
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: notionalMode === 'movements' }"
                  @click="notionalMode = 'movements'"
                >
                  Opening &amp; movements
                </button>
              </div>
            </template>

            <DataTable
              :columns="notionalColumns"
              :rows="selectedCorpRows"
              :row-key="(r) => r.key"
              :csv-name="`cfo-corporate-notional-${effectiveCorpId}-${dollarBasis}`"
            />
          </SectionCard>

          <SectionCard
            title="Corporate annual summary"
            :subtitle="corpLabel(effectiveCorpId)"
            guide="results"
          >
            <DataTable
              :columns="businessColumns"
              :rows="selectedCorpRows"
              :row-key="(r) => r.key"
              :csv-name="`cfo-businesses-${effectiveCorpId}-${dollarBasis}`"
            />
          </SectionCard>
        </template>
        <p v-else class="muted-note empty-pad">No corporations in this projection.</p>
      </div>

      <div v-else class="overview-stack">
        <template v-if="selectedEstate">
          <div class="estate-bar">
            <div v-if="estates.length > 1" class="filter-pills" role="group" aria-label="Select estate">
              <button
                v-for="est in estates"
                :key="est.personId ?? est.date"
                type="button"
                class="pill-btn"
                :class="{ active: selectedEstate.personId === est.personId }"
                @click="selectedEstatePersonId = est.personId ?? ''"
              >
                {{
                  `${est.personId ? personLabel(est.personId) : 'Estate'}${est.date ? ` (${est.date.slice(0, 4)})` : ''}`
                }}
              </button>
            </div>
            <span
              v-if="selectedEstate.dualWillActive"
              class="milestone-badge primary"
            >
              Dual-will structure active
            </span>
          </div>

          <div class="kpi-grid">
            <div class="kpi-tile">
              <span class="kpi-label">Primary will</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedEstate.primaryWill) }}</span>
              <span class="kpi-sub">Subject to probate</span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Secondary will</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedEstate.secondaryWill) }}</span>
              <span class="kpi-sub">Probate-exempt shares</span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Outside estate</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedEstate.outsideEstate) }}</span>
              <span class="kpi-sub">Named beneficiaries &amp; joint</span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Probate &amp; share tax</span>
              <span class="kpi-value tabular-nums">
                {{ Money.format(selectedEstate.probateAndSharesTax) }}
              </span>
              <span v-if="selectedEstate.hasDualWillSaving" class="kpi-sub tabular-nums">
                Dual-will saves {{ Money.format(selectedEstate.probate?.dualWillSaving) }}
              </span>
            </div>
          </div>

          <SectionCard
            title="Estate composition & deductions"
            :subtitle="`Gross assets (${Money.format(selectedEstate.grossAssets)}) and terminal deductions`"
            guide="results"
          >
            <EChart :option="estateChartOption" height="270px" />
          </SectionCard>

          <div class="charts-grid">
            <SectionCard title="Will & probate breakdown" guide="results">
              <dl class="summary-kv-list">
                <div class="summary-kv-row">
                  <dt>Primary will</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.primaryWill) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Secondary will</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.secondaryWill) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Outside estate</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.outsideEstate) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Probate tax</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.probate?.tax) }}</dd>
                </div>
                <div v-if="selectedEstate.hasDualWillSaving" class="summary-kv-row">
                  <dt>Dual-will probate saving</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.probate?.dualWillSaving) }}</dd>
                </div>
                <div v-if="selectedEstate.hasCharitableGifts" class="summary-kv-row">
                  <dt>Charitable gifts by will</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.charitableGiftsByWill) }}</dd>
                </div>
                <div v-if="selectedEstate.hasCppDeathBenefit" class="summary-kv-row">
                  <dt>CPP death benefit</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.cppDeathBenefit) }}</dd>
                </div>
                <div v-if="selectedEstate.hasRealEstateGain" class="summary-kv-row">
                  <dt>Real estate deemed gain / loss</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.realEstateGain) }}</dd>
                </div>
                <div v-if="selectedEstate.hasRefund" class="summary-kv-row">
                  <dt>Final return refund</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.refund) }}</dd>
                </div>
                <div v-if="selectedEstate.estateReturn" class="summary-kv-row">
                  <dt>Graduated Rate Estate (GRE) tax</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.estateReturn.totalTax) }}</dd>
                </div>
              </dl>
            </SectionCard>

            <SectionCard title="Private corporation shares at death" guide="results">
              <template v-if="selectedEstate.sharesWay" #actions>
                <span class="milestone-badge primary">
                  {{ enumLabel(selectedEstate.sharesWay, SHARES_WAY_LABELS) }}
                </span>
              </template>
              <dl class="summary-kv-list">
                <div class="summary-kv-row">
                  <dt>Private corp shares FMV</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.shares) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Deemed capital gain on shares</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.sharesGain) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Final return tax on shares</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.sharesFinalReturnTax) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Estate tax on shares</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.sharesEstateTax) }}</dd>
                </div>
                <div class="summary-kv-row bold-cell">
                  <dt>Total tax on shares</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.taxOnShares) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Shareholder loans owed to corporations</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedEstate.owedToCorporations) }}</dd>
                </div>
              </dl>
            </SectionCard>
          </div>

          <SectionCard
            title="Estate summary"
            subtitle="Primary will, secondary will, outside estate, taxes, and net to heirs"
            guide="results"
          >
            <DataTable
              :columns="estateTableColumns"
              :rows="estates"
              :row-key="(e, idx) => e.personId ?? idx"
              :csv-name="`cfo-estate-${dollarBasis}`"
            />
          </SectionCard>
        </template>
        <p v-else class="muted-note empty-pad">No estate outcomes in this projection.</p>
      </div>
      </template>

      <template v-else>
        <div v-if="activeDependantTab === 'overview'" class="overview-stack">
          <div class="kpi-grid">
            <div class="kpi-tile">
              <span class="kpi-label">Closing accounts</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedDependantTotals?.closing) }}</span>
              <span class="kpi-sub tabular-nums">
                Cash {{ Money.format(selectedDependantTotals?.closingCash) }}
                · Registered {{ Money.format(selectedDependantTotals?.closingRegistered) }}
                · Non-registered {{ Money.format(selectedDependantTotals?.closingNonRegistered) }}
              </span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Deposits &amp; gifts</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedDependantTotals?.deposits) }}</span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Dividends &amp; trust</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedDependantTotals?.dividends) }}</span>
              <span v-if="selectedDependantTotals?.hasTrustDistributions" class="kpi-sub tabular-nums">
                Trust: {{ Money.format(selectedDependantTotals?.trustDistributions) }}
              </span>
            </div>
            <div class="kpi-tile">
              <span class="kpi-label">Lifetime tax paid</span>
              <span class="kpi-value tabular-nums">{{ Money.format(selectedDependantTotals?.tax) }}</span>
              <span class="kpi-sub tabular-nums">
                Total income: {{ Money.format(selectedDependantTotals?.income) }}
              </span>
            </div>
          </div>

          <SectionCard
            :title="`${dependantName(selectedDependant)}'s accounts over time`"
            subtitle="Stacked balances by category"
          >
            <EChart :option="dependantAccountsOption" height="300px" />
          </SectionCard>

          <div class="dependant-bottom-grid">
            <SectionCard
              title="Accounts &amp; holdings"
              subtitle="Owned accounts, beneficiary RESPs, and corporate shares"
              guide="results"
            >
              <DataTable
                v-if="dependantAccounts.length > 0"
                :columns="dependantOverviewAccountColumns"
                :rows="dependantAccounts"
                :row-key="(row) => row.account.id"
                :csv-name="`cfo-dependant-${selectedDependant.id}-overview-accounts-${dollarBasis}`"
              >
                <template #cell-account="{ row }">
                  <div class="account-name-cell">
                    <span>{{ row.account.name || row.account.id }}</span>
                    <span v-if="row.isBeneficiaryResp" class="subtle-tag">
                      {{ row.sharedResp ? 'RESP (beneficiary · shared)' : 'RESP (beneficiary)' }}
                    </span>
                  </div>
                </template>
              </DataTable>

              <div v-if="dependantShareholdings.length > 0" class="holdings-block">
                <h3 class="subsection-heading">Corporate shareholdings</h3>
                <DataTable
                  :columns="dependantShareholdingColumns"
                  :rows="dependantShareholdings"
                  :row-key="(sh) => sh.key"
                  :csv-name="`cfo-dependant-${selectedDependant.id}-shareholdings-${dollarBasis}`"
                />
              </div>

              <p
                v-if="dependantAccounts.length === 0 && dependantShareholdings.length === 0"
                class="muted-note"
              >
                No accounts, beneficiary RESPs, or corporate shareholdings for this dependant.
              </p>
            </SectionCard>

            <SectionCard
              title="Key cash flows (cumulative)"
              subtitle="Projection totals"
            >
              <dl class="summary-kv-list">
                <div class="summary-kv-row">
                  <dt>Deposits &amp; transfers</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedDependantTotals?.deposits) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Withdrawals</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedDependantTotals?.withdrawals) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Investment growth</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedDependantTotals?.growth) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Account income</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedDependantTotals?.accountIncome) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Dividends received</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedDependantTotals?.dividends) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Trust distributions</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedDependantTotals?.trustDistributions) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Total income</dt>
                  <dd class="tabular-nums">{{ Money.format(selectedDependantTotals?.income) }}</dd>
                </div>
                <div class="summary-kv-row">
                  <dt>Personal tax paid</dt>
                  <dd class="tabular-nums bold-cell">{{ Money.format(selectedDependantTotals?.tax) }}</dd>
                </div>
              </dl>
            </SectionCard>
          </div>
        </div>

        <div v-else-if="activeDependantTab === 'years'" class="overview-stack">
          <SectionCard
            title="Annual cash flows &amp; tax"
            subtitle="Deposits, withdrawals, dividends &amp; trust, and tax paid"
          >
            <EChart :option="dependantCashFlowOption" height="280px" />
          </SectionCard>

          <SectionCard
            title="Year-by-year projection"
            subtitle="Annual deposits, withdrawals, growth, tax, and closing balances"
            guide="results"
          >
            <DataTable
              :columns="dependantYearColumns"
              :rows="filteredDependantYears"
              :row-key="(y) => y.year ?? 0"
              :csv-name="`cfo-dependant-${selectedDependant.id}-years-${dollarBasis}`"
              empty-text="No years match the selected age filter."
            >
              <template #toolbar>
                <div class="filter-pills">
                  <button
                    type="button"
                    class="pill-btn"
                    :class="{ active: dependantYearFilter === 'all' }"
                    @click="dependantYearFilter = 'all'"
                  >
                    All years ({{ Count.format(years.length) }})
                  </button>
                  <button
                    type="button"
                    class="pill-btn"
                    :class="{ active: dependantYearFilter === 'minor' }"
                    @click="dependantYearFilter = 'minor'"
                  >
                    Under 18
                  </button>
                  <button
                    type="button"
                    class="pill-btn"
                    :class="{ active: dependantYearFilter === 'adult' }"
                    @click="dependantYearFilter = 'adult'"
                  >
                    18+ Adult
                  </button>
                </div>
              </template>
              <template #cell-year="{ row }">
                <span class="year-milestone-cell">
                  <span>{{ Year.format(row.year) }}</span>
                  <span v-if="row.ages?.[selectedDependant.id] === 18" class="milestone-badge primary">Age 18</span>
                  <span v-if="row.year === lastYear?.year" class="milestone-badge">Plan end</span>
                </span>
              </template>
            </DataTable>
          </SectionCard>
        </div>

        <SectionCard
          v-else-if="activeDependantTab === 'accounts'"
          title="Account balances by year"
          subtitle="Year-end closing balances for owned accounts and beneficiary RESPs"
          guide="results"
        >
          <DataTable
            :columns="dependantAccountColumns"
            :rows="dependantAccounts.length > 0 ? filteredDependantYears : []"
            :row-key="(y) => y.year ?? 0"
            :csv-name="`cfo-dependant-${selectedDependant.id}-accounts-${dollarBasis}`"
            empty-text="No accounts or beneficiary RESPs for this dependant."
          >
            <template #toolbar>
              <div class="filter-pills">
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: dependantYearFilter === 'all' }"
                  @click="dependantYearFilter = 'all'"
                >
                  All years ({{ Count.format(years.length) }})
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: dependantYearFilter === 'minor' }"
                  @click="dependantYearFilter = 'minor'"
                >
                  Under 18
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: dependantYearFilter === 'adult' }"
                  @click="dependantYearFilter = 'adult'"
                >
                  18+ Adult
                </button>
              </div>
            </template>
          </DataTable>
        </SectionCard>

        <SectionCard
          v-else
          title="Tax &amp; dividends"
          subtitle="Annual personal return figures and dividends received"
          guide="results"
        >
          <DataTable
            :columns="dependantTaxColumns"
            :rows="filteredDependantYears"
            :row-key="(y) => y.year ?? 0"
            :csv-name="`cfo-dependant-${selectedDependant.id}-tax-${dollarBasis}`"
            empty-text="No years match the selected age filter."
          >
            <template #toolbar>
              <div class="filter-pills">
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: dependantYearFilter === 'all' }"
                  @click="dependantYearFilter = 'all'"
                >
                  All years ({{ Count.format(years.length) }})
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: dependantYearFilter === 'minor' }"
                  @click="dependantYearFilter = 'minor'"
                >
                  Under 18
                </button>
                <button
                  type="button"
                  class="pill-btn"
                  :class="{ active: dependantYearFilter === 'adult' }"
                  @click="dependantYearFilter = 'adult'"
                >
                  18+ Adult
                </button>
              </div>
            </template>
          </DataTable>
        </SectionCard>
      </template>
    </template>
  </div>
</template>

<style scoped>
.empty-card {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 40px 24px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.empty-card p {
  margin: 0 0 6px;
  color: var(--color-on-surface-variant);
}

.sub-tabs {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--color-border);
  margin-bottom: var(--space-lg);
}

.scope-switcher {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: var(--space-md);
}

.scope-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
  min-width: 240px;
  padding: 10px 14px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
  text-align: left;
  cursor: pointer;
}

.scope-card.active {
  border-color: var(--color-primary);
  background: var(--color-primary-container);
}

.scope-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.scope-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.scope-card.active .scope-name {
  color: var(--color-on-primary-container);
}

.scope-sub {
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.scope-metric {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
}

.scope-value {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.scope-value-label {
  font-size: 11px;
  color: var(--color-muted);
}

.tab-btn {
  padding: 8px 14px;
  border: none;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.tab-btn.active {
  color: var(--color-primary);
  border-bottom-color: var(--color-primary);
}

.overview-stack,
.room-stack {
  display: flex;
  flex-direction: column;
  gap: var(--space-lg);
}

.hero-banner {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 20px 24px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  border-left-width: 4px;
  background: var(--color-surface-card);
}

.hero-main {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20px;
}

.hero-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
}

.hero-banner.funded {
  border-left-color: var(--color-success);
  background: var(--color-success-container);
}

.hero-banner.shortfall {
  border-left-color: var(--color-error);
  background: var(--color-error-container);
}

.hero-status-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.stress-hero-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 10px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  font-family: var(--font-body);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.stress-hero-pill.funded {
  color: var(--color-success);
  border-color: var(--color-success);
}

.stress-hero-pill.shortfall {
  color: var(--color-error);
  border-color: var(--color-error);
}

.hero-banner.funded .hero-status-row {
  color: var(--color-on-success-container);
}

.hero-banner.shortfall .hero-status-row {
  color: var(--color-on-error-container);
}

.hero-status-row h2 {
  font-size: 20px;
  line-height: 26px;
}

.hero-sub {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--color-on-surface-variant);
}

.hero-right {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
}

.hero-kpi-value {
  font-size: 28px;
  line-height: 34px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.hero-kpi-label {
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.kpi-tile {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.kpi-label {
  font-size: 12px;
  color: var(--color-on-surface-variant);
  font-weight: 500;
}

.kpi-value {
  font-size: 22px;
  line-height: 28px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.kpi-sub {
  font-size: 11px;
  line-height: 15px;
  color: var(--color-muted);
}

.charts-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-lg);
}

.dependant-bottom-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-lg);
  align-items: start;
}

.account-name-cell {
  display: flex;
  align-items: center;
  gap: 8px;
}

.subtle-tag {
  display: inline-flex;
  padding: 1px 6px;
  border-radius: var(--radius-sm);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
  font-size: 11px;
  font-weight: 500;
}

.holdings-block {
  margin-top: var(--space-md);
}

.subsection-heading {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.summary-kv-list {
  margin: 0;
  display: flex;
  flex-direction: column;
}

.summary-kv-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 9px 0;
  border-bottom: 1px solid var(--color-border);
  font-size: 13px;
}

.summary-kv-row:last-child {
  border-bottom: none;
}

.summary-kv-row dt {
  color: var(--color-on-surface-variant);
}

.summary-kv-row dd {
  margin: 0;
  color: var(--color-on-surface);
}

.year-select-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.year-milestone-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.milestone-badge {
  display: inline-flex;
  padding: 1px 6px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  color: var(--color-on-surface-variant);
  font-size: 10px;
  font-weight: 500;
}

.milestone-badge.primary {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.grid-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.column-chooser {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 12px;
}

.chooser-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
  margin-right: 4px;
}

.basis-tag {
  margin-left: auto;
  font-size: 12px;
  color: var(--color-muted);
}

.filter-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.pill-btn {
  padding: 5px 12px;
  border-radius: var(--radius-full);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.pill-btn.active {
  background: var(--color-primary-container);
  border-color: var(--color-primary);
  color: var(--color-on-primary-container);
}

.table-scroll {
  overflow-x: auto;
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-default);
}

.bold-cell {
  font-weight: 600;
}

.status-pill {
  display: inline-flex;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  font-size: 11px;
  font-weight: 500;
}

.status-pill.funded {
  background: var(--color-success-container);
  color: var(--color-on-success-container);
}

.status-pill.shortfall {
  background: var(--color-error-container);
  color: var(--color-on-error-container);
}

.text-input {
  width: auto;
  height: 32px;
  font-size: 12px;
}

.compact-select {
  width: auto;
}

.muted-note {
  margin: 0;
  color: var(--color-muted);
  font-size: 13px;
}

.empty-pad {
  padding: 20px;
}

.estate-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
}

.stress-inspect-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 12px;
  padding: 12px 16px;
  margin-bottom: var(--space-md);
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-primary);
  border-radius: var(--radius-default);
  background: var(--color-surface-card);
  font-size: 13px;
}

.stress-inspect-copy {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--color-on-surface);
}

.stress-inspect-copy .icon {
  color: var(--color-primary);
  flex-shrink: 0;
}

.stress-inspect-desc {
  color: var(--color-on-surface-variant);
}

.stress-inspect-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.stress-hero-pill.neutral {
  background: var(--color-surface-card);
  border-color: var(--color-border);
  color: var(--color-on-surface-variant);
}

.stress-hero-pill.neutral:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
}
</style>
