import type { PageResult } from '#/api/common';

import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';

interface PaginationState {
  current: number;
  pageSize: number;
  showSizeChanger: boolean;
  showTotal: (total: number) => string;
  total: number;
}

export function usePagedList<T, Q extends Record<string, any>>(
  loader: (
    query: Q & { pageNum: number; pageSize: number },
  ) => Promise<PageResult<T>>,
  initialQuery: Q,
) {
  let activeRequest = 0;
  let disposed = false;
  const loading = ref(false);
  const rows = ref<T[]>([]);
  const error = ref<unknown>();
  const query = reactive({ ...initialQuery }) as Q;
  const pagination = reactive<PaginationState>({
    current: 1,
    pageSize: 20,
    showSizeChanger: true,
    showTotal: (total) => `共 ${total} 条`,
    total: 0,
  });
  const isEmpty = computed(
    () => !loading.value && !error.value && rows.value.length === 0,
  );

  async function load() {
    const requestId = ++activeRequest;
    loading.value = true;
    error.value = undefined;
    try {
      const filters = Object.fromEntries(
        Object.entries(query).filter(
          ([, value]) => value !== '' && value !== null && value !== undefined,
        ),
      ) as Q;
      const result = await loader({
        ...filters,
        pageNum: pagination.current,
        pageSize: pagination.pageSize,
      });

      if (disposed || requestId !== activeRequest) return false;

      const lastPage = Math.max(
        1,
        Math.ceil(result.total / pagination.pageSize),
      );
      if (pagination.current > lastPage) {
        pagination.current = lastPage;
        return load();
      }

      rows.value = result.rows;
      pagination.total = result.total;
      return true;
    } catch (reason) {
      if (!disposed && requestId === activeRequest) {
        error.value = reason;
      }
      return false;
    } finally {
      if (!disposed && requestId === activeRequest) {
        loading.value = false;
      }
    }
  }

  function search() {
    pagination.current = 1;
    return load();
  }

  function reset() {
    Object.keys(query).forEach((key) => {
      (query as Record<string, unknown>)[key] = initialQuery[key];
    });
    return search();
  }

  function changePage(page: { current?: number; pageSize?: number }) {
    const nextPageSize = page.pageSize ?? pagination.pageSize;
    pagination.current =
      nextPageSize === pagination.pageSize ? (page.current ?? 1) : 1;
    pagination.pageSize = nextPageSize;
    return load();
  }

  onMounted(load);
  onBeforeUnmount(() => {
    disposed = true;
    activeRequest += 1;
  });

  return {
    changePage,
    error,
    isEmpty,
    load,
    loading,
    pagination,
    query,
    reset,
    rows,
    search,
  };
}
