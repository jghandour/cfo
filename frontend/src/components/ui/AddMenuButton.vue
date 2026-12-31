<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';

export interface AddMenuItem {
  id: string;
  label: string;
  description?: string;
  group?: string;
  icon?: string;
  disabled?: boolean;
}

const props = withDefaults(
  defineProps<{
    label: string;
    items: readonly AddMenuItem[];
    variant?: 'primary' | 'secondary';
    size?: 'md' | 'sm';
    disabled?: boolean;
  }>(),
  {
    variant: 'primary',
    size: 'md',
    disabled: false,
  },
);

const emit = defineEmits<{
  select: [id: string];
}>();

const open = ref(false);
const rootRef = ref<HTMLElement | null>(null);

const isDisabled = computed(
  () => props.disabled || props.items.length === 0 || props.items.every((item) => item.disabled),
);

interface ItemGroup {
  title: string | null;
  items: AddMenuItem[];
}

const groups = computed<ItemGroup[]>(() => {
  const map = new Map<string, AddMenuItem[]>();
  for (const item of props.items) {
    const key = item.group ?? '';
    const bucket = map.get(key) ?? [];
    bucket.push(item);
    map.set(key, bucket);
  }
  return [...map.entries()].map(([title, items]) => ({
    title: title || null,
    items,
  }));
});

function toggle(): void {
  if (isDisabled.value) return;
  if (props.items.length === 1 && !props.items[0]?.disabled) {
    emit('select', props.items[0]!.id);
    return;
  }
  open.value = !open.value;
}

function choose(item: AddMenuItem): void {
  if (item.disabled) return;
  open.value = false;
  emit('select', item.id);
}

function onOutsideClick(event: MouseEvent): void {
  if (open.value && rootRef.value && !rootRef.value.contains(event.target as Node)) {
    open.value = false;
  }
}

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && open.value) {
    event.preventDefault();
    open.value = false;
  }
}

onMounted(() => {
  document.addEventListener('click', onOutsideClick);
  document.addEventListener('keydown', onKeydown);
});

onUnmounted(() => {
  document.removeEventListener('click', onOutsideClick);
  document.removeEventListener('keydown', onKeydown);
});
</script>

<template>
  <div ref="rootRef" class="add-menu-wrap">
    <button
      type="button"
      class="add-menu-btn"
      :class="[`variant-${variant}`, `size-${size}`]"
      :disabled="isDisabled"
      :aria-haspopup="items.length > 1 ? 'menu' : undefined"
      :aria-expanded="items.length > 1 ? open : undefined"
      @click="toggle"
    >
      <span class="icon icon-sm" aria-hidden="true">add</span>
      <span>{{ label }}</span>
      <span v-if="items.length > 1" class="icon icon-sm chevron" aria-hidden="true">
        {{ open ? 'expand_less' : 'expand_more' }}
      </span>
    </button>

    <div v-if="open && items.length > 1" class="add-menu-dropdown" role="menu">
      <div v-for="(grp, gIdx) in groups" :key="grp.title ?? gIdx" class="add-menu-group">
        <div v-if="grp.title" class="add-menu-group-title">{{ grp.title }}</div>
        <button
          v-for="item in grp.items"
          :key="item.id"
          type="button"
          role="menuitem"
          class="add-menu-item"
          :disabled="item.disabled"
          @click="choose(item)"
        >
          <span v-if="item.icon" class="icon icon-sm item-icon" aria-hidden="true">{{ item.icon }}</span>
          <span class="item-copy">
            <span class="item-label">{{ item.label }}</span>
            <span v-if="item.description" class="item-desc">{{ item.description }}</span>
          </span>
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.add-menu-wrap {
  position: relative;
  display: inline-flex;
}

.add-menu-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border-radius: 6px;
  font-family: var(--font-body);
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
}

.add-menu-btn.size-md {
  height: 34px;
  padding: 0 12px;
  font-size: 13px;
}

.add-menu-btn.size-sm {
  height: 30px;
  padding: 0 10px;
  font-size: 12px;
}

.add-menu-btn.variant-primary {
  border: 1px solid var(--color-primary);
  background: var(--color-primary);
  color: var(--color-on-primary);
}

.add-menu-btn.variant-secondary {
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface);
}

.add-menu-btn.variant-primary:hover:not(:disabled) {
  opacity: 0.92;
}

.add-menu-btn.variant-secondary:hover:not(:disabled) {
  background: var(--color-surface-subtle);
}

.add-menu-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.chevron {
  margin-left: -2px;
}

.add-menu-dropdown {
  position: absolute;
  top: calc(100% + 6px);
  right: 0;
  min-width: 220px;
  max-height: 380px;
  overflow-y: auto;
  z-index: 60;
  padding: 6px;
  border-radius: var(--radius-default);
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  box-shadow: 0 12px 28px rgb(15 23 42 / 0.14);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.add-menu-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.add-menu-group + .add-menu-group {
  padding-top: 6px;
  border-top: 1px solid var(--color-border);
}

.add-menu-group-title {
  padding: 2px 8px 4px;
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.4px;
  color: var(--color-muted);
}

.add-menu-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  width: 100%;
  padding: 7px 8px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--color-on-surface);
  font-family: var(--font-body);
  font-size: 13px;
  text-align: left;
  cursor: pointer;
}

.add-menu-item:hover:not(:disabled) {
  background: var(--color-surface-subtle);
}

.add-menu-item:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.item-icon {
  color: var(--color-on-surface-variant);
  margin-top: 1px;
}

.item-copy {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
}

.item-label {
  font-weight: 500;
  line-height: 18px;
}

.item-desc {
  font-size: 11px;
  line-height: 15px;
  color: var(--color-muted);
}
</style>
