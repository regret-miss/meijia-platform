import { onBeforeUnmount, ref, shallowRef } from 'vue';

/** Append stable cursor pages and discard responses from a previous selection or refresh. */
export function useCursorList<T, C>(loader: (cursor: C) => Promise<T[]>, initialCursor: C, cursorOf: (row: T) => C, pageSize = 100) {
  const rows = shallowRef<T[]>([]);
  const loading = ref(false);
  const failed = ref(false);
  const hasMore = ref(true);
  let cursor = initialCursor;
  let generation = 0;

  async function fetchPage(current: number) {
    loading.value = true;
    failed.value = false;
    try {
      const page = await loader(cursor);
      if (generation !== current) return false;
      rows.value = [...rows.value, ...page];
      const last = page.at(-1);
      if (last !== undefined) cursor = cursorOf(last);
      hasMore.value = page.length === pageSize;
      return true;
    } catch {
      if (generation === current) failed.value = true;
      return false;
    } finally {
      if (generation === current) loading.value = false;
    }
  }

  function reset() {
    rows.value = [];
    cursor = initialCursor;
    hasMore.value = true;
    return fetchPage(++generation);
  }

  function next() {
    if (loading.value || !hasMore.value) return Promise.resolve(false);
    return fetchPage(generation);
  }

  onBeforeUnmount(() => { generation++; });
  return { rows, loading, failed, hasMore, reset, next };
}
