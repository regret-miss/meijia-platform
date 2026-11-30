const requestIds = new Map<string, string>();

function createRequestId() {
  return (
    globalThis.crypto?.randomUUID?.() ??
    `nail-${Date.now()}-${Math.random().toString(16).slice(2)}`
  );
}

export function requestIdFor(key: string) {
  const existing = requestIds.get(key);
  if (existing) return existing;
  const requestId = createRequestId();
  requestIds.set(key, requestId);
  return requestId;
}

export function completeRequest(key: string) {
  requestIds.delete(key);
}

export async function runIdempotent<T>(
  key: string,
  operation: (requestId: string) => Promise<T>,
) {
  const result = await operation(requestIdFor(key));
  completeRequest(key);
  return result;
}
