import { describe, expect, it } from 'vitest';

import { parseIdList, sameId } from './ids';

describe('backend identifiers', () => {
  it('preserves long identifiers exactly and removes duplicates', () => {
    expect(parseIdList('2034567890123456789，1,2034567890123456789')).toEqual([
      '2034567890123456789',
      '1',
    ]);
    expect(sameId(1, '1')).toBe(true);
    expect(sameId('2034567890123456789', '2034567890123456790')).toBe(false);
  });

  it('rejects malformed restrictions instead of treating them as unrestricted', () => {
    for (const input of [
      'abc',
      '1,',
      '0',
      '-1',
      '1.5',
      '1e3',
      '9223372036854775808',
    ]) {
      expect(() => parseIdList(input)).toThrow();
    }
    expect(parseIdList(' ')).toEqual([]);
  });
});
