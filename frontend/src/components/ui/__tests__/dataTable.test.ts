import { afterEach, describe, expect, it, vi } from 'vitest';
import { mount } from '@vue/test-utils';
import { nextTick } from 'vue';
import { Money } from '@/lib/format';
import DataTable, { type DataTableColumn } from '../DataTable.vue';

interface Row {
  year: number;
  category: string;
  balance: number;
  status: string;
}

const COLUMNS: DataTableColumn<Row>[] = [
  { key: 'year', label: 'Year', sticky: true, bold: true, tabular: true, value: (r) => r.year },
  { key: 'category', label: 'Category', group: 'Details', value: (r) => r.category },
  {
    key: 'balance',
    label: 'Balance',
    group: 'Amounts',
    badge: 'T1 15000',
    align: 'right',
    value: (r) => r.balance,
    format: (v) => Money.format(typeof v === 'number' ? v : undefined),
  },
  { key: 'status', label: 'Status', group: 'Details', value: (r) => r.status },
  { key: 'action', label: 'Action', csvIgnore: true },
];

function stubCsvDownload() {
  const blobs: Blob[] = [];
  const createObjectURL = vi.fn((blob: Blob) => {
    blobs.push(blob);
    return 'blob:dt-csv';
  });
  const revokeObjectURL = vi.fn();
  vi.stubGlobal('URL', { ...URL, createObjectURL, revokeObjectURL });
  const click = vi.fn();
  let downloadAttr = '';
  const originalCreate = document.createElement.bind(document);
  vi.spyOn(document, 'createElement').mockImplementation((tag: string) => {
    const el = originalCreate(tag);
    if (tag === 'a') {
      el.click = () => {
        downloadAttr = (el as HTMLAnchorElement).download;
        click();
      };
    }
    return el;
  });
  return { blobs, click, getDownload: () => downloadAttr, revokeObjectURL };
}

describe('DataTable', () => {
  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('renders integrated controls, rowClass, custom slots, and exports raw CSV omitting ignored columns', async () => {
    const { blobs, click, getDownload, revokeObjectURL } = stubCsvDownload();

    const wrapper = mount(DataTable<Row>, {
      props: {
        columns: COLUMNS,
        rows: [
          { year: 2026, category: 'A', balance: 10500, status: 'Funded' },
          { year: 2027, category: 'B', balance: 12000, status: 'Shortfall' },
        ],
        rowKey: (r) => r.year,
        rowClass: (r) => (r.status === 'Shortfall' ? 'alert-row' : undefined),
        csvName: 'cfo-sample-nominal',
      },
      slots: {
        toolbar: '<span class="custom-filter">Filter</span>',
        'cell-status': ({ value }: { value: unknown }) => `Status: ${String(value)}`,
        'cell-action': () => '<button>Apply</button>',
      },
    });

    expect(wrapper.find('.data-table-frame').exists()).toBe(true);
    expect(wrapper.text()).toContain('Filter');
    expect(wrapper.text()).toContain('$10,500');
    expect(wrapper.text()).toContain('Status: Funded');
    const trs = wrapper.findAll('tbody tr');
    expect(trs).toHaveLength(2);
    expect(trs[0].classes()).not.toContain('alert-row');
    expect(trs[1].classes()).toContain('alert-row');

    const btn = wrapper.find('.data-table-csv-btn');
    expect(btn.exists()).toBe(true);

    await btn.trigger('click');
    expect(click).toHaveBeenCalledTimes(1);
    expect(getDownload()).toBe('cfo-sample-nominal.csv');
    expect(blobs).toHaveLength(1);
    const csvText = await blobs[0].text();
    expect(csvText).toBe('Year,Category,Balance,Status\n2026,A,10500,Funded\n2027,B,12000,Shortfall\n');
    expect(revokeObjectURL).toHaveBeenCalledWith('blob:dt-csv');
  });

  it('supports single-column and Shift+click multi-sort and exports sorted rows', async () => {
    const { blobs } = stubCsvDownload();

    const wrapper = mount(DataTable<Row>, {
      props: {
        columns: COLUMNS,
        rows: [
          { year: 2026, category: 'B', balance: 500, status: 'Funded' },
          { year: 2027, category: 'A', balance: 900, status: 'Funded' },
          { year: 2028, category: 'A', balance: 200, status: 'Shortfall' },
        ],
        rowKey: (r) => r.year,
        csvName: 'sorted',
      },
    });

    const sortBtns = wrapper.findAll('.th-sort-btn');
    const categoryBtn = sortBtns.find((b) => b.text().includes('Category'))!;
    const balanceBtn = sortBtns.find((b) => b.text().includes('Balance'))!;

    // Primary sort by Category asc
    await categoryBtn.trigger('click');
    await nextTick();
    // Secondary sort by Balance desc (Shift+click twice: asc -> desc)
    await balanceBtn.trigger('click', { shiftKey: true });
    await balanceBtn.trigger('click', { shiftKey: true });
    await nextTick();

    const yearsOrder = wrapper.findAll('tbody tr').map((tr) => tr.find('td').text());
    expect(yearsOrder).toEqual(['2027', '2028', '2026']);
    expect(wrapper.find('.sort-clear-chip').text()).toContain('Category ↑, Balance ↓');

    await wrapper.find('.data-table-csv-btn').trigger('click');
    const csvText = await blobs[0].text();
    expect(csvText).toBe(
      'Year,Category,Balance,Status\n2027,A,900,Funded\n2028,A,200,Shortfall\n2026,B,500,Funded\n',
    );

    // Clear sort restores original order
    await wrapper.find('.sort-clear-chip').trigger('click');
    await nextTick();
    expect(wrapper.findAll('tbody tr').map((tr) => tr.find('td').text())).toEqual(['2026', '2027', '2028']);
  });

  it('supports column visibility, group toggles, and column reordering reflected in CSV', async () => {
    const { blobs } = stubCsvDownload();

    const wrapper = mount(DataTable<Row>, {
      props: {
        columns: COLUMNS,
        rows: [{ year: 2026, category: 'A', balance: 10500, status: 'Funded' }],
        rowKey: (r) => r.year,
        csvName: 'custom-cols',
      },
    });

    const colsBtn = wrapper.findAll('.table-ctrl-btn').find((b) => b.text().includes('Columns'))!;
    await colsBtn.trigger('click');
    await nextTick();

    // Hide "Status"
    const statusCheckbox = wrapper
      .findAll('.column-item')
      .find((li) => li.text().includes('Status'))!
      .find('input[type="checkbox"]');
    await statusCheckbox.setValue(false);
    await nextTick();

    // Move "Balance" left (before Category)
    const moveBalanceLeft = wrapper.find('[aria-label="Move Balance left"]');
    await moveBalanceLeft.trigger('click');
    await nextTick();

    const headers = wrapper.findAll('thead th').map((th) => th.text());
    expect(headers.some((h) => h.includes('Status'))).toBe(false);
    expect(headers[1]).toContain('Balance');
    expect(headers[2]).toContain('Category');

    await wrapper.find('.data-table-csv-btn').trigger('click');
    const csvText = await blobs[0].text();
    expect(csvText).toBe('Year,Balance,Category\n2026,10500,A\n');

    // Reset restores defaults
    await wrapper.find('.popover-reset-btn').trigger('click');
    await nextTick();
    expect(wrapper.findAll('thead th').some((th) => th.text().includes('Status'))).toBe(true);
  });

  it('shows emptyText and hides Export CSV when rows are empty', () => {
    const wrapper = mount(DataTable<Row>, {
      props: {
        columns: COLUMNS,
        rows: [],
        csvName: 'empty-table',
        emptyText: 'No records found.',
      },
    });
    expect(wrapper.text()).toContain('No records found.');
    expect(wrapper.find('.data-table-csv-btn').exists()).toBe(false);
    expect(wrapper.find('table').exists()).toBe(false);
  });

  it('filters rows when searchable is enabled and shows a clearable no-matches state', async () => {
    const wrapper = mount(DataTable<Row>, {
      props: {
        columns: COLUMNS,
        rows: [
          { year: 2026, category: 'Groceries', balance: 500, status: 'Funded' },
          { year: 2027, category: 'Travel', balance: 900, status: 'Shortfall' },
        ],
        rowKey: (r) => r.year,
        searchable: true,
        searchPlaceholder: 'Filter items…',
      },
    });

    const input = wrapper.find('.table-search-input');
    expect(input.exists()).toBe(true);
    expect(wrapper.findAll('tbody tr')).toHaveLength(2);

    await input.setValue('shortfall');
    await nextTick();
    expect(wrapper.findAll('tbody tr')).toHaveLength(1);
    expect(wrapper.text()).toContain('Travel');
    expect(wrapper.find('.filter-count-pill').text()).toBe('1 / 2');

    await input.setValue('nonexistent');
    await nextTick();
    expect(wrapper.find('table').exists()).toBe(false);
    expect(wrapper.find('.no-filter-matches').text()).toContain('No rows match');

    await wrapper.find('.no-filter-matches button').trigger('click');
    await nextTick();
    expect(wrapper.findAll('tbody tr')).toHaveLength(2);
  });
});
