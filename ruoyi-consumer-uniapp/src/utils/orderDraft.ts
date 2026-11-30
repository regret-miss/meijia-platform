// 下单草稿：商品页选中的规格、设计会话确认的设计版本，在下单页与其它页面之间传递。
// 雪花 ID 一律以字符串保存，Number() 会丢精度导致后端查不到记录。

export interface PickedOrderLine {
  skuId: string
  name: string
  quantity: number
}

const PICKED_LINE_KEY = 'picked_order_line'
const DESIGN_VERSION_KEY = 'selected_design_version_id'

export function savePickedLine(line: PickedOrderLine): void {
  uni.setStorageSync(PICKED_LINE_KEY, line)
}

/** 取出即清空，避免返回下单页时重复追加同一行 */
export function takePickedLine(): PickedOrderLine | null {
  const raw = uni.getStorageSync(PICKED_LINE_KEY) as Partial<PickedOrderLine> | '' | null
  if (!raw || typeof raw !== 'object') return null
  uni.removeStorageSync(PICKED_LINE_KEY)
  const skuId = raw.skuId ? String(raw.skuId) : ''
  const quantity = Number(raw.quantity)
  if (!skuId || !Number.isInteger(quantity) || quantity <= 0) return null
  return { skuId, name: raw.name ? String(raw.name) : '', quantity }
}

export function saveDesignVersionId(designVersionId: string): void {
  uni.setStorageSync(DESIGN_VERSION_KEY, designVersionId)
}

export function readDesignVersionId(): string {
  const stored = uni.getStorageSync(DESIGN_VERSION_KEY)
  return stored ? String(stored) : ''
}