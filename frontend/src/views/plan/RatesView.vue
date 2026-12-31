<script setup lang="ts">
import { computed } from 'vue';
import PageHeader from '@/components/ui/PageHeader.vue';
import SectionCard from '@/components/ui/SectionCard.vue';
import RateInput from '@/components/ui/RateInput.vue';
import FormLineBadge from '@/components/ui/FormLineBadge.vue';
import { currentPlan } from '@/stores/planStore';
import type { components } from '@/api/schema';

type Assumptions = components['schemas']['Assumptions'];

function ensureAssumptions(): Assumptions {
  if (!currentPlan.value.assumptions) {
    currentPlan.value = {
      ...currentPlan.value,
      assumptions: { inflationRate: 0.021 },
    };
  }
  return currentPlan.value.assumptions!;
}

function updateRate<K extends keyof Assumptions>(key: K, value: number | null): void {
  const next: Assumptions = { ...ensureAssumptions() };
  if (value === null) {
    if (key === 'inflationRate') {
      next.inflationRate = 0;
    } else {
      delete next[key];
    }
  } else {
    next[key] = value;
  }
  currentPlan.value = { ...currentPlan.value, assumptions: next };
}

const assumptions = computed(() => currentPlan.value.assumptions ?? { inflationRate: 0.021 });
</script>

<template>
  <div class="rates-view">
    <PageHeader
      title="Rates"
      subtitle="Annual growth, indexing, and investment return rates"
      guide="assumptions"
    >
      <template #actions>
        <span v-if="currentPlan.startDate" class="plan-start-pill tabular-nums">
          Plan start: {{ currentPlan.startDate }}
        </span>
      </template>
    </PageHeader>

    <div class="cards-stack">
      <SectionCard
        title="Growth rates"
        subtitle="Yearly rates applied to expenses, income, and tax brackets"
        guide="assumptions"
      >
        <div class="grid-4">
          <label class="field">
            <span class="field-label">
              <span>Inflation</span>
              <span class="required-pill">Required</span>
              <FormLineBadge operation="projections" path="assumptions.inflationRate" />
            </span>
            <RateInput
              id="assumptions-inflationRate"
              :model-value="assumptions.inflationRate"
              placeholder="2.1"
              @update:model-value="(v) => updateRate('inflationRate', v)"
            />
            <span class="field-hint">Baseline CPI for plan defaults</span>
          </label>

          <label class="field">
            <span class="field-label">
              <span>Wage growth</span>
              <FormLineBadge operation="projections" path="assumptions.wageGrowthRate" />
            </span>
            <RateInput
              id="assumptions-wageGrowthRate"
              :model-value="assumptions.wageGrowthRate"
              placeholder="Inflation + 1%"
              @update:model-value="(v) => updateRate('wageGrowthRate', v)"
            />
            <span class="field-hint">Employment &amp; T2125 income</span>
          </label>

          <label class="field">
            <span class="field-label">
              <span>Shelter costs</span>
              <FormLineBadge operation="projections" path="assumptions.shelterRate" />
            </span>
            <RateInput
              id="assumptions-shelterRate"
              :model-value="assumptions.shelterRate"
              placeholder="Inflation"
              @update:model-value="(v) => updateRate('shelterRate', v)"
            />
            <span class="field-hint">Property tax, utilities &amp; rent</span>
          </label>

          <label class="field">
            <span class="field-label">
              <span>Government indexing</span>
              <FormLineBadge operation="projections" path="assumptions.indexationRate" />
            </span>
            <RateInput
              id="assumptions-indexationRate"
              :model-value="assumptions.indexationRate"
              placeholder="Inflation"
              @update:model-value="(v) => updateRate('indexationRate', v)"
            />
            <span class="field-hint">Tax brackets, CPP &amp; OAS</span>
          </label>
        </div>
      </SectionCard>

      <SectionCard
        title="Returns"
        subtitle="Yearly, nominal and net of fees"
        guide="assumptions"
      >
        <div class="grid-4">
          <label class="field">
            <span class="field-label">
              <span>Chequing</span>
              <FormLineBadge operation="projections" path="assumptions.chequingReturnRate" />
            </span>
            <RateInput
              id="assumptions-chequingReturnRate"
              :model-value="assumptions.chequingReturnRate"
              placeholder="0"
              @update:model-value="(v) => updateRate('chequingReturnRate', v)"
            />
            <span class="field-hint">Operating &amp; cash accounts</span>
          </label>

          <label class="field">
            <span class="field-label">
              <span>Savings</span>
              <FormLineBadge operation="projections" path="assumptions.savingsReturnRate" />
            </span>
            <RateInput
              id="assumptions-savingsReturnRate"
              :model-value="assumptions.savingsReturnRate"
              placeholder="0"
              @update:model-value="(v) => updateRate('savingsReturnRate', v)"
            />
            <span class="field-hint">High-interest cash &amp; GICs</span>
          </label>

          <label class="field">
            <span class="field-label">
              <span>Investments</span>
              <FormLineBadge operation="projections" path="assumptions.annualReturnRate" />
            </span>
            <RateInput
              id="assumptions-annualReturnRate"
              :model-value="assumptions.annualReturnRate"
              placeholder="Per account"
              @update:model-value="(v) => updateRate('annualReturnRate', v)"
            />
            <span class="field-hint">Blank uses each account's rate</span>
          </label>

          <label class="field">
            <span class="field-label">
              <span>Prime rate</span>
              <FormLineBadge operation="projections" path="assumptions.primeRate" />
            </span>
            <RateInput
              id="assumptions-primeRate"
              :model-value="assumptions.primeRate"
              placeholder="None"
              @update:model-value="(v) => updateRate('primeRate', v)"
            />
            <span class="field-hint">Benchmark for variable debts</span>
          </label>
        </div>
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

.plan-start-pill {
  display: inline-flex;
  align-items: center;
  padding: 5px 10px;
  border-radius: var(--radius-full);
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  color: var(--color-on-surface-variant);
  font-size: 12px;
}

.grid-4 {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field-label {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--color-on-surface);
}

.required-pill {
  padding: 1px 6px;
  border-radius: var(--radius-full);
  background: var(--color-primary-container);
  color: var(--color-on-primary-container);
  font-size: 11px;
  font-weight: 500;
}

.field-hint {
  font-size: 12px;
  color: var(--color-muted);
}
</style>
