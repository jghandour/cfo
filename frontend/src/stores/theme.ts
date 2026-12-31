import { ref, watch } from 'vue';

export type ThemeMode = 'light' | 'dark';
export type DollarBasis = 'nominal' | 'real';

const THEME_KEY = 'cfo-theme';
const FORM_LINES_KEY = 'cfo-form-lines';
const BASIS_KEY = 'cfo-dollars-basis';

function readStored<T extends string>(key: string, allowed: readonly T[], fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    if (raw && (allowed as readonly string[]).includes(raw)) {
      return raw as T;
    }
  } catch {
    // Ignore storage failures in restricted contexts.
  }
  return fallback;
}

export const themeMode = ref<ThemeMode>(readStored(THEME_KEY, ['light', 'dark'], 'light'));
export const showFormLines = ref<boolean>(readStored(FORM_LINES_KEY, ['on', 'off'], 'on') === 'on');
export const dollarBasis = ref<DollarBasis>(readStored(BASIS_KEY, ['nominal', 'real'], 'nominal'));

export function applyThemeAttributes(): void {
  const root = document.documentElement;
  root.setAttribute('data-theme', themeMode.value);
  root.setAttribute('data-form-lines', showFormLines.value ? 'on' : 'off');
}

export function toggleTheme(): void {
  themeMode.value = themeMode.value === 'light' ? 'dark' : 'light';
}

export function toggleFormLines(): void {
  showFormLines.value = !showFormLines.value;
}

watch(themeMode, (val) => {
  try {
    localStorage.setItem(THEME_KEY, val);
  } catch {
    // Ignore storage failures.
  }
  applyThemeAttributes();
});

watch(showFormLines, (val) => {
  try {
    localStorage.setItem(FORM_LINES_KEY, val ? 'on' : 'off');
  } catch {
    // Ignore storage failures.
  }
  applyThemeAttributes();
});

watch(dollarBasis, (val) => {
  try {
    localStorage.setItem(BASIS_KEY, val);
  } catch {
    // Ignore storage failures.
  }
});
