import type { CultureIp, CultureIpInput, CultureLicense, CultureLicenseTerms } from '../../src/api/nail/culture';
import type { ConsumerMergeRequest } from '../../src/api/nail/consumer-merge';

const merges: ConsumerMergeRequest[] = [{ id: '701', targetConsumerId: '801', sourceConsumerId: '802', status: 'PENDING_REVIEW',
  version: 0, reason: null, createdAt: new Date().toISOString(), expiresAt: new Date(Date.now() + 86_400_000).toISOString() }];

const ips: CultureIp[] = [{ id: '101', name: '湘绣测试 IP', rightsHolder: '测试权利人', description: '仅用于交互验证，不构成商用授权。' }];
const licenses: CultureLicense[] = [{
  id: '201', ipId: '101', version: 1, status: 'ACTIVE', termsHash: 'b'.repeat(64),
  terms: { contractReference: 'TEST-2026-001', evidenceSha256: 'a'.repeat(64),
    validFrom: new Date(Date.now() - 86_400_000).toISOString(), validUntil: new Date(Date.now() + 7 * 86_400_000).toISOString(),
    allowSale: true, allowAiAdaptation: true, allowTraining: false, allowCrossBorder: false,
    attributionRule: '注明测试来源', royaltyBasisPoints: 500, regions: ['CN'], channels: ['H5', 'WECHAT_MINI'] },
}];
const receipts = new Map<string, unknown>();
let sequence = 300;
const clone = <T>(value: T): T => structuredClone(value);

export const requestClient = {
  async get<T>(url: string, config?: { params?: Record<string, unknown> }): Promise<T> {
    const params = config?.params ?? {};
    let result: unknown;
    if (url === '/nail/consumer-merges') result = merges.filter(row => row.status === params.status && BigInt(row.id) < BigInt(String(params.beforeId ?? '9223372036854775807')));
    else if (url.startsWith('/nail/consumer-merges/') && url.endsWith('/assessment')) {
      const row = merges.find(value => value.id === url.split('/').at(-2));
      if (!row) throw new Error('Missing fixture merge');
      result = { requestId: row.id, requestVersion: row.version, digest: 'd'.repeat(64),
        eligible: row.status === 'PENDING_REVIEW', blockers: row.status === 'PENDING_REVIEW' ? [] : ['REQUEST_NOT_PENDING'],
        target: { identities: 1, addresses: 2, memberships: 1 }, source: { identities: 1, addresses: 1, memberships: 2 }, verifiedUntil: row.expiresAt, domainBlockers: [] };
    }
    else if (url.startsWith('/nail/consumer-merges/')) result = merges.find(row => row.id === url.split('/').at(-1));
    else if (url === '/nail/culture/ips') result = ips.filter(ip => BigInt(ip.id) > BigInt(String(params.afterId ?? '0'))).slice(0, 100);
    else if (url.endsWith('/expiring')) result = licenses.filter(row => row.status === 'ACTIVE');
    else if (url.endsWith('/usage')) result = [];
    else {
      const ip = url.match(/\/ips\/(\d+)\/licenses$/)?.[1];
      if (!ip) throw new Error('Unknown fixture endpoint');
      result = licenses.filter(row => row.ipId === ip && row.version < Number(params.beforeVersion ?? 2147483647)).sort((a, b) => b.version - a.version).slice(0, 100);
    }
    return clone(result) as T;
  },
  async post<T>(url: string, input: CultureIpInput | CultureLicenseTerms | { reason: string } | { version: number; digest: string }, config: { headers: { 'X-Request-Id': string } }): Promise<T> {
    const key = config.headers['X-Request-Id'];
    if (receipts.has(key)) return clone(receipts.get(key)) as T;
    let result: unknown;
    if (url.startsWith('/nail/consumer-merges/')) {
      const match = url.match(/\/consumer-merges\/(\d+)\/(reject|execute|rollback)$/);
      const id = match?.[1], operation = match?.[2];
      const row = merges.find(value => value.id === id);
      const command = input as { version: number; reason: string; digest?: string };
      if (!row || row.version !== command.version || row.status !== (operation === 'rollback' ? 'EXECUTED' : 'PENDING_REVIEW')) throw new Error('Fixture version conflict');
      if (operation === 'execute' && command.digest !== 'd'.repeat(64)) throw new Error('Fixture assessment changed');
      row.status = operation === 'execute' ? 'EXECUTED' : operation === 'rollback' ? 'ROLLED_BACK' : 'REJECTED';
      row.reason = operation === 'execute' ? 'DUAL_IDENTITY_CONFIRMED' : command.reason; row.version++; result = row;
    } else if (url === '/nail/culture/ips') {
      const id = String(++sequence); ips.push({ ...input as CultureIpInput, id }); result = id;
    } else if (url.endsWith('/revoke')) {
      const id = url.match(/\/licenses\/(\d+)\/revoke$/)?.[1];
      const row = licenses.find(value => value.id === id);
      if (!row) throw new Error('Missing fixture license');
      row.status = 'REVOKED'; result = row;
    } else {
      const ipId = url.match(/\/ips\/(\d+)\/licenses$/)?.[1];
      if (!ipId) throw new Error('Unknown fixture endpoint');
      const row: CultureLicense = { id: String(++sequence), ipId,
        version: 1 + Math.max(0, ...licenses.filter(value => value.ipId === ipId).map(value => value.version)),
        status: 'ACTIVE', termsHash: 'c'.repeat(64), terms: clone(input as CultureLicenseTerms) };
      licenses.push(row); result = row;
    }
    receipts.set(key, clone(result));
    return clone(result) as T;
  },
};
