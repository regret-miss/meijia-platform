/** 读取 URL query。方案 §11.7 E：小程序壳经 URL 传 assetId / designId / token / siteKey。 */
export function query(name: string) {
  return new URLSearchParams(window.location.search).get(name) ?? '';
}
