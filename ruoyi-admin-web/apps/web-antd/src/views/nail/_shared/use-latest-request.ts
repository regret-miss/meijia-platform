import { onBeforeUnmount } from 'vue';

/** Guard async view updates when a newer selection/request supersedes them. */
export function useLatestRequest() {
  let revision = 0;
  let disposed = false;
  onBeforeUnmount(() => {
    disposed = true;
    revision++;
  });
  return () => {
    const current = ++revision;
    return () => !disposed && current === revision;
  };
}
