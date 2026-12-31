import { onMounted, onUnmounted, ref, watch, type Ref } from 'vue';
import { ApiError, getJson, postJson, type ProblemDetail } from '@/api/client';
import { loadNames } from '@/stores/sources';

export interface CalculatorYearEntry {
  year: number;
  estimated?: boolean;
  provinces?: Array<{ province: string; estimated?: boolean }>;
}

export interface CalculatorYearsResponse {
  years?: CalculatorYearEntry[];
  defaultProvince?: string;
}

export function useCalculator<TReq, TRes>(
  endpoint: string,
  buildRequest: () => TReq,
  watchSources: Ref<unknown>[],
) {
  const years = ref<CalculatorYearEntry[]>([]);
  const defaultProvince = ref<string>('');
  const yearsLoaded = ref<boolean>(false);
  const result = ref<TRes | null>(null) as Ref<TRes | null>;
  const problem = ref<ProblemDetail | null>(null);
  const busy = ref(false);

  let timer: ReturnType<typeof setTimeout> | null = null;
  let controller: AbortController | null = null;

  async function calculate(): Promise<void> {
    controller?.abort();
    const current = new AbortController();
    controller = current;
    busy.value = true;
    problem.value = null;
    try {
      const next = await postJson<TReq, TRes>(endpoint, buildRequest(), current.signal);
      if (controller !== current) {
        return;
      }
      result.value = next;
    } catch (err) {
      if (controller !== current || (err instanceof DOMException && err.name === 'AbortError')) {
        return;
      }
      result.value = null;
      if (err instanceof ApiError) {
        problem.value = err.problem;
      } else {
        problem.value = {
          title: 'Calculation failed',
          detail: err instanceof Error ? err.message : 'Unexpected error',
        };
      }
    } finally {
      if (controller === current) {
        busy.value = false;
      }
    }
  }

  function schedule(): void {
    if (!yearsLoaded.value) {
      return;
    }
    if (timer) clearTimeout(timer);
    timer = setTimeout(() => {
      void calculate();
    }, 220);
  }

  watch(watchSources, schedule, { deep: true });

  onMounted(async () => {
    void loadNames();
    try {
      const meta = await getJson<CalculatorYearsResponse>(`${endpoint}/years`);
      years.value = meta.years ?? [];
      if (meta.defaultProvince) {
        defaultProvince.value = meta.defaultProvince;
      }
    } catch {
      // Keep defaults when backend is offline.
    } finally {
      yearsLoaded.value = true;
    }
    void calculate();
  });

  onUnmounted(() => {
    if (timer) clearTimeout(timer);
    controller?.abort();
  });

  return {
    years,
    defaultProvince,
    yearsLoaded,
    result,
    problem,
    busy,
    calculate,
  };
}
