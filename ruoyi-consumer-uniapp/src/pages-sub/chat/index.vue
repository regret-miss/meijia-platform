<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { onHide, onLoad, onShow, onUnload } from '@dcloudio/uni-app'
import {
  fetchMessageAttachment,
  listMessages,
  markMessagesRead,
  sendMessage,
  uploadMessageAttachment
} from '@/api/message'
import {
  getSupportSession,
  pollSupportMessages,
  requestSupportHandoff,
  resumeSupportAi,
  sendSupportMessage,
  type ExternalChannelsConfig,
  type SupportConversation,
  type SupportMessage
} from '@/api/support'
import type { MessageAttachment, OrderMessage } from '@/types/communication'
import { formatTime } from '@/utils/format'
import { showError } from '@/utils/request'

/** 与后端 OrderMessageAttachmentStorage.MAX_PER_MESSAGE 保持一致：单条消息最多 3 张图。 */
const MAX_ATTACHMENTS = 3

/**
 * 视图模式：
 * - 'ai': 24 小时 AI 智能客服（支持全站售前/售后问答、自动查订单制作与物流进度、一键转人工、拉起微信客服/公众号）
 * - 'order': 订单美甲师/店员专属图文留言板（支持上传最多 3 张实拍图、改稿确认事件）
 */
const activeMode = ref<'ai' | 'order'>('ai')

// 上下文参数（从商品详情、订单详情或售后详情跳入时携带）
const orderId = ref('')
const productName = ref('')
const productPrice = ref('')
const contextSent = ref(false)

// ==================== 1. 24h AI 客服状态 ====================
const aiConversation = ref<SupportConversation | null>(null)
const aiMessages = ref<SupportMessage[]>([])
const aiLastId = ref(0)
const aiQuickQuestions = ref<string[]>([
  '查询我的订单与物流进度',
  '穿戴甲多少钱？有什么优惠？',
  '如何测量手部尺寸与选甲型？',
  '定制穿戴甲多久可以发货？',
  '近期有哪些可预约到店档期？',
  '门店地址与营业时间'
])
const externalChannels = ref<ExternalChannelsConfig>({
  wecomEnabled: false,
  wecomCorpId: '',
  wecomKfUrl: '',
  wechatMpEnabled: true,
  wechatMpAccountName: 'LUMI NAIL 湖湘非遗穿戴甲',
  wechatMpFollowUrl: ''
})
const aiThinking = ref(false)
const switchingHandoff = ref(false)
const showMpModal = ref(false)

const isManualHandoff = computed(() => {
  const st = aiConversation.value?.status
  return st === 'HANDOFF' || st === 'MANUAL_ACTIVE'
})

// ==================== 2. 订单图文沟通状态 ====================
const messages = ref<OrderMessage[]>([])
const lastId = ref(0)
const input = ref('')
const sending = ref(false)
const pending = ref<MessageAttachment[]>([])
const uploading = ref(false)
let pollTimer: ReturnType<typeof setInterval> | undefined

const EVENT_TEXT: Record<string, string> = {
  DESIGN_REVISION_REQUEST: '已提交改稿申请',
  REVISION_APPROVED: '改稿已通过',
  CONFIRM_RECEIVE_NOTICE: '已发起确认收货',
  CONVERSATION_CLOSED: '会话已关闭'
}

function eventText(eventType: string): string {
  return EVENT_TEXT[eventType] || eventType
}

function attachmentKeysOf(msg: OrderMessage): string[] {
  if (!msg.payload) return []
  try {
    const parsed = JSON.parse(msg.payload) as { attachments?: { fileKey?: unknown }[] }
    if (!Array.isArray(parsed.attachments)) return []
    return parsed.attachments
      .map((item) => (typeof item?.fileKey === 'string' ? item.fileKey : ''))
      .filter((key) => key.length > 0)
  } catch {
    return []
  }
}

const attachmentsByMessage = computed<Record<string, string[]>>(() => {
  const map: Record<string, string[]> = {}
  messages.value.forEach((msg) => {
    const keys = attachmentKeysOf(msg)
    if (keys.length > 0) map[String(msg.id)] = keys
  })
  return map
})

function keysOf(messageId: number | string): string[] {
  return attachmentsByMessage.value[String(messageId)] || []
}

const attachmentSrc = reactive<Record<string, string>>({})
const attachmentFailed = reactive<Record<string, boolean>>({})
const loadingKeys = new Set<string>()

function slotKey(messageId: number | string, index: number): string {
  return `${messageId}-${index}`
}

function mimeOf(fileKey: string): string {
  return fileKey.toLowerCase().endsWith('.png') ? 'image/png' : 'image/jpeg'
}

async function loadAttachments(msg: OrderMessage) {
  const keys = attachmentKeysOf(msg)
  for (let index = 0; index < keys.length; index += 1) {
    const slot = slotKey(msg.id, index)
    if (attachmentSrc[slot] || attachmentFailed[slot] || loadingKeys.has(slot)) continue
    loadingKeys.add(slot)
    try {
      attachmentSrc[slot] = await fetchMessageAttachment(orderId.value, msg.id, index, mimeOf(keys[index]))
    } catch {
      attachmentFailed[slot] = true
    } finally {
      loadingKeys.delete(slot)
    }
  }
}

function loadMissingAttachments() {
  messages.value.forEach((msg) => {
    void loadAttachments(msg)
  })
}

function previewAttachment(msg: OrderMessage, index: number) {
  const urls = keysOf(msg.id)
    .map((_, position) => attachmentSrc[slotKey(msg.id, position)])
    .filter((url): url is string => !!url)
  if (urls.length === 0) return
  uni.previewImage({ urls, current: index })
}

function chooseImages() {
  if (activeMode.value === 'ai' && orderId.value) {
    activeMode.value = 'order'
  }
  const remain = MAX_ATTACHMENTS - pending.value.length
  if (remain <= 0 || uploading.value) {
    if (remain <= 0) showError(`最多添加 ${MAX_ATTACHMENTS} 张图片`)
    return
  }
  uni.chooseImage({
    count: remain,
    sizeType: ['compressed'],
    sourceType: ['album', 'camera'],
    success: (res) => {
      const paths = res.tempFilePaths as string[] | undefined
      if (paths && paths.length > 0) void uploadImages(paths)
    }
  })
}

async function uploadImages(paths: string[]) {
  if (paths.length === 0 || !orderId.value) return
  uploading.value = true
  try {
    for (const filePath of paths) {
      if (pending.value.length >= MAX_ATTACHMENTS) break
      try {
        const stored = await uploadMessageAttachment(orderId.value, filePath)
        pending.value.push(stored)
      } catch (e) {
        showError(e instanceof Error ? e.message : '图片上传失败')
      }
    }
  } finally {
    uploading.value = false
  }
}

function removePending(index: number) {
  pending.value.splice(index, 1)
}

onLoad(async (query) => {
  if (query && query.orderId) {
    orderId.value = String(query.orderId)
  }
  if (query && query.productName) {
    productName.value = decodeURIComponent(String(query.productName))
  }
  if (query && query.productPrice) {
    productPrice.value = decodeURIComponent(String(query.productPrice))
  }
  if (query && query.tab === 'order' && orderId.value) {
    activeMode.value = 'order'
  } else {
    activeMode.value = 'ai'
  }

  await loadAiSession()
  if (orderId.value) {
    await loadAllOrderMessages()
  }
  startTimer()
})

function startTimer() {
  stopTimer()
  pollTimer = setInterval(pollAll, 4500)
}

function stopTimer() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = undefined
  }
}

onShow(startTimer)
onUnload(stopTimer)
onHide(stopTimer)

async function loadAiSession() {
  try {
    const view = await getSupportSession()
    aiConversation.value = view.conversation
    aiMessages.value = view.messages || []
    aiLastId.value = aiMessages.value.reduce((max, m) => (m.id > max ? m.id : max), 0)
    if (view.quickQuestions && view.quickQuestions.length > 0) {
      aiQuickQuestions.value = view.quickQuestions
    }
    if (view.externalChannels) {
      externalChannels.value = view.externalChannels
    }
    scrollBottom()
  } catch (e) {
    showError(e instanceof Error ? e.message : 'AI 客服连接失败')
  }
}

async function loadAllOrderMessages() {
  if (!orderId.value) return
  try {
    const list = await listMessages(orderId.value, 0, 50)
    messages.value = list || []
    lastId.value = messages.value.reduce((max, msg) => (msg.id > max ? msg.id : max), 0)
    if (lastId.value > 0) {
      try {
        await markMessagesRead(orderId.value, lastId.value)
      } catch {
        // 已读标记失败忽略
      }
    }
    loadMissingAttachments()
    scrollBottom()
  } catch (e) {
    showError(e instanceof Error ? e.message : '订单消息加载失败')
  }
}

async function pollAll() {
  if (activeMode.value === 'ai') {
    // AI_ACTIVE 模式下发送消息已同步返回 AI 回复，仅在人工接管/待接管态轮询店员新消息，减少无效请求
    if (aiThinking.value || !isManualHandoff.value) return
    try {
      const list = await pollSupportMessages(aiLastId.value, 50)
      if (list && list.length > 0) {
        const existingIds = new Set(aiMessages.value.map((m) => m.id))
        const fresh = list.filter((m) => !existingIds.has(m.id))
        if (fresh.length > 0) {
          aiMessages.value = aiMessages.value.concat(fresh)
          aiLastId.value = fresh.reduce((max, m) => (m.id > max ? m.id : max), aiLastId.value)
          scrollBottom()
        }
      }
    } catch {
      // 静默
    }
    return
  }

  if (!orderId.value) return
  try {
    const list = await listMessages(orderId.value, lastId.value, 50)
    if (list && list.length > 0) {
      messages.value = messages.value.concat(list)
      lastId.value = list.reduce((max, msg) => (msg.id > max ? msg.id : max), lastId.value)
      try {
        await markMessagesRead(orderId.value, lastId.value)
      } catch {
        // 忽略
      }
      loadMissingAttachments()
      scrollBottom()
    }
  } catch {
    // 轮询失败静默
  }
}

async function sendAiQuestion(customText?: string) {
  const text = (customText !== undefined ? customText : input.value).trim()
  if (!text || aiThinking.value) return
  if (customText === undefined) {
    input.value = ''
  }
  aiThinking.value = true
  try {
    const res = await sendSupportMessage(text, orderId.value || undefined)
    aiConversation.value = res.conversation
    const existingIds = new Set(aiMessages.value.map((m) => m.id))
    if (res.inbound && !existingIds.has(res.inbound.id)) {
      aiMessages.value.push(res.inbound)
      existingIds.add(res.inbound.id)
      if (res.inbound.id > aiLastId.value) aiLastId.value = res.inbound.id
    }
    if (res.reply && !existingIds.has(res.reply.id)) {
      aiMessages.value.push(res.reply)
      if (res.reply.id > aiLastId.value) aiLastId.value = res.reply.id
    }
    scrollBottom()
  } catch (e) {
    showError(e instanceof Error ? e.message : '发送失败')
  } finally {
    aiThinking.value = false
  }
}

function sendContextCard() {
  if (contextSent.value) return
  contextSent.value = true
  if (orderId.value) {
    void sendAiQuestion(`请帮我查询订单 NO${orderId.value} 的最新制作与物流进度`)
  } else if (productName.value) {
    void sendAiQuestion(`我想咨询款式「${productName.value}」的甲型尺寸与定制发货周期`)
  }
}

async function onToggleHandoff() {
  if (switchingHandoff.value) return
  switchingHandoff.value = true
  try {
    if (isManualHandoff.value) {
      const view = await resumeSupportAi()
      aiConversation.value = view.conversation
      aiMessages.value = view.messages || []
      aiLastId.value = aiMessages.value.reduce((max, m) => (m.id > max ? m.id : max), 0)
      uni.showToast({ title: '已恢复 24h AI 助手', icon: 'success' })
    } else {
      const view = await requestSupportHandoff('消费者在客服页点击转人工')
      aiConversation.value = view.conversation
      aiMessages.value = view.messages || []
      aiLastId.value = aiMessages.value.reduce((max, m) => (m.id > max ? m.id : max), 0)
      uni.showToast({ title: '已呼叫人工店员', icon: 'none' })
    }
    scrollBottom()
  } catch (e) {
    showError(e instanceof Error ? e.message : '操作失败')
  } finally {
    switchingHandoff.value = false
  }
}

/**
 * 一键拉起微信原生客服（企业微信 KF）或展示微信公众号智能客服引导。
 */
function openWechatNativeKf() {
  const cfg = externalChannels.value
  // #ifdef MP-WEIXIN
  if (cfg.wecomCorpId && cfg.wecomKfUrl) {
    const wxAny = (globalThis as unknown as { wx?: { openCustomerServiceChat?: (opts: unknown) => void } }).wx
    if (wxAny && typeof wxAny.openCustomerServiceChat === 'function') {
      wxAny.openCustomerServiceChat({
        extInfo: { url: cfg.wecomKfUrl },
        corpId: cfg.wecomCorpId,
        fail: () => {
          showMpModal.value = true
        }
      })
      return
    }
  }
  // #endif
  if (cfg.wecomKfUrl && /^https?:\/\//i.test(cfg.wecomKfUrl)) {
    // H5 环境下可直接打开微信客服外链
    // #ifdef H5
    window.open(cfg.wecomKfUrl, '_blank')
    return
    // #endif
  }
  showMpModal.value = true
}

function copyMpName() {
  const name = externalChannels.value.wechatMpAccountName || 'LUMI NAIL 湖湘非遗穿戴甲'
  uni.setClipboardData({
    data: name,
    success: () => {
      uni.showToast({ title: '公众号名称已复制，去微信搜索关注即可', icon: 'none' })
      showMpModal.value = false
    }
  })
}

async function onSend() {
  if (activeMode.value === 'ai') {
    await sendAiQuestion()
    return
  }
  const text = input.value.trim()
  if ((!text && pending.value.length === 0) || sending.value || uploading.value) return
  sending.value = true
  try {
    const msg = await sendMessage(
      orderId.value,
      text,
      undefined,
      pending.value.map((item) => item.fileKey)
    )
    messages.value.push(msg)
    if (msg.id > lastId.value) lastId.value = msg.id
    input.value = ''
    pending.value = []
    loadMissingAttachments()
    scrollBottom()
  } catch (e) {
    showError(e instanceof Error ? e.message : '发送失败')
  } finally {
    sending.value = false
  }
}

function scrollBottom() {
  setTimeout(() => {
    uni.pageScrollTo({ scrollTop: 999999, duration: 120 })
  }, 100)
}
</script>

<template>
  <view class="page support-page">
    <!-- 顶部客服状态栏 & 多渠道切换 -->
    <view class="card header-card">
      <view class="row" style="align-items: center; justify-content: space-between;">
        <view class="row" style="gap: 14rpx; align-items: center;">
          <view class="agent-avatar">AI</view>
          <view>
            <view class="row" style="gap: 10rpx; align-items: center;">
              <text style="font-weight: 700; font-size: 30rpx; color: #1c3520;">LUMI 24h 智能客服</text>
              <text class="status-pill" :class="{ manual: isManualHandoff }">
                {{ isManualHandoff ? '人工店员接管中' : '24h AI 实时在线' }}
              </text>
            </view>
            <view class="muted" style="font-size: 22rpx; margin-top: 4rpx;">
              {{
                isManualHandoff
                  ? '店员将在后台收件箱回复您，也可随时切回 AI 秒回'
                  : '自动查订单/物流/价格/档期 · 复杂问题一键转人工'
              }}
            </view>
          </view>
        </view>

        <view class="row" style="gap: 10rpx;">
          <button
            class="top-action-btn"
            :disabled="switchingHandoff"
            @tap="onToggleHandoff"
          >
            {{ isManualHandoff ? '恢复 AI' : '转人工' }}
          </button>
          <button class="top-action-btn wechat" @tap="openWechatNativeKf">
            公众号/微信
          </button>
        </view>
      </view>

      <!-- 当携带了 orderId 时，支持在「24h AI 智能助手」与「订单图文留言板」之间切换 -->
      <view v-if="orderId" class="mode-tabs">
        <view
          class="mode-tab"
          :class="{ active: activeMode === 'ai' }"
          @tap="activeMode = 'ai'"
        >
          ✦ 24h AI 客服（秒查进度）
        </view>
        <view
          class="mode-tab"
          :class="{ active: activeMode === 'order' }"
          @tap="activeMode = 'order'"
        >
          📷 订单美甲师留言（发图/改稿）
        </view>
      </view>
    </view>

    <!-- 上下文咨询卡片（从订单详情或商品详情进入时展示，支持一键发送咨询） -->
    <view v-if="(orderId || productName) && activeMode === 'ai' && !contextSent" class="card context-card">
      <view class="row" style="justify-content: space-between; align-items: center;">
        <view style="flex: 1; margin-right: 16rpx;">
          <view class="context-tag">{{ orderId ? '正在咨询订单' : '正在咨询款式' }}</view>
          <view style="font-weight: 600; font-size: 26rpx; margin-top: 4rpx;">
            {{ orderId ? `订单号 NO${orderId}` : productName }}
          </view>
          <view v-if="productPrice" class="muted" style="font-size: 22rpx;">参考价：{{ productPrice }}</view>
        </view>
        <button class="send-ctx-btn" @tap="sendContextCard">
          {{ orderId ? '一键查此订单进度' : '咨询该款式' }}
        </button>
      </view>
    </view>

    <!-- ==================== 模式 A：24h AI 智能客服 + 人工协同 ==================== -->
    <template v-if="activeMode === 'ai'">
      <!-- 快捷提问胶囊 -->
      <view class="quick-box">
        <view class="quick-title">常见问题一键问：</view>
        <scroll-view scroll-x class="quick-scroll" show-scrollbar="false">
          <view class="quick-list">
            <view
              v-for="q in aiQuickQuestions"
              :key="q"
              class="quick-chip"
              @tap="sendAiQuestion(q)"
            >
              {{ q }}
            </view>
          </view>
        </scroll-view>
      </view>

      <!-- AI 消息流 -->
      <view class="chat-stream">
        <template v-for="msg in aiMessages" :key="msg.id">
          <view class="msg-row" :class="{ mine: msg.direction === 'INBOUND' }">
            <view class="bubble" :class="{ 'bubble-mine': msg.direction === 'INBOUND' }">
              <view class="muted" style="margin-bottom: 6rpx; font-size: 22rpx;">
                {{
                  msg.direction === 'INBOUND'
                    ? '我'
                    : msg.evidenceSummary
                      ? 'LUMI AI 客服（已核验知识库）'
                      : 'LUMI 客服'
                }}
                · {{ formatTime(msg.sentTime || msg.receivedTime || msg.createTime) }}
              </view>
              <view class="msg-text">{{ msg.content }}</view>
            </view>
          </view>
        </template>

        <view v-if="aiThinking" class="msg-row">
          <view class="bubble">
            <view class="muted" style="font-size: 24rpx;">LUMI AI 正在为您检索门店数据与订单进度…</view>
          </view>
        </view>
      </view>
    </template>

    <!-- ==================== 模式 B：订单图文留言板（发实拍图 / 改稿） ==================== -->
    <template v-else>
      <view class="chat-stream">
        <view v-if="messages.length === 0" class="empty">
          暂无该订单的专项图文留言，您可在此上传手部实拍或改稿参考图给美甲师
        </view>

        <template v-for="msg in messages" :key="msg.id">
          <view v-if="msg.eventType" class="system-row">
            <text>{{ eventText(msg.eventType) }} · {{ formatTime(msg.createTime) }}</text>
          </view>
          <view v-else class="msg-row" :class="{ mine: msg.senderType === 'CONSUMER' }">
            <view class="bubble" :class="{ 'bubble-mine': msg.senderType === 'CONSUMER' }">
              <view class="muted" style="margin-bottom: 6rpx;">
                {{ msg.senderType === 'CONSUMER' ? '我' : '订单美甲师/店员' }} · {{ formatTime(msg.createTime) }}
              </view>
              <view v-if="keysOf(msg.id).length > 0" class="attach-list">
                <template v-for="(key, index) in keysOf(msg.id)" :key="key">
                  <image
                    v-if="attachmentSrc[`${msg.id}-${index}`]"
                    class="attach-img"
                    mode="widthFix"
                    :src="attachmentSrc[`${msg.id}-${index}`]"
                    @tap="previewAttachment(msg, index)"
                  />
                  <view v-else class="attach-slot">
                    {{ attachmentFailed[`${msg.id}-${index}`] ? '图片加载失败' : '图片加载中…' }}
                  </view>
                </template>
              </view>
              <view v-if="msg.body" class="msg-text">{{ msg.body }}</view>
            </view>
          </view>
        </template>
      </view>
    </template>

    <!-- 底部输入栏 -->
    <view class="input-bar">
      <view class="pending" v-if="activeMode === 'order' && (pending.length > 0 || uploading)">
        <view v-for="(item, index) in pending" :key="item.fileKey" class="pending-item">
          <text class="pending-name">图片{{ index + 1 }}</text>
          <text class="pending-remove" @tap="removePending(index)">移除</text>
        </view>
        <text v-if="uploading" class="muted">上传中…</text>
      </view>
      <view class="input-row">
        <view v-if="orderId" class="pick" @tap="chooseImages">发图</view>
        <input
          v-model="input"
          class="input"
          style="flex: 1; margin-right: 16rpx;"
          :placeholder="
            activeMode === 'ai'
              ? '问价格、款式、档期或输入“查我的订单”...'
              : '给订单美甲师留言或上传参考图...'
          "
          confirm-type="send"
          @confirm="onSend"
        />
        <button
          class="btn btn-primary send-btn"
          :class="{ 'btn-disabled': sending || aiThinking }"
          @tap="onSend"
        >
          {{ aiThinking ? '思考中' : '发送' }}
        </button>
      </view>
    </view>

    <!-- 微信公众号 / 微信原生客服引导弹窗 -->
    <view v-if="showMpModal" class="modal-mask" @tap="showMpModal = false">
      <view class="modal-card" @tap.stop>
        <view class="modal-title">微信公众号 & 微信客服</view>
        <view class="muted" style="font-size: 25rpx; line-height: 1.6; margin-top: 12rpx;">
          您除了在当前小程序/网页内使用 24 小时 AI 客服外，还可以关注我们的官方微信公众号：
        </view>
        <view class="mp-name-box">
          {{ externalChannels.wechatMpAccountName || 'LUMI NAIL 湖湘非遗穿戴甲' }}
        </view>
        <view class="muted" style="font-size: 23rpx; line-height: 1.5;">
          关注后直接在公众号对话框发送消息（如“价格”、“预约”、“NO+订单号”），公众号将由同一套 24 小时 AI 客服与店员为您实时解答，离线也能在微信消息列表收到推送提醒。
        </view>
        <!-- #ifdef MP-WEIXIN -->
        <button open-type="contact" class="btn btn-primary" style="margin-top: 24rpx;">
          打开微信小程序原生客服会话
        </button>
        <!-- #endif -->
        <button class="btn btn-ghost" style="margin-top: 16rpx;" @tap="copyMpName">
          复制公众号名称去微信关注
        </button>
      </view>
    </view>
  </view>
</template>

<style scoped>
.support-page {
  padding-bottom: 160rpx;
}
.header-card {
  background: linear-gradient(135deg, #eaf6e6, #ffffff);
  margin-bottom: 16rpx;
}
.agent-avatar {
  width: 76rpx;
  height: 76rpx;
  border-radius: 38rpx;
  background: linear-gradient(135deg, #4fa328, #2f7d32);
  color: #ffffff;
  font-weight: 700;
  font-size: 28rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.status-pill {
  font-size: 20rpx;
  padding: 4rpx 14rpx;
  border-radius: 20rpx;
  background: rgba(47, 125, 50, 0.14);
  color: #2f7d32;
  font-weight: 600;
}
.status-pill.manual {
  background: #fff3e0;
  color: #e65100;
}
.top-action-btn {
  margin: 0;
  padding: 0 20rpx;
  height: 56rpx;
  line-height: 56rpx;
  font-size: 22rpx;
  border-radius: 28rpx;
  background: #ffffff;
  color: #2f7d32;
  border: 1px solid rgba(47, 125, 50, 0.25);
}
.top-action-btn.wechat {
  background: #07c160;
  color: #ffffff;
  border: none;
}
.mode-tabs {
  display: flex;
  gap: 12rpx;
  margin-top: 20rpx;
  padding-top: 16rpx;
  border-top: 1px solid rgba(47, 125, 50, 0.12);
}
.mode-tab {
  flex: 1;
  text-align: center;
  padding: 12rpx 10rpx;
  border-radius: 16rpx;
  font-size: 23rpx;
  background: rgba(255, 255, 255, 0.75);
  color: #556c59;
}
.mode-tab.active {
  background: #2f7d32;
  color: #ffffff;
  font-weight: 600;
}
.context-card {
  background: #fdfaf2;
  border: 1px solid #f0e4c8;
  margin-bottom: 16rpx;
}
.context-tag {
  display: inline-block;
  font-size: 20rpx;
  color: #9c6b16;
  background: #faecd0;
  padding: 2rpx 12rpx;
  border-radius: 12rpx;
}
.send-ctx-btn {
  margin: 0;
  padding: 0 24rpx;
  height: 60rpx;
  line-height: 60rpx;
  font-size: 24rpx;
  border-radius: 30rpx;
  background: #2f7d32;
  color: #ffffff;
}
.quick-box {
  margin-bottom: 20rpx;
}
.quick-title {
  font-size: 22rpx;
  color: #7c8b82;
  margin-bottom: 10rpx;
}
.quick-scroll {
  width: 100%;
  white-space: nowrap;
}
.quick-list {
  display: inline-flex;
  gap: 12rpx;
  padding-bottom: 6rpx;
}
.quick-chip {
  display: inline-block;
  padding: 10rpx 22rpx;
  border-radius: 28rpx;
  background: #ffffff;
  color: #2f7d32;
  font-size: 24rpx;
  border: 1px solid rgba(47, 125, 50, 0.2);
}
.chat-stream {
  padding-bottom: 20rpx;
}
.msg-row {
  display: flex;
  margin-bottom: 20rpx;
}
.msg-row.mine {
  justify-content: flex-end;
}
.bubble {
  max-width: 82%;
  background: #ffffff;
  border-radius: 18rpx;
  padding: 18rpx 22rpx;
  box-sizing: border-box;
  box-shadow: 0 4rpx 12rpx rgba(0, 0, 0, 0.03);
}
.bubble-mine {
  background: #e3f3df;
}
.msg-text {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.55;
  font-size: 27rpx;
  color: #222;
}
.system-row {
  display: flex;
  justify-content: center;
  margin-bottom: 20rpx;
}
.system-row text {
  padding: 6rpx 20rpx;
  border-radius: 20rpx;
  background: #eceef1;
  color: #8a8f99;
  font-size: 22rpx;
}
.attach-list {
  display: flex;
  flex-direction: column;
  margin-bottom: 8rpx;
}
.attach-img {
  width: 360rpx;
  border-radius: 12rpx;
  margin-bottom: 8rpx;
}
.attach-slot {
  width: 360rpx;
  height: 200rpx;
  border-radius: 12rpx;
  margin-bottom: 8rpx;
  background: #eceef1;
  color: #8a8f99;
  font-size: 24rpx;
  display: flex;
  align-items: center;
  justify-content: center;
}
.input-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  background: #ffffff;
  padding: 16rpx 24rpx;
  box-shadow: 0 -4rpx 20rpx rgba(0, 0, 0, 0.05);
  z-index: 50;
}
.input-row {
  display: flex;
  align-items: center;
}
.pick {
  padding: 0 22rpx;
  margin-right: 12rpx;
  height: 68rpx;
  line-height: 68rpx;
  border-radius: 34rpx;
  background: #f0f5ef;
  color: #2f7d32;
  font-size: 26rpx;
  font-weight: 600;
}
.send-btn {
  width: auto;
  padding: 0 32rpx;
  margin: 0;
  height: 68rpx;
  line-height: 68rpx;
  border-radius: 34rpx;
}
.pending {
  display: flex;
  align-items: center;
  padding-bottom: 12rpx;
}
.pending-item {
  display: flex;
  align-items: center;
  padding: 6rpx 16rpx;
  margin-right: 12rpx;
  border-radius: 24rpx;
  background: #f4f6f8;
  font-size: 24rpx;
}
.pending-name {
  color: #4a4f57;
}
.pending-remove {
  margin-left: 12rpx;
  color: #d9534f;
}
.modal-mask {
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.48);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 120;
  padding: 40rpx;
}
.modal-card {
  width: 100%;
  max-width: 600rpx;
  background: #ffffff;
  border-radius: 24rpx;
  padding: 36rpx 32rpx;
}
.modal-title {
  font-size: 32rpx;
  font-weight: 700;
  color: #1c3520;
}
.mp-name-box {
  margin: 20rpx 0;
  padding: 20rpx;
  border-radius: 16rpx;
  background: #f0f7ee;
  color: #2f7d32;
  font-weight: 700;
  font-size: 28rpx;
  text-align: center;
}
</style>
