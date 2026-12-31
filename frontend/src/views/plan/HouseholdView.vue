<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import DataTable, { type DataTableColumn } from '@/components/ui/DataTable.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import InspectorDrawer from '@/components/ui/InspectorDrawer.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import { getJson } from '@/api/client';
import { Money } from '@/lib/format';
import { currentPlan, planVersion } from '@/stores/planStore';
import { loadNames, provinceName } from '@/stores/sources';
import type { components } from '@/api/schema';

type Taxpayer = components['schemas']['Taxpayer'];
type Dependant = components['schemas']['Dependant'];
type SchoolAttendance = components['schemas']['Dependant.SchoolAttendance'];
type OutsidePerson = components['schemas']['OutsidePerson'];
type UnionRelationship = components['schemas']['UnionRelationship'];
type ProvinceCode = NonNullable<components['schemas']['Residence']['province']>;

interface OfferedProvinces {
  people?: ProvinceCode[];
  defaultProvince?: ProvinceCode;
}

type PersonTab = 'basics' | 'room' | 'pensions' | 'estate';
type CoupleStatus = 'MARRIED' | 'COMMON_LAW' | 'SEPARATED' | 'DIVORCED';

const offeredProvinces = ref<ProvinceCode[]>([]);
const defaultProvinceCode = ref<ProvinceCode | undefined>(undefined);
const activeTabs = reactive<Record<string, PersonTab>>({});
const selectedDependantId = ref<string | null>(null);
const selectedCoupleStatus = ref<'SEPARATED' | 'DIVORCED' | null>(null);

watch(planVersion, () => {
  selectedDependantId.value = null;
  selectedCoupleStatus.value = null;
  for (const key of Object.keys(activeTabs)) delete activeTabs[key];
});

onMounted(async () => {
  void loadNames();
  try {
    const res = await getJson<OfferedProvinces>('/api/v1/projections/provinces');
    offeredProvinces.value = res.people ?? [];
    defaultProvinceCode.value = res.defaultProvince;
  } catch {
    // Keep empty if backend is not running yet.
  }
});

const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);

const dependants = computed<Dependant[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Dependant => p._type === 'DEPENDANT'),
);

const selectedDependant = computed<Dependant | null>(() => {
  if (!selectedDependantId.value) return null;
  return dependants.value.find((d) => d.id === selectedDependantId.value) ?? null;
});

const outsidePeople = computed<OutsidePerson[]>(() => currentPlan.value.outsidePeople ?? []);

const union = computed<UnionRelationship | null>(() => {
  const rel = (currentPlan.value.relationships ?? []).find(
    (r): r is UnionRelationship => r._type === 'UNION',
  );
  return rel ?? null;
});

const coupleStatus = computed<CoupleStatus>(() => {
  if (selectedCoupleStatus.value === 'DIVORCED' || union.value?.divorceDate) return 'DIVORCED';
  if (selectedCoupleStatus.value === 'SEPARATED' || union.value?.endDate) return 'SEPARATED';
  if (union.value?.type === 'COMMON_LAW') return 'COMMON_LAW';
  return 'MARRIED';
});

const secondPersonSubtitle = computed<string>(() => {
  if (coupleStatus.value === 'DIVORCED') return 'Former spouse';
  if (coupleStatus.value === 'SEPARATED') return 'Separated spouse';
  if (coupleStatus.value === 'COMMON_LAW') return 'Common-law partner';
  return 'Spouse';
});

function tabOf(id: string): PersonTab {
  return activeTabs[id] ?? 'basics';
}

function setTab(id: string, tab: PersonTab): void {
  activeTabs[id] = tab;
}

function updatePlanStartDate(val: string): void {
  currentPlan.value = { ...currentPlan.value, startDate: val || undefined };
}

function updateUnion(patch: Partial<UnionRelationship>): void {
  if (taxpayers.value.length < 2) return;
  const existing = union.value;
  const others = (currentPlan.value.relationships ?? []).filter((r) => r._type !== 'UNION');
  const personIds = taxpayers.value.map((t) => t.id);
  const next: UnionRelationship = {
    _type: 'UNION',
    type: existing?.type ?? 'MARRIED',
    ...existing,
    ...patch,
    personIds,
  };
  currentPlan.value = { ...currentPlan.value, relationships: [...others, next] };
}

function updateCoupleStatus(status: CoupleStatus): void {
  if (taxpayers.value.length < 2) return;
  if (status === 'MARRIED' || status === 'COMMON_LAW') {
    selectedCoupleStatus.value = null;
    updateUnion({
      type: status,
      endDate: undefined,
      divorceDate: undefined,
      affairsSettledDate: undefined,
    });
  } else if (status === 'SEPARATED') {
    selectedCoupleStatus.value = 'SEPARATED';
    updateUnion({
      type: union.value?.type ?? 'MARRIED',
      divorceDate: undefined,
    });
  } else if (status === 'DIVORCED') {
    selectedCoupleStatus.value = 'DIVORCED';
    updateUnion({
      type: 'MARRIED',
    });
  }
}

function removeTaxpayer(id: string): void {
  if (taxpayers.value.length <= 1) return;
  const nextPeople = (currentPlan.value.people ?? []).filter((p) => p.id !== id);
  const nextRelationships = (currentPlan.value.relationships ?? []).filter((r) => r._type !== 'UNION');
  selectedCoupleStatus.value = null;
  currentPlan.value = {
    ...currentPlan.value,
    people: nextPeople,
    relationships: nextRelationships.length > 0 ? nextRelationships : undefined,
    supporterIds: undefined,
  };
}

function updateTaxpayer(id: string, patch: Partial<Taxpayer>): void {
  const nextPeople = (currentPlan.value.people ?? []).map((p) =>
    p._type === 'TAXPAYER' && p.id === id ? { ...p, ...patch } : p,
  );
  currentPlan.value = { ...currentPlan.value, people: nextPeople };
}

function updateTaxpayerProvince(person: Taxpayer, province: string): void {
  const [first, ...rest] = person.residences ?? [];
  if (!province) {
    updateTaxpayer(person.id, { residences: rest.length > 0 ? rest : undefined });
    return;
  }
  const from = first?.from || currentPlan.value.startDate || '2026-01-01';
  updateTaxpayer(person.id, {
    residences: [{ ...first, from, province: province as ProvinceCode }, ...rest],
  });
}

function cppEstimateAt65(person: Taxpayer): number | undefined {
  return person.cpp?._type === 'ESTIMATE' ? person.cpp.annualAt65 : undefined;
}

function updateCppEstimate(person: Taxpayer, value: number | null): void {
  const existing = person.cpp;
  if (existing?._type === 'EARNINGS') return;
  if (value === null) {
    if (!existing) return;
    const hasOther =
      existing.starts !== undefined ||
      Boolean(existing.stopsContributing) ||
      existing.postRetirementBenefitsInPay !== undefined;
    updateTaxpayer(person.id, {
      cpp: hasOther ? { ...existing, annualAt65: 0 } : undefined,
    });
    return;
  }
  updateTaxpayer(person.id, {
    cpp: {
      ...(existing ?? {}),
      _type: 'ESTIMATE',
      annualAt65: value,
    },
  });
}

function updateOpening(
  person: Taxpayer,
  key: keyof NonNullable<Taxpayer['opening']>,
  value: number | null,
): void {
  const opening = { ...(person.opening ?? {}) };
  if (value === null) {
    delete opening[key];
  } else {
    (opening as Record<string, unknown>)[key] = value;
  }
  updateTaxpayer(person.id, { opening });
}

function addTaxpayer(): void {
  if (taxpayers.value.length >= 2) return;
  const id = taxpayers.value.length === 0 ? 'p1' : 'p2';
  const name = taxpayers.value.length === 0 ? 'Alex' : 'Sam';
  const person: Taxpayer = {
    _type: 'TAXPAYER',
    id,
    name,
    birthDate: '1978-01-01',
    retirementDate: '2043-01-01',
    lifeExpectancy: 95,
  };
  currentPlan.value = {
    ...currentPlan.value,
    people: [...(currentPlan.value.people ?? []), person],
  };
}

function addDependant(): void {
  const idx = dependants.value.length + 1;
  const dep: Dependant = {
    _type: 'DEPENDANT',
    id: `dep-${idx}`,
    name: `Dependant ${idx}`,
    type: 'CHILD',
    birthDate: '2014-01-01',
  };
  currentPlan.value = {
    ...currentPlan.value,
    people: [...(currentPlan.value.people ?? []), dep],
  };
  selectedDependantId.value = dep.id;
}

const householdAddItems = computed<AddMenuItem[]>(() => {
  const items: AddMenuItem[] = [];
  if (taxpayers.value.length < 2) {
    items.push({
      id: 'taxpayer',
      label: taxpayers.value.length === 0 ? 'Person' : 'Spouse',
      description:
        taxpayers.value.length === 0
          ? 'Primary taxpayer in the household'
          : 'Spouse or common-law partner',
      icon: 'person_add',
    });
  }
  items.push({
    id: 'dependant',
    label: 'Dependant',
    description: 'Child, parent, or grandparent',
    icon: 'group_add',
  });
  return items;
});

function onAddHouseholdItem(id: string): void {
  if (id === 'taxpayer') {
    addTaxpayer();
  } else if (id === 'dependant') {
    addDependant();
  }
}

function updateDependant(id: string, patch: Partial<Dependant>): void {
  const nextPeople = (currentPlan.value.people ?? []).map((p) =>
    p._type === 'DEPENDANT' && p.id === id ? { ...p, ...patch } : p,
  );
  currentPlan.value = { ...currentPlan.value, people: nextPeople };
}

function removeDependant(id: string): void {
  const nextPeople = (currentPlan.value.people ?? []).filter((p) => p.id !== id);
  currentPlan.value = { ...currentPlan.value, people: nextPeople };
  if (selectedDependantId.value === id) {
    selectedDependantId.value = null;
  }
}

function defaultSchoolStartMonth(dep: Dependant): string {
  const birthYear = Number.parseInt((dep.birthDate ?? '').slice(0, 4), 10);
  if (Number.isFinite(birthYear) && birthYear > 1900) {
    return `${birthYear + 18}-09`;
  }
  const startYear = Number.parseInt((currentPlan.value.startDate ?? '2026').slice(0, 4), 10);
  return `${Number.isFinite(startYear) ? startYear : 2026}-09`;
}

function defaultSchoolEndMonth(fromMonth: string): string {
  const yr = Number.parseInt(fromMonth.slice(0, 4), 10);
  return Number.isFinite(yr) ? `${yr + 4}-04` : '2034-04';
}

function addSchoolPeriod(dep: Dependant): void {
  const from = defaultSchoolStartMonth(dep);
  const next: SchoolAttendance = {
    from,
    to: defaultSchoolEndMonth(from),
    attendance: 'FULL_TIME',
  };
  updateDependant(dep.id, { school: [...(dep.school ?? []), next] });
}

function updateSchoolPeriod(dep: Dependant, index: number, patch: Partial<SchoolAttendance>): void {
  const list = [...(dep.school ?? [])];
  const row = list[index];
  if (!row) return;
  list[index] = { ...row, ...patch };
  updateDependant(dep.id, { school: list });
}

function removeSchoolPeriod(dep: Dependant, index: number): void {
  const list = (dep.school ?? []).filter((_, i) => i !== index);
  updateDependant(dep.id, { school: list.length > 0 ? list : undefined });
}

function schoolSummary(dep: Dependant): string {
  const periods = dep.school ?? [];
  if (periods.length === 0) return '—';
  const first = periods[0];
  const att = first.attendance === 'PART_TIME' ? 'Part-time' : 'Full-time';
  const fromYr = first.from?.slice(0, 4) || '';
  const toYr = first.to?.slice(0, 4) || '';
  const span = fromYr && toYr ? `${fromYr}–${toYr}` : fromYr || toYr;
  const parts = [`${att}${span ? ` ${span}` : ''}`];
  if (first.tuition !== undefined && first.tuition > 0) {
    parts.push(`${Money.format(first.tuition)} tuition`);
  }
  if (periods.length > 1) {
    parts.push(`+${periods.length - 1} more`);
  }
  return parts.join(' · ');
}

function dependantCreditsSummary(dep: Dependant): string {
  const parts: string[] = [];
  if (dep.disabilityTaxCredit) parts.push('DTC');
  if (dep.infirm) parts.push('Infirm');
  return parts.length > 0 ? parts.join(', ') : '—';
}

const dependantColumns: ReadonlyArray<DataTableColumn<Dependant>> = [
  {
    key: 'name',
    label: 'Name',
    bold: true,
    value: (dep) => dep.name || dep.id,
  },
  {
    key: 'type',
    label: 'Type',
    value: (dep) => (dep.type === 'PARENT_OR_GRANDPARENT' ? 'Parent / Grandparent' : 'Child'),
  },
  {
    key: 'birthDate',
    label: 'Birth date',
    tabular: true,
    value: (dep) => dep.birthDate,
  },
  {
    key: 'credits',
    label: 'Credits',
    value: (dep) => dependantCreditsSummary(dep),
  },
  {
    key: 'school',
    label: 'School & tuition',
    tabular: true,
    value: (dep) => schoolSummary(dep),
  },
];

function addOutsidePerson(): void {
  const idx = outsidePeople.value.length + 1;
  const next: OutsidePerson = { id: `outside-${idx}` };
  currentPlan.value = {
    ...currentPlan.value,
    outsidePeople: [...outsidePeople.value, next],
  };
}

function removeOutsidePerson(id: string): void {
  currentPlan.value = {
    ...currentPlan.value,
    outsidePeople: outsidePeople.value.filter((o) => o.id !== id),
  };
}
</script>

<template>
  <div class="household-view">
    <PageHeader
      title="Household"
      subtitle="Plan timeline, relationship, household members, and dependants"
      guide="people"
    >
      <template #actions>
        <AddMenuButton
          :label="taxpayers.length < 2 ? 'Add person' : 'Add dependant'"
          :items="householdAddItems"
          @select="onAddHouseholdItem"
        />
      </template>
    </PageHeader>

    <div class="cards-stack">
      <SectionCard
        title="Plan basics"
        subtitle="Baseline timeline, marital relationship, and union dates"
        guide="people"
      >
        <div :class="taxpayers.length === 2 ? 'grid-3' : 'grid-2'">
          <label class="field">
            <span class="field-label">Plan start date</span>
            <input
              id="plan-startDate"
              type="date"
              class="text-input tabular-nums"
              :value="currentPlan.startDate ?? ''"
              @input="(e) => updatePlanStartDate((e.target as HTMLInputElement).value)"
            />
            <span class="field-hint">Empty defaults to today</span>
          </label>

          <label class="field">
            <span class="field-label">Relationship</span>
            <select
              v-if="taxpayers.length < 2"
              class="text-input"
              value="SINGLE"
              disabled
            >
              <option value="SINGLE">Single</option>
            </select>
            <select
              v-else
              class="text-input"
              :value="coupleStatus"
              @change="(e) => updateCoupleStatus((e.target as HTMLSelectElement).value as CoupleStatus)"
            >
              <option value="MARRIED">Married</option>
              <option value="COMMON_LAW">Common-law</option>
              <option value="SEPARATED">Separated</option>
              <option value="DIVORCED">Divorced</option>
            </select>
            <span v-if="taxpayers.length < 2" class="field-hint">Add a spouse to set a couple relationship</span>
          </label>

          <label v-if="taxpayers.length === 2" class="field">
            <span class="field-label">Union start date</span>
            <input
              type="date"
              class="text-input tabular-nums"
              :value="union?.startDate ?? ''"
              @input="(e) => updateUnion({ startDate: (e.target as HTMLInputElement).value || undefined })"
            />
          </label>
        </div>

        <div v-if="taxpayers.length === 2 && (coupleStatus === 'SEPARATED' || coupleStatus === 'DIVORCED')" class="grid-3 union-dates-row">
          <label class="field">
            <span class="field-label">Separation date</span>
            <input
              type="date"
              class="text-input tabular-nums"
              :value="union?.endDate ?? ''"
              @input="(e) => updateUnion({ endDate: (e.target as HTMLInputElement).value || undefined })"
            />
          </label>
          <label v-if="coupleStatus === 'DIVORCED'" class="field">
            <span class="field-label">Divorce date</span>
            <input
              type="date"
              class="text-input tabular-nums"
              :value="union?.divorceDate ?? ''"
              @input="(e) => updateUnion({ divorceDate: (e.target as HTMLInputElement).value || undefined })"
            />
          </label>
          <label v-if="coupleStatus === 'SEPARATED'" class="field">
            <span class="field-label">Union type</span>
            <select
              class="text-input"
              :value="union?.type ?? 'MARRIED'"
              @change="(e) => updateUnion({ type: (e.target as HTMLSelectElement).value as UnionRelationship['type'] })"
            >
              <option value="MARRIED">Married</option>
              <option value="COMMON_LAW">Common-law</option>
            </select>
          </label>
        </div>

        <AdvancedToggle v-if="taxpayers.length === 2" label="Advanced" summary="Cohabitation start, living apart election">
          <div class="grid-3">
            <label class="field">
              <span class="field-label">Cohabitation start</span>
              <input
                type="date"
                class="text-input tabular-nums"
                :value="union?.cohabitationStartDate ?? ''"
                @input="(e) => updateUnion({ cohabitationStartDate: (e.target as HTMLInputElement).value || undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label">Affairs settled date</span>
              <input
                type="date"
                class="text-input tabular-nums"
                :value="union?.affairsSettledDate ?? ''"
                @input="(e) => updateUnion({ affairsSettledDate: (e.target as HTMLInputElement).value || undefined })"
              />
            </label>
            <label class="field checkbox-field">
              <span class="field-label">Living apart election</span>
              <input
                type="checkbox"
                :checked="Boolean(union?.livingApartElection)"
                @change="(e) => updateUnion({ livingApartElection: (e.target as HTMLInputElement).checked })"
              />
            </label>
          </div>
        </AdvancedToggle>
      </SectionCard>

      <div v-if="taxpayers.length > 0" class="people-grid">
        <SectionCard
          v-for="(person, idx) in taxpayers"
          :key="person.id"
          :title="person.name || `Person ${idx + 1}`"
          :subtitle="idx === 0 ? 'Primary taxpayer' : secondPersonSubtitle"
        >
          <template v-if="taxpayers.length > 1" #actions>
            <button
              type="button"
              class="btn-danger-link"
              @click="removeTaxpayer(person.id)"
            >
              Remove
            </button>
          </template>
          <div class="person-tabs" role="tablist">
            <button
              type="button"
              role="tab"
              class="tab-btn"
              :class="{ active: tabOf(person.id) === 'basics' }"
              :aria-selected="tabOf(person.id) === 'basics'"
              @click="setTab(person.id, 'basics')"
            >
              Basics
            </button>
            <button
              type="button"
              role="tab"
              class="tab-btn"
              :class="{ active: tabOf(person.id) === 'room' }"
              :aria-selected="tabOf(person.id) === 'room'"
              @click="setTab(person.id, 'room')"
            >
              Room &amp; Last Return
            </button>
            <button
              type="button"
              role="tab"
              class="tab-btn"
              :class="{ active: tabOf(person.id) === 'pensions' }"
              :aria-selected="tabOf(person.id) === 'pensions'"
              @click="setTab(person.id, 'pensions')"
            >
              Pensions
            </button>
            <button
              type="button"
              role="tab"
              class="tab-btn"
              :class="{ active: tabOf(person.id) === 'estate' }"
              :aria-selected="tabOf(person.id) === 'estate'"
              @click="setTab(person.id, 'estate')"
            >
              Business &amp; Estate
            </button>
          </div>

          <div v-if="tabOf(person.id) === 'basics'" class="tab-panel">
            <div class="grid-2">
              <label class="field">
                <span class="field-label">Name</span>
                <input
                  type="text"
                  class="text-input"
                  :value="person.name ?? ''"
                  @input="(e) => updateTaxpayer(person.id, { name: (e.target as HTMLInputElement).value })"
                />
              </label>

              <label class="field">
                <span class="field-label">Date of birth</span>
                <input
                  type="date"
                  class="text-input tabular-nums"
                  :value="person.birthDate ?? ''"
                  @input="(e) => updateTaxpayer(person.id, { birthDate: (e.target as HTMLInputElement).value })"
                />
              </label>

              <label class="field">
                <span class="field-label">Province</span>
                <select
                  class="text-input"
                  :value="person.residences?.[0]?.province ?? ''"
                  @change="(e) => updateTaxpayerProvince(person, (e.target as HTMLSelectElement).value)"
                >
                  <option value="">
                    Default{{ defaultProvinceCode ? `: ${provinceName(defaultProvinceCode)}` : '' }}
                  </option>
                  <option v-for="code in offeredProvinces" :key="code" :value="code">
                    {{ provinceName(code) }} ({{ code }})
                  </option>
                </select>
              </label>

              <label class="field">
                <span class="field-label">Life expectancy (age)</span>
                <input
                  type="number"
                  min="1"
                  max="120"
                  class="text-input tabular-nums"
                  :value="person.lifeExpectancy"
                  @input="(e) => updateTaxpayer(person.id, { lifeExpectancy: Number((e.target as HTMLInputElement).value) })"
                />
              </label>
            </div>

            <AdvancedToggle label="Advanced" summary="DTC, infirm, US Social Security">
              <div class="checks-row">
                <label class="check-field">
                  <input
                    type="checkbox"
                    :checked="Boolean(person.disabilityTaxCredit)"
                    @change="(e) => updateTaxpayer(person.id, { disabilityTaxCredit: (e.target as HTMLInputElement).checked })"
                  />
                  <span>Disability tax credit (DTC)</span>
                </label>
                <label class="check-field">
                  <input
                    type="checkbox"
                    :checked="Boolean(person.infirm)"
                    @change="(e) => updateTaxpayer(person.id, { infirm: (e.target as HTMLInputElement).checked })"
                  />
                  <span>Infirm</span>
                </label>
                <label class="check-field">
                  <input
                    type="checkbox"
                    :checked="Boolean(person.usSocialSecurityBenefitsSinceBefore1996)"
                    @change="(e) => updateTaxpayer(person.id, { usSocialSecurityBenefitsSinceBefore1996: (e.target as HTMLInputElement).checked })"
                  />
                  <span>US Social Security since before 1996</span>
                </label>
              </div>
            </AdvancedToggle>
          </div>

          <div v-else-if="tabOf(person.id) === 'room'" class="tab-panel">
            <div class="grid-2">
              <label class="field">
                <span class="field-label">
                  <span>TFSA room</span>
                  <FormLineBadge operation="projections" :path="`people[${idx}].opening.tfsaRoom`" />
                </span>
                <MoneyInput
                  :model-value="person.opening?.tfsaRoom"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(person, 'tfsaRoom', v)"
                />
                <span class="field-hint">CRA My Account TFSA contribution room</span>
              </label>

              <label class="field">
                <span class="field-label">
                  <span>RRSP deduction limit</span>
                  <FormLineBadge operation="projections" :path="`people[${idx}].opening.rrspRoom`" />
                </span>
                <MoneyInput
                  :model-value="person.opening?.rrspRoom"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(person, 'rrspRoom', v)"
                />
                <span class="field-hint">Notice of assessment: RRSP deduction limit</span>
              </label>

              <label class="field">
                <span class="field-label">Opening tax owing</span>
                <MoneyInput
                  :model-value="person.opening?.taxOwing"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(person, 'taxOwing', v)"
                />
              </label>

              <label class="field">
                <span class="field-label">Unused RRSP contributions</span>
                <MoneyInput
                  :model-value="person.opening?.unusedRrspContributions"
                  placeholder="$0"
                  @update:model-value="(v) => updateOpening(person, 'unusedRrspContributions', v)"
                />
              </label>
            </div>

            <AdvancedToggle label="Advanced" summary="Undeducted premiums, instalments">
              <div class="grid-2">
                <label class="field">
                  <span class="field-label">Undeducted RRSP premiums</span>
                  <MoneyInput
                    :model-value="person.opening?.undeductedRrspPremiums"
                    placeholder="$0"
                    @update:model-value="(v) => updateOpening(person, 'undeductedRrspPremiums', v)"
                  />
                </label>
                <label class="field">
                  <span class="field-label">Instalments</span>
                  <select
                    class="text-input"
                    :value="person.instalments ?? 'AUTO'"
                    @change="(e) => updateTaxpayer(person.id, { instalments: (e.target as HTMLSelectElement).value as Taxpayer['instalments'] })"
                  >
                    <option value="AUTO">Auto</option>
                    <option value="QUARTERLY">Quarterly</option>
                    <option value="NONE">None</option>
                  </select>
                </label>
              </div>
            </AdvancedToggle>
          </div>

          <div v-else-if="tabOf(person.id) === 'pensions'" class="tab-panel">
            <div class="grid-2">
              <label v-if="person.cpp?._type === 'EARNINGS'" class="field">
                <span class="field-label">CPP pension</span>
                <input
                  type="text"
                  class="text-input"
                  value="From earnings record"
                  disabled
                />
                <span class="field-hint">Calculated from pensionable earnings history</span>
              </label>

              <label v-else class="field">
                <span class="field-label">CPP estimate at 65</span>
                <MoneyInput
                  :model-value="cppEstimateAt65(person)"
                  placeholder="$0"
                  @update:model-value="(v) => updateCppEstimate(person, v)"
                />
                <span class="field-hint">Yearly pension at 65 from Service Canada</span>
              </label>

              <label class="field">
                <span class="field-label">OAS residency years</span>
                <input
                  type="number"
                  min="0"
                  max="40"
                  class="text-input tabular-nums"
                  :value="person.oas?.residencyYears ?? ''"
                  placeholder="40"
                  @input="(e) => {
                    const val = (e.target as HTMLInputElement).value;
                    updateTaxpayer(person.id, {
                      oas: { ...(person.oas ?? {}), residencyYears: val === '' ? undefined : Number(val) },
                    });
                  }"
                />
                <span class="field-hint">Years in Canada after age 18 (max 40)</span>
              </label>

              <label class="field">
                <span class="field-label">Resident in Canada since</span>
                <input
                  type="date"
                  class="text-input tabular-nums"
                  :value="person.oas?.residentInCanadaSince ?? ''"
                  @input="(e) => updateTaxpayer(person.id, {
                    oas: { ...(person.oas ?? {}), residentInCanadaSince: (e.target as HTMLInputElement).value || undefined },
                  })"
                />
              </label>
            </div>
          </div>

          <div v-else class="tab-panel">
            <div class="grid-2">
              <label class="field">
                <span class="field-label">Charitable gifts by will</span>
                <MoneyInput
                  :model-value="person.charitableGiftsByWill"
                  placeholder="$0"
                  @update:model-value="(v) => updateTaxpayer(person.id, { charitableGiftsByWill: v ?? undefined })"
                />
              </label>

              <label class="check-field check-aligned">
                <input
                  type="checkbox"
                  :checked="Boolean(person.contraryIntentionAppearsByWill)"
                  @change="(e) => updateTaxpayer(person.id, { contraryIntentionAppearsByWill: (e.target as HTMLInputElement).checked })"
                />
                <span>Contrary intention appears by will</span>
              </label>
            </div>
          </div>
        </SectionCard>
      </div>

      <SectionCard
        title="Dependants"
        subtitle="Children, parents, or grandparents for credits, tuition, and RESP eligibility"
        guide="people"
      >
        <div :class="['split-layout', { single: !selectedDependant }]">
          <div class="table-pane">
            <DataTable
              :columns="dependantColumns"
              :rows="dependants"
              :row-key="(dep) => dep.id"
              :row-class="(dep) => (selectedDependantId === dep.id ? 'selected' : undefined)"
              selectable
              csv-name="dependants"
              @row-click="(dep) => (selectedDependantId = selectedDependantId === dep.id ? null : dep.id)"
            >
              <template #cell-credits="{ row: dep }">
                <span v-if="dep.disabilityTaxCredit" class="pill">DTC</span>
                <span v-if="dep.infirm" class="pill">Infirm</span>
                <span v-if="!dep.disabilityTaxCredit && !dep.infirm" class="muted">—</span>
              </template>
              <template #empty>
                <p class="empty-note empty-pad">No dependants added yet.</p>
              </template>
            </DataTable>
          </div>

          <InspectorDrawer
            v-if="selectedDependant"
            :title="`${selectedDependant.name || selectedDependant.id} · Dependant`"
            :subtitle="selectedDependant.type === 'PARENT_OR_GRANDPARENT' ? 'Parent or grandparent' : 'Child'"
            closable
            @close="selectedDependantId = null"
            @remove="removeDependant(selectedDependant.id)"
          >
            <label class="field">
              <span class="field-label">Name</span>
              <input
                type="text"
                class="text-input"
                :value="selectedDependant.name ?? ''"
                @input="(e) => updateDependant(selectedDependant!.id, { name: (e.target as HTMLInputElement).value })"
              />
            </label>
            <label class="field">
              <span class="field-label">Type</span>
              <select
                class="text-input"
                :value="selectedDependant.type ?? 'CHILD'"
                @change="(e) => updateDependant(selectedDependant!.id, { type: (e.target as HTMLSelectElement).value as Dependant['type'] })"
              >
                <option value="CHILD">Child</option>
                <option value="PARENT_OR_GRANDPARENT">Parent or grandparent</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label">Birth date</span>
              <input
                type="date"
                class="text-input tabular-nums"
                :value="selectedDependant.birthDate ?? ''"
                @input="(e) => updateDependant(selectedDependant!.id, { birthDate: (e.target as HTMLInputElement).value })"
              />
            </label>
            <div class="checks-row">
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedDependant.disabilityTaxCredit)"
                  @change="(e) => updateDependant(selectedDependant!.id, { disabilityTaxCredit: (e.target as HTMLInputElement).checked })"
                />
                <span>Disability tax credit (DTC)</span>
              </label>
              <label class="check-field">
                <input
                  type="checkbox"
                  :checked="Boolean(selectedDependant.infirm)"
                  @change="(e) => updateDependant(selectedDependant!.id, { infirm: (e.target as HTMLInputElement).checked })"
                />
                <span>Infirm</span>
              </label>
            </div>

            <div class="school-section">
              <div class="school-header">
                <span class="school-heading">Post-secondary school periods</span>
                <button
                  type="button"
                  class="btn-secondary btn-sm"
                  @click="addSchoolPeriod(selectedDependant)"
                >
                  <span class="icon icon-xs" aria-hidden="true">add</span>
                  <span>Add period</span>
                </button>
              </div>
              <div
                v-for="(period, pIdx) in selectedDependant.school ?? []"
                :key="pIdx"
                class="school-card"
              >
                <div class="grid-2">
                  <label class="field">
                    <span class="field-label">From month</span>
                    <input
                      type="month"
                      class="text-input tabular-nums"
                      :value="period.from"
                      @input="(e) => updateSchoolPeriod(selectedDependant!, pIdx, { from: (e.target as HTMLInputElement).value })"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">To month</span>
                    <input
                      type="month"
                      class="text-input tabular-nums"
                      :value="period.to"
                      @input="(e) => updateSchoolPeriod(selectedDependant!, pIdx, { to: (e.target as HTMLInputElement).value })"
                    />
                  </label>
                  <label class="field">
                    <span class="field-label">Attendance</span>
                    <select
                      class="text-input"
                      :value="period.attendance"
                      @change="(e) => updateSchoolPeriod(selectedDependant!, pIdx, { attendance: (e.target as HTMLSelectElement).value as SchoolAttendance['attendance'] })"
                    >
                      <option value="FULL_TIME">Full-time</option>
                      <option value="PART_TIME">Part-time</option>
                    </select>
                  </label>
                  <label class="field">
                    <span class="field-label">
                      <span>Period tuition</span>
                      <FormLineBadge label="T1 Sch. 11" />
                    </span>
                    <MoneyInput
                      :model-value="period.tuition"
                      placeholder="$0"
                      @update:model-value="(v) => updateSchoolPeriod(selectedDependant!, pIdx, { tuition: v ?? undefined })"
                    />
                  </label>
                </div>
                <div class="school-card-actions">
                  <button
                    type="button"
                    class="row-remove-btn"
                    aria-label="Remove school period"
                    @click="removeSchoolPeriod(selectedDependant!, pIdx)"
                  >
                    <span class="icon icon-xs" aria-hidden="true">delete</span>
                  </button>
                </div>
              </div>
              <p class="muted-hint">
                School periods determine RESP EAP eligibility and tuition tax credits.
              </p>
            </div>
          </InspectorDrawer>
        </div>
      </SectionCard>

      <SectionCard
        title="Outside people"
        subtitle="Related non-household individuals (co-shareholders, settlors, or trust beneficiaries)"
      >
        <template #actions>
          <button type="button" class="btn-secondary" @click="addOutsidePerson">
            <span class="icon icon-sm" aria-hidden="true">add</span>
            <span>Add outside person</span>
          </button>
        </template>
        <div v-if="outsidePeople.length > 0" class="outside-list">
          <div v-for="op in outsidePeople" :key="op.id" class="outside-row">
            <span class="tabular-nums">{{ op.id }}</span>
            <button
              type="button"
              class="row-remove-btn"
              aria-label="Remove outside person"
              @click="removeOutsidePerson(op.id)"
            >
              <span class="icon icon-xs" aria-hidden="true">delete</span>
            </button>
          </div>
        </div>
        <p v-else class="empty-note">None added.</p>
      </SectionCard>
    </div>
  </div>
</template>

<style scoped>
.cards-stack {
  display: flex;
  flex-direction: column;
  gap: var(--space-lg);
}

.people-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(420px, 1fr));
  gap: var(--space-lg);
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  align-items: start;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
  align-items: start;
}

.person-tabs {
  display: flex;
  gap: 4px;
  border-bottom: 1px solid var(--color-border);
  margin: -6px 0 16px;
}

.tab-btn {
  padding: 8px 12px;
  border: none;
  border-bottom: 2px solid transparent;
  background: transparent;
  color: var(--color-on-surface-variant);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}

.tab-btn:hover {
  color: var(--color-on-surface);
}

.tab-btn.active {
  color: var(--color-primary);
  border-bottom-color: var(--color-primary);
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.field-label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface);
}

.field-hint {
  font-size: 12px;
  color: var(--color-muted);
}

.checks-row {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  margin-top: 8px;
}

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--color-on-surface);
  cursor: pointer;
}

.check-aligned {
  align-self: end;
  height: 36px;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.data-table th,
.data-table td {
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
}

.data-table th {
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.table-pane {
  min-width: 0;
}

.empty-pad {
  padding: 16px;
}

.pill {
  display: inline-flex;
  padding: 1px 7px;
  margin-right: 4px;
  border-radius: var(--radius-full);
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
  font-size: 11px;
  font-weight: 500;
}

.muted,
.empty-note {
  margin: 0;
  color: var(--color-muted);
  font-size: 13px;
}

.split-layout {
  display: grid;
  grid-template-columns: minmax(0, 65%) minmax(280px, 35%);
  gap: var(--space-md);
  align-items: start;
}

.split-layout.single {
  grid-template-columns: minmax(0, 1fr);
}

.row-remove-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-muted);
  cursor: pointer;
}

.row-remove-btn:hover {
  background: var(--color-error-container);
  color: var(--color-error);
}

.outside-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.outside-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 12px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
}

.school-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-top: 12px;
  border-top: 1px solid var(--color-border);
}

.school-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.school-heading {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.school-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px;
  border-radius: 6px;
  background: var(--color-surface-subtle);
  border: 1px solid var(--color-border);
}

.school-card-actions {
  display: flex;
  justify-content: flex-end;
}

.btn-sm {
  height: 28px;
  padding: 0 8px;
  font-size: 12px;
}

.muted-hint {
  margin: 0;
  font-size: 12px;
  color: var(--color-muted);
}

.union-dates-row {
  margin-top: 16px;
}

.checkbox-field {
  align-items: flex-start;
  justify-content: center;
  gap: 8px;
}

.btn-danger-link {
  border: none;
  background: transparent;
  color: var(--color-error);
  font-size: 12px;
  font-weight: 500;
  padding: 4px 8px;
  border-radius: 6px;
  cursor: pointer;
}

.btn-danger-link:hover {
  background: var(--color-error-container);
}
</style>
