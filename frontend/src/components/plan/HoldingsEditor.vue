<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AddMenuButton, { type AddMenuItem } from '@/components/ui/AddMenuButton.vue';
import AdvancedToggle from '@/components/ui/AdvancedToggle.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import MoneyInput from '@/components/ui/MoneyInput.vue';
import RateInput from '@/components/ui/RateInput.vue';
import { Count, Money, Rate } from '@/lib/format';
import {
  HOLDING_ADD_ITEMS,
  INVESTMENT_TYPES,
  SUMMARY_INVESTMENT_TYPES,
  YIELD_FIELDS,
  applyHoldingType,
  createHolding,
  holdingsModeOf,
  isCashHolding,
  listedHoldingsOf,
  sortedListedHoldings,
  summaryHoldingsOf,
  type AccountBreakdown,
  type Holdings,
  type Investment,
  type InvestmentType,
  type ListedHoldings,
  type SummaryHoldings,
  type TargetWeightsTrading,
  type Trading,
  type Yields,
} from '@/lib/holdings';

const props = withDefaults(
  defineProps<{
    holdings: Holdings | undefined;
    breakdown?: AccountBreakdown;
    taxable?: boolean;
    allowSpousalRollover?: boolean;
    entityKey?: string;
  }>(),
  {
    breakdown: undefined,
    taxable: false,
    allowSpousalRollover: false,
    entityKey: '',
  },
);

const emit = defineEmits<{
  'update:holdings': [value: Holdings];
}>();

const expandedHoldingId = ref<string | null>(null);

watch(
  () => props.entityKey,
  () => {
    expandedHoldingId.value = null;
  },
);

const mode = computed<'SUMMARY' | 'LISTED'>(() => holdingsModeOf(props.holdings));
const summary = computed<SummaryHoldings | null>(() => summaryHoldingsOf(props.holdings));
const listed = computed<ListedHoldings | null>(() => listedHoldingsOf(props.holdings));
const listedInvestments = computed<Investment[]>(() => listed.value?.investments ?? []);
const sortedInvestments = computed<Investment[]>(() =>
  sortedListedHoldings(listed.value?.investments),
);

const targetWeightAddItems = computed<AddMenuItem[]>(() => {
  const used = new Set(
    listed.value?.trading?._type === 'TARGET_WEIGHTS'
      ? (listed.value.trading.weights ?? []).map((w) => w.investmentId)
      : [],
  );
  return listedInvestments.value.map((inv) => ({
    id: inv.id,
    label: inv.name || inv.id,
    disabled: used.has(inv.id),
  }));
});

function setMode(nextMode: 'SUMMARY' | 'LISTED'): void {
  if (mode.value === nextMode) return;
  if (nextMode === 'SUMMARY') {
    emit('update:holdings', { _type: 'SUMMARY', balance: 0 } satisfies SummaryHoldings);
    expandedHoldingId.value = null;
  } else {
    emit('update:holdings', { _type: 'LISTED', investments: [] } satisfies ListedHoldings);
  }
}

function updateSummary(patch: Partial<SummaryHoldings>): void {
  const existing = summary.value ?? { _type: 'SUMMARY' as const };
  emit('update:holdings', {
    ...existing,
    ...patch,
    _type: 'SUMMARY',
  } satisfies SummaryHoldings);
}

function updateSummaryYield(key: keyof Yields, value: number | null): void {
  const existing = summary.value ?? { _type: 'SUMMARY' as const };
  updateSummary({
    yields: {
      ...(existing.yields ?? {}),
      [key]: value ?? undefined,
    },
  });
}

function updateListed(patch: Partial<ListedHoldings>): void {
  const existing = listed.value ?? { _type: 'LISTED' as const, investments: [] };
  emit('update:holdings', {
    ...existing,
    ...patch,
    _type: 'LISTED',
  } satisfies ListedHoldings);
}

function onAddHolding(kind: string): void {
  const next = createHolding(listedInvestments.value, kind === 'CASH' ? 'CASH' : undefined);
  updateListed({ investments: [...listedInvestments.value, next] });
  expandedHoldingId.value = next.id;
}

function updateHolding(holdingId: string, patch: Partial<Investment>): void {
  updateListed({
    investments: listedInvestments.value.map((h) => (h.id === holdingId ? { ...h, ...patch } : h)),
  });
}

function updateHoldingType(holdingId: string, raw: string): void {
  const nextType = (raw || undefined) as InvestmentType | undefined;
  updateListed({
    investments: listedInvestments.value.map((h) =>
      h.id === holdingId ? applyHoldingType(h, nextType) : h,
    ),
  });
}

function updateHoldingYield(holdingId: string, key: keyof Yields, value: number | null): void {
  updateListed({
    investments: listedInvestments.value.map((h) =>
      h.id === holdingId
        ? {
            ...h,
            yields: {
              ...(h.yields ?? {}),
              [key]: value ?? undefined,
            },
          }
        : h,
    ),
  });
}

function removeHolding(holdingId: string): void {
  const current = listed.value;
  if (!current) return;
  const nextInvestments = (current.investments ?? []).filter((h) => h.id !== holdingId);
  const patch: Partial<ListedHoldings> = { investments: nextInvestments };
  if (current.trading?._type === 'TARGET_WEIGHTS' && current.trading.weights) {
    patch.trading = {
      ...current.trading,
      weights: current.trading.weights.filter((w) => w.investmentId !== holdingId),
    };
  }
  updateListed(patch);
  if (expandedHoldingId.value === holdingId) {
    expandedHoldingId.value = null;
  }
}

function setTradingType(type: string): void {
  if (!type) {
    updateListed({ trading: undefined });
    return;
  }
  let next: Trading;
  switch (type) {
    case 'BY_VALUE':
      next = { _type: 'BY_VALUE' };
      break;
    case 'LEAST_GAIN_FIRST':
      next = { _type: 'LEAST_GAIN_FIRST' };
      break;
    case 'MOST_GAIN_FIRST':
      next = { _type: 'MOST_GAIN_FIRST' };
      break;
    case 'TARGET_WEIGHTS': {
      const existing = listed.value?.trading;
      next =
        existing?._type === 'TARGET_WEIGHTS'
          ? existing
          : { _type: 'TARGET_WEIGHTS', rebalance: 'YEARLY', weights: [] };
      break;
    }
    default:
      return;
  }
  updateListed({ trading: next });
}

function updateTargetWeights(patch: Partial<TargetWeightsTrading>): void {
  const existing = listed.value?.trading;
  const base: TargetWeightsTrading =
    existing?._type === 'TARGET_WEIGHTS'
      ? existing
      : { _type: 'TARGET_WEIGHTS', rebalance: 'YEARLY', weights: [] };
  updateListed({ trading: { ...base, ...patch, _type: 'TARGET_WEIGHTS' } });
}

function addTargetWeight(investmentId: string): void {
  if (!investmentId) return;
  const existing =
    listed.value?.trading?._type === 'TARGET_WEIGHTS' ? (listed.value.trading.weights ?? []) : [];
  updateTargetWeights({ weights: [...existing, { investmentId, share: 0 }] });
}

function updateTargetWeightRow(
  index: number,
  patch: Partial<{ investmentId: string; share: number }>,
): void {
  const existing =
    listed.value?.trading?._type === 'TARGET_WEIGHTS'
      ? [...(listed.value.trading.weights ?? [])]
      : [];
  const row = existing[index];
  if (!row) return;
  existing[index] = { ...row, ...patch };
  updateTargetWeights({ weights: existing });
}

function removeTargetWeightRow(index: number): void {
  const existing =
    listed.value?.trading?._type === 'TARGET_WEIGHTS' ? (listed.value.trading.weights ?? []) : [];
  updateTargetWeights({ weights: existing.filter((_, i) => i !== index) });
}
</script>

<template>
  <div class="holdings-editor">
    <div class="mode-row">
      <span class="field-label">Holdings mode</span>
      <div class="segmented" role="group" aria-label="Holdings mode">
        <button
          type="button"
          class="seg-btn"
          :class="{ active: mode === 'SUMMARY' }"
          :aria-pressed="mode === 'SUMMARY'"
          @click="setMode('SUMMARY')"
        >
          Summary
        </button>
        <button
          type="button"
          class="seg-btn"
          :class="{ active: mode === 'LISTED' }"
          :aria-pressed="mode === 'LISTED'"
          @click="setMode('LISTED')"
        >
          Listed holdings ({{ Count.format(listedInvestments.length) }})
        </button>
      </div>
    </div>

    <template v-if="mode === 'SUMMARY'">
      <p v-if="breakdown" class="muted-note tabular-nums breakdown-line">
        Total: {{ Money.format(breakdown.total) }}
        <template v-if="breakdown.hasCash">
          · Cash (CAD): {{ Money.format(breakdown.cash) }}
          ({{ Rate.format(breakdown.cashShare, 1) }})
          · Investments: {{ Money.format(breakdown.invested) }}
        </template>
      </p>

      <div class="grid-3">
        <label class="field">
          <span class="field-label">Cash balance (CAD)</span>
          <MoneyInput
            :model-value="summary?.cashBalance"
            placeholder="$0"
            @update:model-value="(v) => updateSummary({ cashBalance: v ?? undefined })"
          />
        </label>
        <label class="field">
          <span class="field-label">Cash interest rate</span>
          <RateInput
            :model-value="summary?.cashReturnRate"
            placeholder="0"
            @update:model-value="(v) => updateSummary({ cashReturnRate: v ?? undefined })"
          />
        </label>
        <label class="field">
          <span class="field-label">Invested market value</span>
          <MoneyInput
            :model-value="summary?.balance"
            placeholder="$0"
            @update:model-value="(v) => updateSummary({ balance: v ?? 0 })"
          />
        </label>
        <label v-if="taxable" class="field">
          <span class="field-label">
            <span>Adjusted cost base</span>
            <FormLineBadge label="ITA s. 54" />
          </span>
          <MoneyInput
            :model-value="summary?.adjustedCostBase"
            placeholder="Same as invested value"
            @update:model-value="(v) => updateSummary({ adjustedCostBase: v ?? undefined })"
          />
        </label>
        <label class="field">
          <span class="field-label">Annual return rate</span>
          <RateInput
            :model-value="summary?.annualReturnRate"
            placeholder="Plan default"
            @update:model-value="(v) => updateSummary({ annualReturnRate: v ?? undefined })"
          />
        </label>
        <label class="field">
          <span class="field-label">Investment type</span>
          <select
            class="text-input"
            :value="summary?.investmentType ?? ''"
            @change="
              (e) =>
                updateSummary({
                  investmentType: ((e.target as HTMLSelectElement).value || undefined) as
                    | InvestmentType
                    | undefined,
                })
            "
          >
            <option value="">Unspecified</option>
            <option v-for="t in SUMMARY_INVESTMENT_TYPES" :key="t.value" :value="t.value">
              {{ t.label }}
            </option>
          </select>
        </label>
      </div>

      <div v-if="taxable" class="sub-block">
        <h3 class="sub-heading">Annual distribution yields</h3>
        <div class="grid-3">
          <label v-for="yf in YIELD_FIELDS" :key="yf.key" class="field">
            <span class="field-label">
              <span>{{ yf.label }}</span>
              <FormLineBadge v-if="yf.badge" :label="yf.badge" />
            </span>
            <RateInput
              :model-value="summary?.yields?.[yf.key]"
              placeholder="0"
              @update:model-value="(v) => updateSummaryYield(yf.key, v)"
            />
          </label>
        </div>
      </div>

      <AdvancedToggle
        v-if="taxable && allowSpousalRollover"
        label="Advanced"
        summary="Spousal rollover election share"
      >
        <div class="grid-2">
          <label class="field">
            <span class="field-label">
              <span>Elected out of spousal rollover share</span>
              <FormLineBadge label="ITA s. 70(6.2)" />
            </span>
            <RateInput
              :model-value="summary?.electedOutOfSpousalRolloverShare"
              placeholder="0"
              @update:model-value="
                (v) => updateSummary({ electedOutOfSpousalRolloverShare: v ?? undefined })
              "
            />
          </label>
        </div>
      </AdvancedToggle>
    </template>

    <template v-else>
      <div class="sub-header">
        <h3 class="sub-heading">
          Listed holdings ({{ Count.format(listedInvestments.length) }})
        </h3>
        <AddMenuButton
          size="sm"
          variant="secondary"
          label="Add holding"
          :items="HOLDING_ADD_ITEMS"
          @select="onAddHolding"
        />
      </div>

      <p
        v-if="listedInvestments.length > 0 && breakdown"
        class="muted-note tabular-nums breakdown-line"
      >
        Total: {{ Money.format(breakdown.total) }} · Cash (CAD):
        {{ Money.format(breakdown.cash) }} ({{ Rate.format(breakdown.cashShare, 1) }}) ·
        Investments: {{ Money.format(breakdown.invested) }}
      </p>

      <table v-if="listedInvestments.length > 0" class="data-table">
        <thead>
          <tr>
            <th>Name / ID</th>
            <th>Security</th>
            <th>Market value</th>
            <th v-if="taxable">ACB</th>
            <th>Return</th>
            <th class="col-actions" />
          </tr>
        </thead>
        <tbody>
          <template v-for="inv in sortedInvestments" :key="inv.id">
            <tr>
              <td>
                <input
                  type="text"
                  class="text-input"
                  :value="inv.name ?? ''"
                  :placeholder="inv.id"
                  aria-label="Holding name"
                  @input="
                    (e) =>
                      updateHolding(inv.id, { name: (e.target as HTMLInputElement).value })
                  "
                />
              </td>
              <td>
                <span v-if="isCashHolding(inv)" class="muted-note">CAD</span>
                <input
                  v-else
                  type="text"
                  class="text-input"
                  :value="inv.security ?? ''"
                  placeholder="Ticker"
                  aria-label="Security ticker"
                  @input="
                    (e) =>
                      updateHolding(inv.id, {
                        security: (e.target as HTMLInputElement).value || undefined,
                      })
                  "
                />
              </td>
              <td class="col-money">
                <MoneyInput
                  :model-value="inv.balance"
                  placeholder="$0"
                  aria-label="Market value"
                  @update:model-value="(v) => updateHolding(inv.id, { balance: v ?? 0 })"
                />
              </td>
              <td v-if="taxable" class="col-money">
                <span v-if="isCashHolding(inv)" class="muted-note">—</span>
                <MoneyInput
                  v-else
                  :model-value="inv.adjustedCostBase"
                  placeholder="= value"
                  aria-label="Adjusted cost base"
                  @update:model-value="
                    (v) => updateHolding(inv.id, { adjustedCostBase: v ?? undefined })
                  "
                />
              </td>
              <td class="col-rate">
                <RateInput
                  :model-value="inv.annualReturnRate"
                  :placeholder="isCashHolding(inv) ? '0%' : 'Acct'"
                  :aria-label="isCashHolding(inv) ? 'Interest rate' : 'Annual return rate'"
                  @update:model-value="
                    (v) => updateHolding(inv.id, { annualReturnRate: v ?? undefined })
                  "
                />
              </td>
              <td class="col-actions">
                <button
                  type="button"
                  class="icon-btn"
                  :aria-expanded="expandedHoldingId === inv.id"
                  :aria-label="
                    expandedHoldingId === inv.id
                      ? 'Collapse holding details'
                      : 'Edit holding details'
                  "
                  :title="
                    expandedHoldingId === inv.id ? 'Collapse details' : 'Edit yields & details'
                  "
                  @click="expandedHoldingId = expandedHoldingId === inv.id ? null : inv.id"
                >
                  <span class="icon icon-xs" aria-hidden="true">
                    {{ expandedHoldingId === inv.id ? 'expand_less' : 'tune' }}
                  </span>
                </button>
                <button
                  type="button"
                  class="del-btn"
                  aria-label="Remove holding"
                  @click="removeHolding(inv.id)"
                >
                  <span class="icon icon-xs" aria-hidden="true">delete</span>
                </button>
              </td>
            </tr>
            <tr v-if="expandedHoldingId === inv.id" class="detail-row">
              <td :colspan="taxable ? 6 : 5">
                <div class="holding-detail">
                  <div class="grid-3">
                    <label class="field">
                      <span class="field-label">Holding ID</span>
                      <input type="text" class="text-input" :value="inv.id" disabled />
                    </label>
                    <label class="field">
                      <span class="field-label">Investment type</span>
                      <select
                        class="text-input"
                        :value="inv.type ?? ''"
                        @change="
                          (e) =>
                            updateHoldingType(inv.id, (e.target as HTMLSelectElement).value)
                        "
                      >
                        <option value="">Share (default)</option>
                        <option v-for="t in INVESTMENT_TYPES" :key="t.value" :value="t.value">
                          {{ t.label }}
                        </option>
                      </select>
                    </label>
                  </div>

                  <template v-if="taxable && !isCashHolding(inv)">
                    <div class="sub-heading-sm">Yields</div>
                    <div class="grid-3">
                      <label v-for="yf in YIELD_FIELDS" :key="yf.key" class="field">
                        <span class="field-label">
                          <span>{{ yf.label }}</span>
                          <FormLineBadge v-if="yf.badge" :label="yf.badge" />
                        </span>
                        <RateInput
                          :model-value="inv.yields?.[yf.key]"
                          placeholder="0"
                          @update:model-value="(v) => updateHoldingYield(inv.id, yf.key, v)"
                        />
                      </label>
                    </div>

                    <AdvancedToggle
                      label="Advanced"
                      :summary="
                        allowSpousalRollover
                          ? 'Stop-loss history, s. 112(3), spousal rollover election'
                          : 'Stop-loss history, s. 112(3)'
                      "
                    >
                      <div class="grid-3">
                        <label class="field">
                          <span class="field-label">Owned since</span>
                          <input
                            type="date"
                            class="text-input tabular-nums"
                            :value="inv.ownedSince ?? ''"
                            @input="
                              (e) =>
                                updateHolding(inv.id, {
                                  ownedSince: (e.target as HTMLInputElement).value || undefined,
                                })
                            "
                          />
                        </label>
                        <label class="field">
                          <span class="field-label">Taxable dividends before</span>
                          <MoneyInput
                            :model-value="inv.taxableDividendsReceivedBefore"
                            placeholder="$0"
                            @update:model-value="
                              (v) =>
                                updateHolding(inv.id, {
                                  taxableDividendsReceivedBefore: v ?? undefined,
                                })
                            "
                          />
                        </label>
                        <label class="field">
                          <span class="field-label">Capital dividends before</span>
                          <MoneyInput
                            :model-value="inv.capitalDividendsReceivedBefore"
                            placeholder="$0"
                            @update:model-value="
                              (v) =>
                                updateHolding(inv.id, {
                                  capitalDividendsReceivedBefore: v ?? undefined,
                                })
                            "
                          />
                        </label>
                        <label v-if="allowSpousalRollover" class="field">
                          <span class="field-label">Elected out of rollover share</span>
                          <RateInput
                            :model-value="inv.electedOutOfSpousalRolloverShare"
                            placeholder="0"
                            @update:model-value="
                              (v) =>
                                updateHolding(inv.id, {
                                  electedOutOfSpousalRolloverShare: v ?? undefined,
                                })
                            "
                          />
                        </label>
                        <label class="check-field check-aligned">
                          <input
                            type="checkbox"
                            :checked="Boolean(inv.moreThanFivePercentOfAClassOwned)"
                            @change="
                              (e) =>
                                updateHolding(inv.id, {
                                  moreThanFivePercentOfAClassOwned: (e.target as HTMLInputElement)
                                    .checked,
                                })
                            "
                          />
                          <span>Over 5% of class owned (s. 112(3.01))</span>
                        </label>
                      </div>
                    </AdvancedToggle>
                  </template>
                </div>
              </td>
            </tr>
          </template>
        </tbody>
      </table>
      <p v-else class="muted-note">No listed holdings added yet.</p>

      <div class="sub-block">
        <h3 class="sub-heading">Trading &amp; rebalancing</h3>
        <div class="grid-2">
          <label class="field">
            <span class="field-label">Trading rule</span>
            <select
              class="text-input"
              :value="listed?.trading?._type ?? ''"
              @change="(e) => setTradingType((e.target as HTMLSelectElement).value)"
            >
              <option value="">Default (by value)</option>
              <option value="BY_VALUE">By value</option>
              <option value="LEAST_GAIN_FIRST">Least gain first</option>
              <option value="MOST_GAIN_FIRST">Most gain first</option>
              <option value="TARGET_WEIGHTS">Target weights</option>
            </select>
          </label>

          <label v-if="listed?.trading?._type === 'TARGET_WEIGHTS'" class="field">
            <span class="field-label">Rebalance schedule</span>
            <select
              class="text-input"
              :value="listed.trading.rebalance ?? 'NONE'"
              @change="
                (e) =>
                  updateTargetWeights({
                    rebalance: (e.target as HTMLSelectElement)
                      .value as TargetWeightsTrading['rebalance'],
                  })
              "
            >
              <option value="NONE">Cash flows only</option>
              <option value="YEARLY">Yearly (December 31)</option>
            </select>
          </label>
        </div>

        <div v-if="listed?.trading?._type === 'TARGET_WEIGHTS'" class="sub-block-sm">
          <div class="sub-header">
            <span class="field-label">Target weights</span>
            <AddMenuButton
              size="sm"
              variant="secondary"
              label="Add weight"
              :items="targetWeightAddItems"
              @select="addTargetWeight"
            />
          </div>
          <table v-if="(listed.trading.weights?.length ?? 0) > 0" class="data-table">
            <thead>
              <tr>
                <th>Holding</th>
                <th>Target share</th>
                <th class="col-del" />
              </tr>
            </thead>
            <tbody>
              <tr v-for="(w, wIdx) in listed.trading.weights ?? []" :key="wIdx">
                <td>
                  <select
                    class="text-input"
                    :value="w.investmentId"
                    aria-label="Target weight holding"
                    @change="
                      (e) =>
                        updateTargetWeightRow(wIdx, {
                          investmentId: (e.target as HTMLSelectElement).value,
                        })
                    "
                  >
                    <option v-for="inv in listedInvestments" :key="inv.id" :value="inv.id">
                      {{ inv.name || inv.id }}
                    </option>
                  </select>
                </td>
                <td class="col-rate">
                  <RateInput
                    :model-value="w.share"
                    placeholder="0"
                    aria-label="Target share"
                    @update:model-value="(v) => updateTargetWeightRow(wIdx, { share: v ?? 0 })"
                  />
                </td>
                <td class="col-del">
                  <button
                    type="button"
                    class="del-btn"
                    aria-label="Remove weight"
                    @click="removeTargetWeightRow(wIdx)"
                  >
                    <span class="icon icon-xs" aria-hidden="true">delete</span>
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
          <p v-else class="muted-note">No target weights configured.</p>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.holdings-editor {
  display: flex;
  flex-direction: column;
}

.mode-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}

.segmented {
  display: inline-flex;
  border: 1px solid var(--color-border);
  border-radius: 6px;
  overflow: hidden;
}

.seg-btn {
  height: 32px;
  padding: 0 12px;
  border: none;
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
}

.seg-btn.active {
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
}

.breakdown-line {
  margin-bottom: 12px;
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

.sub-block {
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--color-border);
}

.sub-block-sm {
  margin-top: 12px;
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
  margin: 12px 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--color-on-surface-variant);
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

.detail-row td {
  background: var(--color-surface);
  padding: 12px;
}

.holding-detail {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.col-money {
  width: 132px;
}

.col-rate {
  width: 112px;
}

.col-del {
  width: 36px;
}

.col-actions {
  width: 68px;
  white-space: nowrap;
}

.icon-btn,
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

.icon-btn:hover {
  background: var(--color-primary-container);
  color: var(--color-primary);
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
</style>
