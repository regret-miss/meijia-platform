<script setup lang="ts">
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import {
  cancelOrder,
  confirmReceive,
  getOrder,
  getOrderProduction,
  getOrderShipment,
  getOrderTimeline
} from '@/api/trade'
import type {
  ConsumerProductionView,
  ConsumerShipmentView,
  NailOrderTransition,
  OrderDetailView
} from '@/types/trade'
import { formatCent, formatTime, statusTagClass, statusText } from '@/utils/format'
import { showError } from '@/utils/request'

const orderId = ref('')
const view = ref<OrderDetailView | null>(null)
const timeline = ref<NailOrderTransition[]>([])
const production = ref<ConsumerProductionView | null>(null)
const shipment = ref<ConsumerShipmentView | null>(null)
const loading = ref(false)

const canPay = computed(() => view.value?.order.orderStatus === 'PENDING_PAYMENT')
const canCancel = computed(() => {
  const status = view.value?.order.orderStatus
  return status === 'PENDING_PAYMENT' || status === 'CONFIRMED'
})
const canAftersale = computed(() => {
  if (!view.value) return false
  const order = view.value.order
  const active = ['CONFIRMED', 'PRODUCING', 'QUALITY_CHECK', 'READY_TO_SHIP', 'SHIPPED', 'RECEIVED', 'COMPLETED']
  const saleBlocked = order.afterSaleStatus && order.afterSaleStatus !== 'NONE' && order.afterSaleStatus !== 'CLOSED'
  return active.indexOf(order.orderStatus) >= 0 && !saleBlocked
})

/** 已发货及之后的终态：承诺发货时间过期不再提示 */
const SHIPPED_STATUSES = ['SHIPPED', 'RECEIVED', 'COMPLETED', 'CANCELLED', 'CLOSED']

/** 承诺发货时间已过且订单仍未发货：只提示，不改动页面上的其它判断 */
const shipOverdue = computed(() => {
  const detail = view.value
  if (!detail || !detail.promisedShipTime) return false
  if (SHIPPED_STATUSES.indexOf(detail.order.orderStatus) >= 0) return false
  const promised = Date.parse(detail.promisedShipTime.replace(' ', 'T'))
  return !Number.isNaN(promised) && promised < Date.now()
})

async function load() {
  if (!orderId.value) return
  loading.value = true
  try {
    // 制作进度与物流轨迹是辅助信息：提前返回 null，读取失败也不能阻断订单详情本身，
    // 因此单独兜底为 null（失败提示由全局拦截器负责）。
    const [detail, transitions, prod, ship] = await Promise.all([
      getOrder(orderId.value),
      getOrderTimeline(orderId.value),
      getOrderProduction(orderId.value).catch(() => null),
      getOrderShipment(orderId.value).catch(() => null)
    ])
    view.value = detail
    timeline.value = transitions || []
    production.value = prod
    shipment.value = ship
  } catch (e) {
    showError(e instanceof Error ? e.message : '订单加载失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  load()
})

/** 承运商节点状态：只对常见值中文化，未知值原样展示，不猜测语义。 */
const LOGISTICS_TEXT: Record<string, string> = {
  PICKED_UP: '已揽收',
  IN_TRANSIT: '运输中',
  OUT_FOR_DELIVERY: '派送中',
  DELIVERED: '已签收',
  EXCEPTION: '运输异常',
  RETURNED: '已退回'
}

function logisticsText(status: string | null | undefined): string {
  if (!status) return '-'
  return LOGISTICS_TEXT[status] || status
}

const INSPECTION_TEXT: Record<string, string> = {
  PASS: '通过',
  FAIL: '未通过',
  NA: '不适用'
}

function inspectionText(result: string | null | undefined): string {
  if (!result) return '-'
  return INSPECTION_TEXT[result] || result
}

function goPay() {
  uni.navigateTo({ url: `/pages-sub/payment/index?orderId=${orderId.value}` })
}

function goChat() {
  uni.navigateTo({ url: `/pages-sub/chat/index?orderId=${orderId.value}` })
}

function goAftersale() {
  uni.navigateTo({ url: `/pages-sub/aftersale/apply?orderId=${orderId.value}` })
}

function onCancel() {
  uni.showModal({
    title: '取消订单',
    content: '确定取消该订单吗？',
    editable: true,
    placeholderText: '取消原因（可选）',
    success: async (res) => {
      if (!res.confirm) return
      try {
        await cancelOrder(orderId.value, res.content || undefined)
        uni.showToast({ title: '已取消', icon: 'success' })
        await load()
      } catch (e) {
        showError(e instanceof Error ? e.message : '取消失败')
      }
    }
  })
}

const confirmingReceive = ref(false)
function onConfirmReceive() {
  if (confirmingReceive.value) return
  uni.showModal({
    title: '确认收货',
    content: '请确认已收到商品，确认后订单将进入已完成状态。',
    success: async (res) => {
      if (!res.confirm) return
      confirmingReceive.value = true
      try {
        await confirmReceive(orderId.value)
        uni.showToast({ title: '已确认收货', icon: 'success' })
        await load()
      } catch (e) {
        showError(e instanceof Error ? e.message : '确认收货失败')
      } finally {
        confirmingReceive.value = false
      }
    }
  })
}
</script>

<template>
  <view class="page">
    <view v-if="loading && !view" class="empty">加载中...</view>
    <view v-else-if="!view" class="empty">订单不存在</view>

    <template v-else>
      <view class="card">
        <view class="row" style="margin-bottom: 12rpx;">
          <view style="font-weight: 600;">{{ view.order.orderNo }}</view>
          <view :class="statusTagClass(view.order.orderStatus)">{{ statusText(view.order.orderStatus) }}</view>
        </view>
        <view class="cell">
          <text class="muted">支付状态</text>
          <view :class="statusTagClass(view.order.paymentStatus)">{{ statusText(view.order.paymentStatus) }}</view>
        </view>
        <view class="cell">
          <text class="muted">履约状态</text>
          <text>{{ statusText(view.order.fulfillmentStatus) }}</text>
        </view>
        <view class="cell">
          <text class="muted">售后状态</text>
          <text>{{ view.order.afterSaleStatus && view.order.afterSaleStatus !== 'NONE' ? statusText(view.order.afterSaleStatus) : '无' }}</text>
        </view>
        <view v-if="view.order.cancelReason" class="cell">
          <text class="muted">取消原因</text>
          <text>{{ view.order.cancelReason }}</text>
        </view>
        <view class="cell">
          <text class="muted">下单时间</text>
          <text>{{ formatTime(view.order.createTime) }}</text>
        </view>
        <view class="cell">
          <text class="muted">承诺发货时间</text>
          <text>{{ formatTime(view.promisedShipTime) }}</text>
        </view>
        <view v-if="view.uncoveredReason" class="muted" style="margin-top: 12rpx;">
          {{ view.uncoveredReason }}
        </view>
        <view v-if="shipOverdue" class="muted" style="margin-top: 12rpx;">
          已超过承诺发货时间，订单仍在处理中，如需帮助可联系客服。
        </view>
      </view>

      <view class="card">
        <view class="list-title">商品明细</view>
        <view v-if="!view.items || view.items.length === 0" class="empty">暂无明细</view>
        <view v-for="item in view.items || []" :key="item.id" class="cell">
          <view>
            <view>{{ item.name }}</view>
            <view class="muted">SKU {{ item.skuId }} × {{ item.quantity }}</view>
          </view>
          <text>{{ formatCent(item.amount) }}</text>
        </view>
        <view class="cell">
          <text class="muted">商品 / 手续费 / 运费</text>
          <text>{{ formatCent(view.order.itemAmount) }} / {{ formatCent(view.order.feeAmount) }} / {{ formatCent(view.order.shippingAmount) }}</text>
        </view>
        <view class="cell">
          <text style="font-weight: 600;">合计</text>
          <text style="font-weight: 600;">{{ formatCent(view.order.totalAmount) }}</text>
        </view>
      </view>

      <!-- 制作进度：美甲师开始制作后才有 -->
      <view class="card">
        <view class="list-title">制作进度</view>
        <view v-if="!production" class="empty">美甲师开始制作后这里会显示进度</view>
        <template v-else>
          <view class="cell">
            <text class="muted">当前轮次</text>
            <text>第 {{ production.round }} 轮</text>
          </view>
          <view class="cell">
            <text class="muted">制作状态</text>
            <view :class="statusTagClass(production.status)">{{ statusText(production.status) }}</view>
          </view>
          <view class="cell">
            <text class="muted">开始 / 完工时间</text>
            <text>{{ formatTime(production.startedTime) }} / {{ formatTime(production.readyTime) }}</text>
          </view>
          <view v-if="production.progress.length > 0" class="list-title" style="margin-top: 16rpx;">节点记录</view>
          <view
            v-for="entry in production.progress"
            :key="`${entry.node}-${entry.createTime}`"
            class="cell"
            style="align-items: flex-start;"
          >
            <view style="flex: 1;">
              <view>{{ entry.node }}</view>
              <view v-if="entry.note" class="muted">{{ entry.note }}</view>
              <view class="muted">{{ formatTime(entry.createTime) }}</view>
            </view>
          </view>
          <view v-if="production.inspections.length > 0" class="list-title" style="margin-top: 16rpx;">质检记录</view>
          <view
            v-for="item in production.inspections"
            :key="`${item.round}-${item.createTime}`"
            class="cell"
          >
            <view>
              <view>第 {{ item.round }} 轮</view>
              <view class="muted">{{ formatTime(item.createTime) }}</view>
            </view>
            <text>{{ inspectionText(item.result) }}</text>
          </view>
        </template>
      </view>

      <!-- 物流轨迹：发货后才有 -->
      <view class="card">
        <view class="list-title">物流轨迹</view>
        <view v-if="!shipment" class="empty">发货后这里会显示物流轨迹</view>
        <template v-else>
          <view class="cell">
            <text class="muted">承运商 / 运单号</text>
            <text>{{ shipment.carrierCode }} · {{ shipment.trackingNo }}</text>
          </view>
          <view class="cell">
            <text class="muted">物流状态</text>
            <view :class="statusTagClass(shipment.status)">{{ statusText(shipment.status) }}</view>
          </view>
          <view class="cell">
            <text class="muted">发货 / 签收时间</text>
            <text>{{ formatTime(shipment.shippedTime) }} / {{ formatTime(shipment.deliveredTime) }}</text>
          </view>
          <view v-if="shipment.autoConfirmDeadline" class="cell">
            <text class="muted">自动确认收货期限</text>
            <text>{{ formatTime(shipment.autoConfirmDeadline) }}</text>
          </view>
          <view v-if="shipment.events.length === 0" class="empty">承运商暂无轨迹更新</view>
          <view
            v-for="event in shipment.events"
            :key="`${event.status}-${event.eventTime}`"
            class="cell"
            style="align-items: flex-start;"
          >
            <view style="flex: 1;">
              <view>{{ logisticsText(event.status) }}</view>
              <view v-if="event.description" class="muted">{{ event.description }}</view>
              <view class="muted">{{ formatTime(event.eventTime) }}</view>
            </view>
          </view>
        </template>
      </view>

      <view class="card">
        <view class="list-title">状态流转记录</view>
        <view v-if="timeline.length === 0" class="empty">暂无流转记录</view>
        <view v-for="item in timeline" :key="item.id" class="cell" style="align-items: flex-start;">
          <view style="flex: 1;">
            <view style="font-weight: 600;">{{ statusText(item.operation) }}</view>
            <view class="muted">
              <template v-if="item.orderFrom || item.orderTo">订单 {{ statusText(item.orderFrom) || '-' }} → {{ statusText(item.orderTo) || '-' }}</template>
              <template v-if="item.paymentFrom || item.paymentTo">；支付 {{ statusText(item.paymentFrom) || '-' }} → {{ statusText(item.paymentTo) || '-' }}</template>
              <template v-if="item.fulfillmentFrom || item.fulfillmentTo">；履约 {{ item.fulfillmentFrom || '-' }} → {{ item.fulfillmentTo || '-' }}</template>
              <template v-if="item.aftersaleFrom || item.aftersaleTo">；售后 {{ item.aftersaleFrom || '-' }} → {{ item.aftersaleTo || '-' }}</template>
            </view>
            <view class="muted">{{ formatTime(item.createTime) }}</view>
          </view>
        </view>
      </view>

      <button v-if="canPay" class="btn btn-primary" @tap="goPay">去支付</button>
      <button v-if="view.order.orderStatus === 'SHIPPED'" class="btn btn-primary" @tap="onConfirmReceive">确认收货</button>
      <button v-if="canAftersale" class="btn btn-ghost" @tap="goAftersale">申请售后</button>
      <button class="btn btn-ghost" @tap="goChat">联系客服</button>
      <button v-if="canCancel" class="btn btn-ghost" @tap="onCancel">取消订单</button>
    </template>
  </view>
</template>
