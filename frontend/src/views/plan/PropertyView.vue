<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import EntitySelector, { type EntityCardItem } from '@/components/ui/EntitySelector.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import PlanDateInput from '@/components/ui/PlanDateInput.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { getJson } from '@/api/client';
import { Money, parseOptionalInt } from '@/lib/format';
import { apiNames, loadNames, provinceName } from '@/stores/sources';
import { currentPlan, planVersion } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Property = components['schemas']['Property'];
type PropertyPurchase = components['schemas']['Property.Purchase'];
type PropertySale = components['schemas']['Property.Sale'];
type PropertyRental = components['schemas']['Property.Rental'];
type PropertyBuilding = components['schemas']['Property.Building'];
type Growth = components['schemas']['Growth'];
type Taxpayer = components['schemas']['Taxpayer'];
type Account = components['schemas']['Account'];
type ProvincialPurchase = NonNullable<PropertyPurchase['provincial']>;
type FirstTimePurchaser = NonNullable<ProvincialPurchase['firstTimePurchasers']>[number];
type FlippedEvent = NonNullable<PropertySale['flippedPropertyEvent']>;
type ProvinceOrState = NonNullable<Property['provinceOrState']>;
type OfferedProvinces = components['schemas']['PlanProvinces.Offered'];

const FLIPPED_PROPERTY_EVENTS: ReadonlyArray<{ value: FlippedEvent; label: string }> = [
  { value: 'DEATH', label: 'Death' },
  { value: 'HOUSEHOLD_ADDITION', label: 'Household addition' },
  { value: 'MARRIAGE_BREAKDOWN', label: 'Marriage or common-law breakdown' },
  { value: 'THREAT_TO_PERSONAL_SAFETY', label: 'Threat to personal safety' },
  { value: 'SERIOUS_ILLNESS_OR_DISABILITY', label: 'Serious illness or disability' },
  { value: 'ELIGIBLE_RELOCATION', label: 'Eligible relocation' },
  { value: 'INVOLUNTARY_TERMINATION', label: 'Involuntary termination' },
  { value: 'INSOLVENCY', label: 'Insolvency' },
  { value: 'DESTRUCTION_OR_EXPROPRIATION', label: 'Destruction or expropriation' },
];

type RentalExpenseKey =
  | 'advertising'
  | 'insurance'
  | 'interestAndBankCharges'
  | 'officeExpenses'
  | 'professionalFees'
  | 'managementAndAdministrationFees'
  | 'repairsAndMaintenance'
  | 'salaries'
  | 'propertyTaxes'
  | 'travel'
  | 'utilities'
  | 'motorVehicleExpenses'
  | 'otherExpenses';

const RENTAL_EXPENSE_FIELDS: ReadonlyArray<{
  key: RentalExpenseKey;
  label: string;
  line: string;
}> = [
  { key: 'advertising', label: 'Advertising', line: 'T776 8521' },
  { key: 'insurance', label: 'Insurance', line: 'T776 8690' },
  { key: 'interestAndBankCharges', label: 'Interest & bank charges', line: 'T776 8710' },
  { key: 'officeExpenses', label: 'Office expenses', line: 'T776 8810' },
  { key: 'professionalFees', label: 'Professional fees', line: 'T776 8860' },
  { key: 'managementAndAdministrationFees', label: 'Management & admin fees', line: 'T776 8871' },
  { key: 'repairsAndMaintenance', label: 'Repairs & maintenance', line: 'T776 8960' },
  { key: 'salaries', label: 'Salaries, wages & benefits', line: 'T776 9060' },
  { key: 'propertyTaxes', label: 'Property taxes', line: 'T776 9180' },
  { key: 'travel', label: 'Travel', line: 'T776 9200' },
  { key: 'utilities', label: 'Utilities', line: 'T776 9220' },
  { key: 'motorVehicleExpenses', label: 'Motor vehicle expenses', line: 'T776 9281' },
  { key: 'otherExpenses', label: 'Other operating expenses', line: 'T776 9270' },
];

const PROPERTY_ADD_ITEMS: readonly AddMenuItem[] = [
  { id: 'HOME', label: 'Home', description: 'Principal residence', icon: 'home' },
  { id: 'COTTAGE', label: 'Cottage', description: 'Vacation or secondary property', icon: 'cabin' },
  { id: 'RENTAL', label: 'Rental', description: 'Income property (T776)', icon: 'apartment' },
  { id: 'LAND', label: 'Land', description: 'Vacant or investment land', icon: 'landscape' },
];

const selectedId = ref<string | null>(null);
const activeTab = ref<'basics' | 'transactions' | 'rental'>('basics');
const defaultProvinceCode = ref<string | undefined>(undefined);

onMounted(async () => {
  void loadNames();
  try {
    const res = await getJson<OfferedProvinces>('/api/v1/projections/provinces');
    defaultProvinceCode.value = res.defaultProvince;
  } catch {
    // Keep empty if backend is offline.
  }
});

watch(planVersion, () => {
  selectedId.value = null;
  activeTab.value = 'basics';
});

const properties = computed<Property[]>(() => currentPlan.value.properties ?? []);
const accounts = computed<Account[]>(() => currentPlan.value.accounts ?? []);
const fhsaAccounts = computed<Account[]>(() =>
  accounts.value.filter((a) => a._type === 'FHSA'),
);
const rrspAccounts = computed<Account[]>(() =>
  accounts.value.filter(
    (a) => a._type === 'RRSP' || a._type === 'SPOUSAL_RRSP' || a._type === 'GROUP_RRSP',
  ),
);
const taxpayers = computed<Taxpayer[]>(() =>
  (currentPlan.value.people ?? []).filter((p): p is Taxpayer => p._type === 'TAXPAYER'),
);

const selectorItems = computed<EntityCardItem[]>(() =>
  properties.value.map((p) => ({
    id: p.id,
    title: p.name || p.id,
    subtitle: `${typeLabel(p.type)}${p.principalResidence ? ' · Principal residence' : ''}`,
    metric: Money.format(p.value),
  })),
);

const selected = computed<Property | null>(() => {
  if (!properties.value.length) return null;
  return properties.value.find((p) => p.id === selectedId.value) ?? properties.value[0] ?? null;
});

const jurisdictionCodes = computed<ProvinceOrState[]>(() => {
  const keys = Object.keys(apiNames.jurisdictions ?? {}) as ProvinceOrState[];
  const current = selected.value?.provinceOrState;
  if (current && !keys.includes(current)) {
    return [current, ...keys];
  }
  return keys;
});

function typeLabel(type: Property['type']): string {
  switch (type) {
    case 'COTTAGE':
      return 'Cottage';
    case 'RENTAL':
      return 'Rental';
    case 'LAND':
      return 'Land';
    case 'HOME':
    default:
      return 'Home';
  }
}

function jurisdictionLabel(code: string): string {
  if (apiNames.jurisdictions?.[code]) {
    return apiNames.jurisdictions[code];
  }
  if (code.startsWith('CA-')) {
    const prov = provinceName(code.slice(3));
    if (prov !== code.slice(3)) return prov;
  }
  return code;
}

function accountLabel(id: string): string {
  return accounts.value.find((a) => a.id === id)?.name || id;
}

const PROVINCIAL_PURCHASE_FEATURES: Record<
  ProvincialPurchase['_type'],
  { readonly singleFamilyResidences: boolean; readonly firstTimePurchasers: boolean }
> = {
  ON: { singleFamilyResidences: true, firstTimePurchasers: true },
};

function resolvedProvinceCode(prop: Property): string | undefined {
  if (prop.provinceOrState) {
    return prop.provinceOrState.startsWith('CA-') ? prop.provinceOrState.slice(3) : undefined;
  }
  const owner = taxpayers.value.find((p) => p.id === prop.ownerId);
  return owner?.residences?.[0]?.province ?? defaultProvinceCode.value ?? prop.purchase?.provincial?._type;
}

function provincialProvinceCode(prop: Property): ProvincialPurchase['_type'] | undefined {
  const code = resolvedProvinceCode(prop);
  if (code && Object.prototype.hasOwnProperty.call(PROVINCIAL_PURCHASE_FEATURES, code)) {
    return code as ProvincialPurchase['_type'];
  }
  return undefined;
}

function provincialPurchaseFeatures(prop: Property) {
  const code = provincialProvinceCode(prop);
  return code ? PROVINCIAL_PURCHASE_FEATURES[code] : undefined;
}

function singleFamilyResidencesOf(prop: Property): number | undefined {
  const prov = prop.purchase?.provincial;
  return prov?._type === 'ON' ? prov.singleFamilyResidences : undefined;
}

function firstTimePurchasersOf(prop: Property): FirstTimePurchaser[] {
  const prov = prop.purchase?.provincial;
  return prov?._type === 'ON' ? (prov.firstTimePurchasers ?? []) : [];
}

function addPropertyOfType(typeId: string): void {
  const type = typeId as NonNullable<Property['type']>;
  const existing = new Set(properties.value.map((p) => p.id));
  let idx = properties.value.length + 1;
  while (existing.has(`property-${idx}`)) idx += 1;
  const label = PROPERTY_ADD_ITEMS.find((item) => item.id === type)?.label ?? 'Property';
  const next: Property = {
    id: `property-${idx}`,
    name: idx === 1 ? label : `${label} ${idx}`,
    type,
    ownerId: taxpayers.value[0]?.id,
    value: 0,
  };
  currentPlan.value = { ...currentPlan.value, properties: [...properties.value, next] };
  selectedId.value = next.id;
}

function updateProperty(id: string, patch: Partial<Property>): void {
  currentPlan.value = {
    ...currentPlan.value,
    properties: properties.value.map((p) => (p.id === id ? { ...p, ...patch } : p)),
  };
}

function removeSelected(): void {
  if (!selected.value) return;
  currentPlan.value = {
    ...currentPlan.value,
    properties: properties.value.filter((p) => p.id !== selected.value!.id),
  };
  selectedId.value = null;
}

function updatePurchase(prop: Property, patch: Partial<PropertyPurchase>): void {
  const next: PropertyPurchase = { ...(prop.purchase ?? {}), ...patch };
  updateProperty(prop.id, { purchase: next });
}

function updateSale(prop: Property, patch: Partial<PropertySale>): void {
  const next: PropertySale = { ...(prop.sale ?? {}), ...patch };
  updateProperty(prop.id, { sale: next });
}

function updateRental(prop: Property, patch: Partial<PropertyRental>): void {
  const next: PropertyRental = { ...(prop.rental ?? {}), ...patch };
  updateProperty(prop.id, { rental: next });
}

function updateBuilding(prop: Property, patch: Partial<PropertyBuilding>): void {
  const base: PropertyBuilding = prop.building ?? {
    capitalCost: 0,
    undepreciatedCapitalCost: 0,
    classNumber: 1,
  };
  updateProperty(prop.id, { building: { ...base, ...patch } });
}

function growthTypeOf(growth: Growth | undefined): string {
  return growth?._type ?? '';
}

function setGrowth(target: 'property' | 'rental', prop: Property, type: string): void {
  let next: Growth | undefined;
  switch (type) {
    case 'INFLATION':
      next = { _type: 'INFLATION' };
      break;
    case 'NONE':
      next = { _type: 'NONE' };
      break;
    case 'WAGES':
      next = { _type: 'WAGES' };
      break;
    case 'SHELTER':
      next = { _type: 'SHELTER' };
      break;
    case 'RATE':
      next = { _type: 'RATE', rate: 0.03 };
      break;
    default:
      next = undefined;
  }
  if (target === 'property') {
    updateProperty(prop.id, { growth: next });
  } else {
    updateRental(prop, { growth: next });
  }
}

function updatePropertyLocation(prop: Property, value: string): void {
  const provinceOrState = (value || undefined) as ProvinceOrState | undefined;
  const nextCode = provincialProvinceCode({ ...prop, provinceOrState });
  const currentProvincial = prop.purchase?.provincial;
  if (currentProvincial && currentProvincial._type !== nextCode) {
    updateProperty(prop.id, {
      provinceOrState,
      purchase: { ...prop.purchase, provincial: undefined },
    });
    return;
  }
  updateProperty(prop.id, { provinceOrState });
}

function updateProvincialPurchase(
  prop: Property,
  patch: Partial<Omit<ProvincialPurchase, '_type'>>,
): void {
  const code = provincialProvinceCode(prop);
  if (!code) return;
  const current = prop.purchase?.provincial;
  const existing = current?._type === 'ON' ? current : undefined;
  const nextFirstTime =
    'firstTimePurchasers' in patch ? patch.firstTimePurchasers : existing?.firstTimePurchasers;
  const nextResidences =
    'singleFamilyResidences' in patch
      ? patch.singleFamilyResidences
      : existing?.singleFamilyResidences;
  const hasAny = (nextFirstTime && nextFirstTime.length > 0) || nextResidences !== undefined;
  updatePurchase(prop, {
    provincial: hasAny
      ? {
          _type: code,
          ...(nextFirstTime && nextFirstTime.length > 0 ? { firstTimePurchasers: nextFirstTime } : {}),
          ...(nextResidences !== undefined ? { singleFamilyResidences: nextResidences } : {}),
        }
      : undefined,
  });
}

function addFirstTimePurchaser(prop: Property): void {
  const list = [...firstTimePurchasersOf(prop), { share: 1, qualifying: true }];
  updateProvincialPurchase(prop, { firstTimePurchasers: list });
}

function updateFirstTimePurchaser(
  prop: Property,
  index: number,
  patch: Partial<FirstTimePurchaser>,
): void {
  const list = [...firstTimePurchasersOf(prop)];
  const row = list[index];
  if (!row) return;
  list[index] = { ...row, ...patch };
  updateProvincialPurchase(prop, { firstTimePurchasers: list });
}

function removeFirstTimePurchaser(prop: Property, index: number): void {
  const list = firstTimePurchasersOf(prop).filter((_, i) => i !== index);
  updateProvincialPurchase(prop, { firstTimePurchasers: list.length > 0 ? list : undefined });
}

function mapEntries(map: Record<string, number> | undefined): Array<[string, number]> {
  return Object.entries(map ?? {});
}

const fhsaWithdrawalItems = computed<AddMenuItem[]>(() => {
  const existing = selected.value?.purchase?.fhsaQualifyingWithdrawals ?? {};
  return fhsaAccounts.value.map((acc) => ({
    id: acc.id,
    label: acc.name || acc.id,
    disabled: acc.id in existing,
  }));
});

const hbpWithdrawalItems = computed<AddMenuItem[]>(() => {
  const existing = selected.value?.purchase?.homeBuyersPlanWithdrawals ?? {};
  return rrspAccounts.value.map((acc) => ({
    id: acc.id,
    label: acc.name || acc.id,
    disabled: acc.id in existing,
  }));
});

function addWithdrawal(
  prop: Property,
  field: 'fhsaQualifyingWithdrawals' | 'homeBuyersPlanWithdrawals',
  accountId: string,
): void {
  if (!accountId) return;
  const map = { ...(prop.purchase?.[field] ?? {}) };
  if (!(accountId in map)) {
    map[accountId] = 0;
  }
  updatePurchase(prop, { [field]: map });
}

function setWithdrawal(
  prop: Property,
  field: 'fhsaQualifyingWithdrawals' | 'homeBuyersPlanWithdrawals',
  accountId: string,
  value: number | null,
): void {
  const map = { ...(prop.purchase?.[field] ?? {}) };
  if (value === null) {
    delete map[accountId];
  } else {
    map[accountId] = value;
  }
  updatePurchase(prop, {
    [field]: Object.keys(map).length > 0 ? map : undefined,
  });
}

function removeWithdrawal(
  prop: Property,
  field: 'fhsaQualifyingWithdrawals' | 'homeBuyersPlanWithdrawals',
  accountId: string,
): void {
  const map = { ...(prop.purchase?.[field] ?? {}) };
  delete map[accountId];
  updatePurchase(prop, {
    [field]: Object.keys(map).length > 0 ? map : undefined,
  });
}
</script>

<template>
  <div class="property-view">
    <PageHeader
      title="Property"
      subtitle="Principal residences, cottages, rental properties, and land"
      guide="property"
    >
      <template #actions>
        <AddMenuButton label="Add property" :items="PROPERTY_ADD_ITEMS" @select="addPropertyOfType" />
      </template>
    </PageHeader>

    <EntitySelector
      v-if="selectorItems.length > 0"
      :items="selectorItems"
      :selected-id="selected?.id ?? null"
      @select="(id) => (selectedId = id)"
    />

    <SectionCard
      v-if="selected"
      :title="selected.name || selected.id"
      :subtitle="`${typeLabel(selected.type)} property`"
      accent="selected"
    >
      <template #actions>
        <button type="button" class="btn-danger" @click="removeSelected">
          <span class="icon icon-sm" aria-hidden="true">delete</span>
          <span>Delete</span>
        </button>
      </template>

      <div class="tabs-bar" role="tablist">
        <button
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'basics' }"
          @click="activeTab = 'basics'"
        >
          Basics
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'transactions' }"
          @click="activeTab = 'transactions'"
        >
          Purchase &amp; sale
        </button>
        <button
          type="button"
          role="tab"
          class="tab-btn"
          :class="{ active: activeTab === 'rental' }"
          @click="activeTab = 'rental'"
        >
          Rental &amp; building (T776)
        </button>
      </div>

      <div v-if="activeTab === 'basics'" class="grid-3">
        <label class="field">
          <span class="field-label">Name</span>
          <input
            type="text"
            class="text-input"
            :value="selected.name ?? ''"
            @input="(e) => updateProperty(selected!.id, { name: (e.target as HTMLInputElement).value })"
          />
        </label>

        <label class="field">
          <span class="field-label">Type</span>
          <select
            class="text-input"
            :value="selected.type ?? 'HOME'"
            @change="(e) => updateProperty(selected!.id, { type: (e.target as HTMLSelectElement).value as Property['type'] })"
          >
            <option value="HOME">Home</option>
            <option value="COTTAGE">Cottage</option>
            <option value="RENTAL">Rental</option>
            <option value="LAND">Land</option>
          </select>
        </label>

        <label class="field">
          <span class="field-label">Owner</span>
          <select
            class="text-input"
            :value="selected.ownerId ?? ''"
            @change="(e) => updateProperty(selected!.id, { ownerId: (e.target as HTMLSelectElement).value || undefined })"
          >
            <option v-for="p in taxpayers" :key="p.id" :value="p.id">
              {{ p.name || p.id }}
            </option>
          </select>
        </label>

        <label class="field">
          <span class="field-label">Co-owner</span>
          <select
            class="text-input"
            :value="selected.coOwnerId ?? ''"
            @change="(e) => updateProperty(selected!.id, { coOwnerId: (e.target as HTMLSelectElement).value || undefined })"
          >
            <option value="">None</option>
            <option v-for="p in taxpayers" :key="p.id" :value="p.id">
              {{ p.name || p.id }}
            </option>
          </select>
        </label>

        <label class="field">
          <span class="field-label">Location (province or state)</span>
          <select
            class="text-input"
            :value="selected.provinceOrState ?? ''"
            @change="(e) => updatePropertyLocation(selected!, (e.target as HTMLSelectElement).value)"
          >
            <option value="">
              Default{{ defaultProvinceCode ? `: ${provinceName(defaultProvinceCode)}` : '' }}
            </option>
            <option v-for="code in jurisdictionCodes" :key="code" :value="code">
              {{ jurisdictionLabel(code) }} ({{ code }})
            </option>
          </select>
        </label>

        <label class="field">
          <span class="field-label">Current value</span>
          <MoneyInput
            :model-value="selected.value"
            placeholder="$0"
            @update:model-value="(v) => updateProperty(selected!.id, { value: v ?? 0 })"
          />
        </label>

        <label class="field">
          <span class="field-label">
            <span>Adjusted cost base (ACB)</span>
            <FormLineBadge label="ITA s. 54" />
          </span>
          <MoneyInput
            :model-value="selected.adjustedCostBase"
            placeholder="Same as value"
            @update:model-value="(v) => updateProperty(selected!.id, { adjustedCostBase: v ?? undefined })"
          />
        </label>

        <label class="field">
          <span class="field-label">Value growth</span>
          <select
            class="text-input"
            :value="growthTypeOf(selected.growth)"
            @change="(e) => setGrowth('property', selected!, (e.target as HTMLSelectElement).value)"
          >
            <option value="">Default (inflation)</option>
            <option value="INFLATION">Inflation</option>
            <option value="SHELTER">Shelter inflation</option>
            <option value="WAGES">Wage growth</option>
            <option value="NONE">None (flat)</option>
            <option value="RATE">Custom annual rate</option>
          </select>
        </label>

        <label v-if="selected.growth?._type === 'RATE'" class="field">
          <span class="field-label">Custom growth rate</span>
          <RateInput
            :model-value="selected.growth.rate"
            placeholder="3"
            @update:model-value="(v) => updateProperty(selected!.id, { growth: { _type: 'RATE', rate: v ?? 0 } })"
          />
        </label>

        <label class="check-field check-aligned">
          <input
            type="checkbox"
            :checked="Boolean(selected.principalResidence)"
            @change="(e) => updateProperty(selected!.id, { principalResidence: (e.target as HTMLInputElement).checked })"
          />
          <span>Principal residence (ITA s. 40(2)(b))</span>
        </label>
      </div>

      <div v-else-if="activeTab === 'transactions'" class="stack">
        <div class="sub-block first">
          <h3 class="sub-heading">Purchase details</h3>
          <div class="grid-3">
            <div class="field">
              <span class="field-label">Acquired</span>
              <PlanDateInput
                compact
                empty-label="Owned at start"
                aria-label="Acquired"
                :model-value="selected.acquired"
                @update:model-value="(v) => updateProperty(selected!.id, { acquired: v ?? undefined })"
              />
            </div>

            <label class="field">
              <span class="field-label">Funded from account</span>
              <select
                class="text-input"
                :value="selected.purchase?.fromAccountId ?? ''"
                @change="(e) => updatePurchase(selected!, { fromAccountId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Default cash-flow account</option>
                <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                  {{ acc.name || acc.id }}
                </option>
              </select>
            </label>

            <label class="field">
              <span class="field-label">Other closing costs</span>
              <MoneyInput
                :model-value="selected.purchase?.otherClosingCosts"
                placeholder="$0"
                @update:model-value="(v) => updatePurchase(selected!, { otherClosingCosts: v ?? undefined })"
              />
            </label>

            <label class="field">
              <span class="field-label">
                <span>Building share of cost</span>
                <FormLineBadge label="ITA s. 68" />
              </span>
              <RateInput
                :model-value="selected.purchase?.buildingShareOfCost"
                placeholder="0"
                @update:model-value="(v) => updatePurchase(selected!, { buildingShareOfCost: v ?? undefined })"
              />
            </label>

            <label v-if="provincialPurchaseFeatures(selected)?.singleFamilyResidences" class="field">
              <span class="field-label">Single-family residences</span>
              <input
                type="number"
                min="0"
                class="text-input tabular-nums"
                :value="singleFamilyResidencesOf(selected) ?? ''"
                placeholder="1"
                @input="(e) => updateProvincialPurchase(selected!, { singleFamilyResidences: parseOptionalInt((e.target as HTMLInputElement).value) })"
              />
            </label>
          </div>

          <div v-if="provincialPurchaseFeatures(selected)?.firstTimePurchasers" class="sub-block-sm">
            <div class="sub-header">
              <h4 class="sub-heading-sm">
                <span>
                  First-time homebuyer refund<template v-if="provincialProvinceCode(selected)">
                    ({{ provinceName(provincialProvinceCode(selected)) }})
                  </template>
                </span>
              </h4>
              <button
                type="button"
                class="btn-secondary btn-sm"
                @click="addFirstTimePurchaser(selected)"
              >
                Add transferee
              </button>
            </div>
            <table v-if="firstTimePurchasersOf(selected).length > 0" class="data-table">
              <thead>
                <tr>
                  <th>Ownership share</th>
                  <th>Qualifies for refund</th>
                  <th class="col-del" />
                </tr>
              </thead>
              <tbody>
                <tr v-for="(ftp, idx) in firstTimePurchasersOf(selected)" :key="idx">
                  <td class="col-rate">
                    <RateInput
                      :model-value="ftp.share"
                      placeholder="100"
                      :aria-label="`Transferee ${idx + 1} ownership share`"
                      @update:model-value="(v) => updateFirstTimePurchaser(selected!, idx, { share: v ?? 0 })"
                    />
                  </td>
                  <td>
                    <label class="check-field">
                      <input
                        type="checkbox"
                        :checked="ftp.qualifying !== false"
                        @change="(e) => updateFirstTimePurchaser(selected!, idx, { qualifying: (e.target as HTMLInputElement).checked })"
                      />
                      <span>Qualifying</span>
                    </label>
                  </td>
                  <td class="col-del">
                    <button
                      type="button"
                      class="del-btn"
                      aria-label="Remove transferee"
                      @click="removeFirstTimePurchaser(selected!, idx)"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="muted-note">No first-time purchaser refund claims entered.</p>
          </div>

          <div
            v-if="selected.type === 'HOME' || mapEntries(selected.purchase?.fhsaQualifyingWithdrawals).length > 0"
            class="sub-block-sm"
          >
            <div class="sub-header">
              <h4 class="sub-heading-sm">
                <span>FHSA qualifying withdrawals</span>
                <FormLineBadge label="T4FHSA 20" />
              </h4>
              <AddMenuButton
                variant="secondary"
                size="sm"
                label="Add withdrawal"
                :items="fhsaWithdrawalItems"
                @select="(accId) => addWithdrawal(selected!, 'fhsaQualifyingWithdrawals', accId)"
              />
            </div>
            <table
              v-if="mapEntries(selected.purchase?.fhsaQualifyingWithdrawals).length > 0"
              class="data-table"
            >
              <thead>
                <tr>
                  <th>FHSA account</th>
                  <th>Withdrawal amount</th>
                  <th class="col-del" />
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="[accId, amt] in mapEntries(selected.purchase?.fhsaQualifyingWithdrawals)"
                  :key="accId"
                >
                  <td>{{ accountLabel(accId) }}</td>
                  <td class="col-money">
                    <MoneyInput
                      :model-value="amt"
                      placeholder="$0"
                      :aria-label="`FHSA qualifying withdrawal for ${accountLabel(accId)}`"
                      @update:model-value="(v) => setWithdrawal(selected!, 'fhsaQualifyingWithdrawals', accId, v)"
                    />
                  </td>
                  <td class="col-del">
                    <button
                      type="button"
                      class="del-btn"
                      aria-label="Remove withdrawal"
                      @click="removeWithdrawal(selected!, 'fhsaQualifyingWithdrawals', accId)"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="muted-note">No FHSA qualifying withdrawals added.</p>
          </div>

          <div
            v-if="selected.type === 'HOME' || mapEntries(selected.purchase?.homeBuyersPlanWithdrawals).length > 0"
            class="sub-block-sm"
          >
            <div class="sub-header">
              <h4 class="sub-heading-sm">
                <span>Home Buyers' Plan (HBP) withdrawals</span>
                <FormLineBadge label="T1036" />
              </h4>
              <AddMenuButton
                variant="secondary"
                size="sm"
                label="Add withdrawal"
                :items="hbpWithdrawalItems"
                @select="(accId) => addWithdrawal(selected!, 'homeBuyersPlanWithdrawals', accId)"
              />
            </div>
            <table
              v-if="mapEntries(selected.purchase?.homeBuyersPlanWithdrawals).length > 0"
              class="data-table"
            >
              <thead>
                <tr>
                  <th>RRSP account</th>
                  <th>Withdrawal amount</th>
                  <th class="col-del" />
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="[accId, amt] in mapEntries(selected.purchase?.homeBuyersPlanWithdrawals)"
                  :key="accId"
                >
                  <td>{{ accountLabel(accId) }}</td>
                  <td class="col-money">
                    <MoneyInput
                      :model-value="amt"
                      placeholder="$0"
                      :aria-label="`Home Buyers' Plan withdrawal for ${accountLabel(accId)}`"
                      @update:model-value="(v) => setWithdrawal(selected!, 'homeBuyersPlanWithdrawals', accId, v)"
                    />
                  </td>
                  <td class="col-del">
                    <button
                      type="button"
                      class="del-btn"
                      aria-label="Remove withdrawal"
                      @click="removeWithdrawal(selected!, 'homeBuyersPlanWithdrawals', accId)"
                    >
                      <span class="icon icon-xs" aria-hidden="true">delete</span>
                    </button>
                  </td>
                </tr>
              </tbody>
            </table>
            <p v-else class="muted-note">No Home Buyers' Plan withdrawals added.</p>
          </div>
        </div>

        <div class="sub-block">
          <h3 class="sub-heading">Sale details</h3>
          <div class="grid-3">
            <div class="field">
              <span class="field-label">Sold</span>
              <PlanDateInput
                compact
                empty-label="Held until death"
                aria-label="Sold"
                :model-value="selected.sold"
                @update:model-value="(v) => updateProperty(selected!.id, { sold: v ?? undefined })"
              />
            </div>

            <label class="field">
              <span class="field-label">Proceeds to account</span>
              <select
                class="text-input"
                :value="selected.sale?.proceedsToAccountId ?? ''"
                @change="(e) => updateSale(selected!, { proceedsToAccountId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Default cash-flow account</option>
                <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                  {{ acc.name || acc.id }}
                </option>
              </select>
            </label>

            <label class="field">
              <span class="field-label">Commission rate</span>
              <RateInput
                :model-value="selected.sale?.commissionRate"
                placeholder="0"
                @update:model-value="(v) => updateSale(selected!, { commissionRate: v ?? undefined })"
              />
            </label>

            <label class="field">
              <span class="field-label">
                <span>Other selling costs</span>
                <FormLineBadge label="S3 col 4" />
              </span>
              <MoneyInput
                :model-value="selected.sale?.otherSellingCosts"
                placeholder="$0"
                @update:model-value="(v) => updateSale(selected!, { otherSellingCosts: v ?? undefined })"
              />
            </label>

            <label class="field">
              <span class="field-label">
                <span>Building share of value</span>
                <FormLineBadge label="ITA s. 68" />
              </span>
              <RateInput
                :model-value="selected.sale?.buildingShareOfValue"
                placeholder="0"
                @update:model-value="(v) => updateSale(selected!, { buildingShareOfValue: v ?? undefined })"
              />
            </label>

            <label class="field">
              <span class="field-label">
                <span>Flipped property life event</span>
                <FormLineBadge label="ITA s. 12(13)" />
              </span>
              <select
                class="text-input"
                :value="selected.sale?.flippedPropertyEvent ?? ''"
                @change="(e) => updateSale(selected!, { flippedPropertyEvent: ((e.target as HTMLSelectElement).value || undefined) as FlippedEvent | undefined })"
              >
                <option value="">None</option>
                <option v-for="ev in FLIPPED_PROPERTY_EVENTS" :key="ev.value" :value="ev.value">
                  {{ ev.label }}
                </option>
              </select>
            </label>
          </div>
        </div>
      </div>

      <div v-else class="stack">
        <div class="sub-block first">
          <h3 class="sub-heading">
            <span>Rental income &amp; timing</span>
            <FormLineBadge label="T776" />
          </h3>
          <div class="grid-3">
            <label class="field">
              <span class="field-label"><span>Gross annual rent</span><FormLineBadge label="T776 8141" /></span>
              <MoneyInput
                :model-value="selected.rental?.grossRents"
                placeholder="$0"
                @update:model-value="(v) => updateRental(selected!, { grossRents: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>Other rental income</span><FormLineBadge label="T776 8230" /></span>
              <MoneyInput
                :model-value="selected.rental?.otherIncome"
                placeholder="$0"
                @update:model-value="(v) => updateRental(selected!, { otherIncome: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label"><span>Income-use share</span><FormLineBadge label="ITA s. 45(1)(b)" /></span>
              <RateInput
                :model-value="selected.rental?.incomeUseShare"
                placeholder="100"
                @update:model-value="(v) => updateRental(selected!, { incomeUseShare: v ?? undefined })"
              />
            </label>
            <label class="field">
              <span class="field-label">Rents paid to account</span>
              <select
                class="text-input"
                :value="selected.rental?.rentsToAccountId ?? ''"
                @change="(e) => updateRental(selected!, { rentsToAccountId: (e.target as HTMLSelectElement).value || undefined })"
              >
                <option value="">Default cash-flow account</option>
                <option v-for="acc in accounts" :key="acc.id" :value="acc.id">
                  {{ acc.name || acc.id }}
                </option>
              </select>
            </label>
            <div class="field">
              <span class="field-label">Rented from</span>
              <PlanDateInput
                compact
                empty-label="Start of plan"
                aria-label="Rented from"
                :model-value="selected.rental?.rentedFrom"
                @update:model-value="(v) => updateRental(selected!, { rentedFrom: v ?? undefined })"
              />
            </div>
            <div class="field">
              <span class="field-label">Rented until</span>
              <PlanDateInput
                compact
                empty-label="Until sold"
                aria-label="Rented until"
                :model-value="selected.rental?.rentedUntil"
                @update:model-value="(v) => updateRental(selected!, { rentedUntil: v ?? undefined })"
              />
            </div>
            <label class="field">
              <span class="field-label">Rent &amp; expense growth</span>
              <select
                class="text-input"
                :value="growthTypeOf(selected.rental?.growth)"
                @change="(e) => setGrowth('rental', selected!, (e.target as HTMLSelectElement).value)"
              >
                <option value="">Default (inflation)</option>
                <option value="INFLATION">Inflation</option>
                <option value="SHELTER">Shelter inflation</option>
                <option value="WAGES">Wage growth</option>
                <option value="NONE">None (flat)</option>
                <option value="RATE">Custom annual rate</option>
              </select>
            </label>
            <label v-if="selected.rental?.growth?._type === 'RATE'" class="field">
              <span class="field-label">Custom rental growth rate</span>
              <RateInput
                :model-value="selected.rental.growth.rate"
                placeholder="3"
                @update:model-value="(v) => updateRental(selected!, { growth: { _type: 'RATE', rate: v ?? 0 } })"
              />
            </label>
            <label class="check-field check-aligned">
              <input
                type="checkbox"
                :checked="Boolean(selected.rental?.changeOfUseElection)"
                @change="(e) => updateRental(selected!, { changeOfUseElection: (e.target as HTMLInputElement).checked })"
              />
              <span>45(2) / 45(3) change-of-use election</span>
            </label>
          </div>
        </div>

        <div class="sub-block">
          <h3 class="sub-heading">Operating expenses (T776)</h3>
          <div class="grid-3">
            <label v-for="ef in RENTAL_EXPENSE_FIELDS" :key="ef.key" class="field">
              <span class="field-label">
                <span>{{ ef.label }}</span>
                <FormLineBadge :label="ef.line" />
              </span>
              <MoneyInput
                :model-value="selected.rental?.[ef.key]"
                placeholder="$0"
                @update:model-value="(v) => updateRental(selected!, { [ef.key]: v ?? undefined })"
              />
            </label>
          </div>
        </div>

        <div class="sub-block">
          <div class="sub-header">
            <h3 class="sub-heading">
              <span>Building &amp; CCA</span>
              <FormLineBadge label="T776 Area A" />
            </h3>
            <button
              v-if="selected.building"
              type="button"
              class="btn-secondary btn-sm"
              @click="updateProperty(selected!.id, { building: undefined })"
            >
              Clear building
            </button>
          </div>
          <div class="grid-3">
            <label class="field">
              <span class="field-label"><span>Building capital cost</span><FormLineBadge label="ITA s. 13(21)" /></span>
              <MoneyInput
                :model-value="selected.building?.capitalCost"
                placeholder="$0"
                @update:model-value="(v) => updateBuilding(selected!, { capitalCost: v ?? 0 })"
              />
            </label>
            <label class="field">
              <span class="field-label">CCA class (Schedule II)</span>
              <select
                class="text-input"
                :value="selected.building?.classNumber ?? 1"
                @change="(e) => updateBuilding(selected!, { classNumber: Number((e.target as HTMLSelectElement).value) })"
              >
                <option :value="1">Class 1</option>
                <option :value="3">Class 3</option>
                <option :value="6">Class 6</option>
              </select>
            </label>
            <label class="field">
              <span class="field-label"><span>Opening UCC</span><FormLineBadge label="T776 Area A col 2" /></span>
              <MoneyInput
                :model-value="selected.building?.undepreciatedCapitalCost"
                placeholder="$0"
                @update:model-value="(v) => updateBuilding(selected!, { undepreciatedCapitalCost: v ?? 0 })"
              />
            </label>
          </div>
        </div>
      </div>

      <AdvancedToggle label="Advanced" summary="Estate rollover election, passes by">
        <div class="grid-2">
          <label class="field">
            <span class="field-label">Estate disposition (passes by)</span>
            <select
              class="text-input"
              :value="selected.passesBy ?? ''"
              @change="(e) => updateProperty(selected!.id, { passesBy: ((e.target as HTMLSelectElement).value || undefined) as Property['passesBy'] })"
            >
              <option value="">Default</option>
              <option value="PRIMARY_WILL">Primary will</option>
              <option value="SECONDARY_WILL">Secondary will</option>
              <option value="OUTSIDE_ESTATE">Outside estate</option>
            </select>
          </label>
          <label class="check-field check-aligned">
            <input
              type="checkbox"
              :checked="Boolean(selected.electOutOfSpousalRollover)"
              @change="(e) => updateProperty(selected!.id, { electOutOfSpousalRollover: (e.target as HTMLInputElement).checked })"
            />
            <span>Elect out of spousal rollover (ITA s. 70(6.2))</span>
          </label>
        </div>
      </AdvancedToggle>
    </SectionCard>

    <SectionCard v-else title="No properties yet" subtitle="Add a home, cottage, rental, or land">
      <AddMenuButton label="Add property" :items="PROPERTY_ADD_ITEMS" @select="addPropertyOfType" />
    </SectionCard>
  </div>
</template>

<style scoped>
.tabs-bar {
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

.tab-btn.active {
  color: var(--color-primary);
  border-bottom-color: var(--color-primary);
}

.stack {
  display: flex;
  flex-direction: column;
}

.sub-block {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--color-border);
}

.sub-block.first {
  margin-top: 0;
  padding-top: 0;
  border-top: none;
}

.sub-block-sm {
  margin-top: 14px;
}

.sub-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}

.sub-heading {
  margin: 0 0 10px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
}

.sub-header .sub-heading {
  margin: 0;
}

.sub-heading-sm {
  margin: 0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
}

.inline-add {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}

.picker-select {
  width: 180px;
  height: 30px;
}

.grid-2 {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.grid-3 {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
}

.check-field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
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
  padding: 8px 6px;
  border-bottom: 1px solid var(--color-border);
  text-align: left;
  vertical-align: middle;
}

.data-table th {
  background: var(--color-surface-subtle);
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface-variant);
}

.col-money {
  width: 150px;
}

.col-rate {
  width: 140px;
}

.col-del {
  width: 36px;
}

.del-btn {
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

.del-btn:hover {
  background: var(--color-error-container);
  color: var(--color-error);
}

.muted-note {
  margin: 0;
  font-size: 13px;
  color: var(--color-muted);
}

.btn-sm {
  height: 30px;
  padding: 0 10px;
  font-size: 12px;
}
</style>
