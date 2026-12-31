<script setup lang="ts">
import { onMounted, onUnmounted } from 'vue';

withDefaults(
  defineProps<{
    title: string;
    subtitle?: string;
    duplicable?: boolean;
    removable?: boolean;
    closable?: boolean;
  }>(),
  {
    removable: true,
  },
);

const emit = defineEmits<{
  duplicate: [];
  remove: [];
  close: [];
}>();

function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') {
    emit('close');
  }
}

onMounted(() => document.addEventListener('keydown', onKeydown));
onUnmounted(() => document.removeEventListener('keydown', onKeydown));
</script>

<template>
  <aside class="inspector-drawer">
    <header class="inspector-header">
      <div class="inspector-headings">
        <h2>{{ title }}</h2>
        <p v-if="subtitle" class="inspector-subtitle">{{ subtitle }}</p>
      </div>
      <div class="inspector-actions">
        <button
          v-if="duplicable"
          type="button"
          class="icon-btn"
          title="Duplicate"
          aria-label="Duplicate"
          @click="emit('duplicate')"
        >
          <span class="icon icon-sm" aria-hidden="true">content_copy</span>
        </button>
        <button
          v-if="removable"
          type="button"
          class="icon-btn danger"
          title="Delete"
          aria-label="Delete"
          @click="emit('remove')"
        >
          <span class="icon icon-sm" aria-hidden="true">delete</span>
        </button>
        <button
          v-if="closable"
          type="button"
          class="icon-btn"
          title="Close inspector (Esc)"
          aria-label="Close inspector"
          @click="emit('close')"
        >
          <span class="icon icon-sm" aria-hidden="true">close</span>
        </button>
      </div>
    </header>
    <div class="inspector-body" tabindex="0">
      <slot />
    </div>
  </aside>
</template>

<style scoped>
.inspector-drawer {
  background: var(--color-surface-card);
  border: 1px solid var(--color-border);
  border-left: 3px solid var(--color-primary);
  border-radius: var(--radius-default);
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.inspector-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 16px;
  border-bottom: 1px solid var(--color-border);
}

.inspector-headings h2 {
  font-size: 15px;
  line-height: 20px;
  font-weight: 600;
  color: var(--color-on-surface);
}

.inspector-subtitle {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--color-on-surface-variant);
}

.inspector-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 6px;
  border: 1px solid var(--color-border);
  background: var(--color-surface-card);
  color: var(--color-on-surface-variant);
  cursor: pointer;
}

.icon-btn:hover {
  background: var(--color-surface-subtle);
  color: var(--color-on-surface);
}

.icon-btn.danger:hover {
  background: var(--color-error-container);
  border-color: var(--color-error);
  color: var(--color-error);
}

.inspector-body {
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
</style>
