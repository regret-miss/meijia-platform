<script setup lang="ts">
/* eslint-disable vue/html-closing-bracket-newline, vue/multiline-html-element-content-newline */
import type { TableColumnsType } from 'ant-design-vue';

import type {
  ChannelMessage,
  Conversation,
  HandoffTask,
  NailId,
} from '#/api/nail';
import type { User } from '#/api/system/user/model';

import { computed, onMounted, onUnmounted, ref, watch } from 'vue';

import { Page } from '@vben/common-ui';

import {
  CheckOutlined,
  EyeOutlined,
  ReloadOutlined,
  SendOutlined,
  UserSwitchOutlined,
} from '@ant-design/icons-vue';
import {
  Alert as AAlert,
  Button as AButton,
  Descriptions as ADescriptions,
  DescriptionsItem as ADescriptionsItem,
  Drawer as ADrawer,
  Empty as AEmpty,
  Form as AForm,
  FormItem as AFormItem,
  Modal as AModal,
  Pagination as APagination,
  Select as ASelect,
  Skeleton as ASkeleton,
  Space as ASpace,
  Table as ATable,
  TabPane as ATabPane,
  Tabs as ATabs,
  Textarea as ATextarea,
  Tooltip as ATooltip,
  message,
} from 'ant-design-vue';
import dayjs from 'dayjs';

import { nailApi } from '#/api/nail';
import { userList } from '#/api/system/user';

import { formatDateTime, safeJson, statusLabel } from '../_shared/format';
import { sameId } from '../_shared/ids';
import { channelOptions, nailOptionLabel } from '../_shared/options';
import { runIdempotent } from '../_shared/request-ids';
import { useLatestRequest } from '../_shared/use-latest-request';
import { usePagedList } from '../_shared/use-paged-list';
import NailDetailSection from '../components/detail-section.vue';
import NailPageHeader from '../components/page-header.vue';
import StatusTag from '../components/status-tag.vue';
import AppointmentDraftPanel from './appointment-draft-panel.vue';

const activeTab = ref('conversations');
const conversationStatusOptions = [
  'AI_ACTIVE',
  'HANDOFF',
  'MANUAL_ACTIVE',
  'CLOSED',
].map((value) => ({ label: statusLabel(value), value }));
const handoffStatusOptions = ['OPEN', 'ASSIGNED', 'RESOLVED'].map((value) => ({
  label: statusLabel(value),
  value,
}));
const handoffColumns: TableColumnsType<HandoffTask> = [
  { title: '任务 ID', dataIndex: 'id', width: 110 },
  { title: '会话 ID', dataIndex: 'conversationId', width: 110 },
  { title: '触发类型', dataIndex: 'triggerType', width: 130 },
  { title: '原因', dataIndex: 'reason' },
  { title: '处理人', dataIndex: 'assigneeId', width: 120 },
  { title: '状态', dataIndex: 'status', width: 100 },
  { title: '创建时间', dataIndex: 'createTime', width: 170 },
  { title: '操作', key: 'action', fixed: 'right', width: 180 },
];

const {
  changePage: changeConversationPage,
  load: loadConversations,
  loading: conversationLoading,
  pagination: conversationPagination,
  query: conversationQuery,
  reset: resetConversations,
  rows: conversations,
  search: searchConversations,
} = usePagedList(nailApi.conversationList, {
  channelCode: undefined as string | undefined,
  status: undefined as string | undefined,
});

const {
  changePage: changeHandoffPage,
  load: loadHandoffs,
  loading: handoffLoading,
  pagination: handoffPagination,
  query: handoffQuery,
  reset: resetHandoffs,
  rows: handoffs,
  search: searchHandoffs,
} = usePagedList(nailApi.handoffList, {
  assigneeId: undefined as NailId | undefined,
  status: undefined as string | undefined,
  triggerType: undefined as string | undefined,
});

const selected = ref<Conversation>();
const timeline = ref<ChannelMessage[]>([]);
const timelineLoading = ref(false);
const replyContent = ref('');
const replySending = ref(false);
const beginTimelineRequest = useLatestRequest();

// ---------- 收件箱列表 ----------
function initialOf(record: Conversation) {
  const name = record.nickname?.trim() || '客';
  return name.slice(0, 1).toUpperCase();
}

/** 收件箱只展示相对时间，绝对时间放在 title 里，避免列表里出现两套时间格式。 */
function relativeTime(value?: string) {
  const at = dayjs(value);
  if (!value || !at.isValid()) return '-';
  const minutes = dayjs().diff(at, 'minute');
  if (minutes < 1) return '刚刚';
  if (minutes < 60) return `${minutes} 分钟前`;
  const hours = dayjs().diff(at, 'hour');
  if (hours < 24) return `${hours} 小时前`;
  const days = dayjs().diff(at, 'day');
  if (days < 7) return `${days} 天前`;
  return at.format('MM-DD HH:mm');
}

// ---------- 会话线程 ----------
function dayLabel(at: dayjs.Dayjs) {
  const today = dayjs().startOf('day');
  if (at.isSame(today, 'day')) return '今天';
  if (at.isSame(today.subtract(1, 'day'), 'day')) return '昨天';
  return at.format('YYYY-MM-DD');
}

/** 后端按时间升序返回消息；这里按自然日插入分隔条，长会话才不会变成一坨。 */
const timelineItems = computed(() => {
  const items: {
    key: string;
    label?: string;
    message?: ChannelMessage;
  }[] = [];
  let lastDay = '';
  for (const item of timeline.value) {
    const at = dayjs(item.sentTime || item.receivedTime || item.createTime);
    const day = at.isValid() ? at.format('YYYY-MM-DD') : '';
    if (day && day !== lastDay) {
      lastDay = day;
      items.push({ key: `day-${day}`, label: dayLabel(at) });
    }
    items.push({ key: `msg-${item.id}`, message: item });
  }
  return items;
});

function messageTime(item: ChannelMessage) {
  const at = dayjs(item.sentTime || item.receivedTime || item.createTime);
  return at.isValid() ? at.format('HH:mm') : '-';
}

async function selectConversation(record: Conversation) {
  const isCurrent = beginTimelineRequest();
  if (!sameId(selected.value?.id, record.id)) replyContent.value = '';
  selected.value = record;
  timeline.value = [];
  timelineLoading.value = true;
  try {
    const result = await nailApi.conversationMessages(record.id);
    if (isCurrent()) timeline.value = result;
  } catch {
    // The global interceptor reports failures; never show another customer's history.
  } finally {
    if (isCurrent()) timelineLoading.value = false;
  }
}

watch(conversations, (items) => {
  const stillListed = items.some((item) => sameId(item.id, selected.value?.id));
  if (!stillListed && items.length > 0) selectConversation(items[0]!);
});

function onConversationPageChange(current: number, pageSize: number) {
  return changeConversationPage({ current, pageSize });
}

async function sendReply() {
  if (replySending.value) return;
  if (!selected.value) {
    message.warning('请先选择一个会话');
    return;
  }
  if (!replyContent.value.trim()) {
    message.warning('请输入回复内容');
    return;
  }
  const target = selected.value;
  const content = replyContent.value.trim();
  const lastInbound = [...timeline.value]
    .reverse()
    .find((item) => item.direction === 'INBOUND');
  if (!lastInbound) {
    message.warning('当前会话没有客户消息，无法回复');
    return;
  }
  replySending.value = true;
  try {
    await runIdempotent(
      `conversation:reply:${target.id}:${content}`,
      (requestId) =>
        nailApi.conversationReply(
          target.id,
          content,
          requestId,
          lastInbound.id,
        ),
    );
    if (sameId(selected.value?.id, target.id)) {
      if (replyContent.value.trim() === content) replyContent.value = '';
      await selectConversation(selected.value!);
    }
    await loadConversations();
  } finally {
    replySending.value = false;
  }
}

const users = ref<User[]>([]);
const userOptions = computed(() =>
  users.value.map((item) => ({
    label: item.nickName || item.userName,
    value: item.userId,
  })),
);
const actionOpen = ref(false);
const actionMode = ref<'assign' | 'resolve'>('assign');
const currentHandoff = ref<HandoffTask>();
const assigneeId = ref<NailId>();
const resolutionNote = ref('');
const actionSaving = ref(false);
const evidenceOpen = ref(false);
const evidence = ref<HandoffTask>();

const draftOpen = ref(false);

function openDraft() {
  if (!selected.value) {
    message.warning('请先选择一个会话');
    return;
  }
  draftOpen.value = true;
}

const stateOpen = ref(false);
const stateMode = ref<'close' | 'resume-ai'>('resume-ai');
const stateReason = ref('');
const stateSaving = ref(false);
const stateTarget = ref<Conversation>();

const canResumeAi = computed(() =>
  ['HANDOFF', 'MANUAL_ACTIVE'].includes(selected.value?.status ?? ''),
);
const canClose = computed(
  () => selected.value?.status && selected.value.status !== 'CLOSED',
);
/** 转人工后 AI 已停止自动回复，线程顶部需要一条明确的接管提示。 */
const handoffActive = computed(() =>
  ['HANDOFF', 'MANUAL_ACTIVE'].includes(selected.value?.status ?? ''),
);

function openStateAction(mode: 'close' | 'resume-ai') {
  if (!selected.value) {
    message.warning('请先选择一个会话');
    return;
  }
  stateMode.value = mode;
  stateTarget.value = selected.value;
  stateReason.value = '';
  stateOpen.value = true;
}

async function saveStateAction() {
  if (!stateTarget.value || stateSaving.value) return;
  if (!stateReason.value.trim()) {
    message.warning('请填写操作原因');
    return;
  }
  const target = stateTarget.value;
  const mode = stateMode.value;
  const reason = stateReason.value.trim();
  stateSaving.value = true;
  try {
    await runIdempotent(
      `conversation:${mode}:${target.id}:${reason}`,
      (requestId) =>
        mode === 'resume-ai'
          ? nailApi.conversationResume(target.id, reason, requestId)
          : nailApi.conversationClose(target.id, reason, requestId),
    );
    stateOpen.value = false;
    if (sameId(selected.value?.id, target.id)) {
      const updated = await nailApi.conversationGet(target.id);
      if (sameId(selected.value?.id, target.id))
        await selectConversation(updated);
    }
    await loadConversations();
    if (mode === 'resume-ai') {
      await loadHandoffs();
    }
  } finally {
    stateSaving.value = false;
  }
}

function openAction(record: HandoffTask, mode: 'assign' | 'resolve') {
  currentHandoff.value = record;
  actionMode.value = mode;
  assigneeId.value = record.assigneeId;
  resolutionNote.value = '';
  actionOpen.value = true;
}

async function saveAction() {
  if (!currentHandoff.value) return;
  if (actionMode.value === 'assign' && !assigneeId.value) {
    message.warning('请选择处理人');
    return;
  }
  if (actionMode.value === 'resolve' && !resolutionNote.value.trim()) {
    message.warning('请填写处理结果');
    return;
  }
  actionSaving.value = true;
  try {
    if (actionMode.value === 'assign' && assigneeId.value) {
      await nailApi.handoffAssign(currentHandoff.value.id, assigneeId.value);
    } else if (actionMode.value === 'resolve' && resolutionNote.value.trim()) {
      await nailApi.handoffResolve(
        currentHandoff.value.id,
        resolutionNote.value.trim(),
      );
    }
    actionOpen.value = false;
    await Promise.all([loadHandoffs(), loadConversations()]);
  } finally {
    actionSaving.value = false;
  }
}

function showEvidence(record: HandoffTask) {
  evidence.value = record;
  evidenceOpen.value = true;
}

let autoPollTimer: ReturnType<typeof setInterval> | undefined;

async function silentRefreshInbox() {
  if (
    document.hidden ||
    replySending.value ||
    stateSaving.value ||
    actionSaving.value
  ) {
    return;
  }
  try {
    if (activeTab.value === 'conversations') {
      await loadConversations();
      if (selected.value) {
        const latest = await nailApi.conversationTimeline(selected.value.id);
        if (latest.length !== timeline.value.length) {
          timeline.value = latest;
        }
      }
    } else {
      await loadHandoffs();
    }
  } catch {
    // 后台静默轮询失败不弹窗打扰店员
  }
}

onMounted(async () => {
  const result = await userList({ pageNum: 1, pageSize: 100, status: '0' });
  users.value = result.rows;
  autoPollTimer = setInterval(silentRefreshInbox, 10_000);
});

onUnmounted(() => {
  if (autoPollTimer) {
    clearInterval(autoPollTimer);
    autoPollTimer = undefined;
  }
});
</script>

<template>
  <Page>
    <div class="nail-list-page reception-page">
      <NailPageHeader
        title="接待收件箱"
        description="处理跨渠道会话、人工回复和 AI 转人工任务。"
      >
        <template #actions>
          <ATooltip title="刷新当前视图">
            <AButton
              :loading="conversationLoading || handoffLoading"
              @click="
                activeTab === 'conversations'
                  ? loadConversations()
                  : loadHandoffs()
              "
            >
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
        </template>
      </NailPageHeader>

      <ATabs v-model:active-key="activeTab">
        <ATabPane key="conversations" tab="会话处理">
          <div class="conversation-layout">
            <section class="inbox-panel">
              <AForm
                class="filter-form nail-filter-bar"
                layout="inline"
                :model="conversationQuery"
                @finish="searchConversations"
              >
                <AFormItem>
                  <ASelect
                    v-model:value="conversationQuery.channelCode"
                    allow-clear
                    placeholder="全部渠道"
                    style="width: 120px"
                    :options="channelOptions"
                  />
                </AFormItem>
                <AFormItem>
                  <ASelect
                    v-model:value="conversationQuery.status"
                    allow-clear
                    placeholder="全部状态"
                    style="width: 130px"
                    :options="conversationStatusOptions"
                  />
                </AFormItem>
                <AFormItem>
                  <ASpace>
                    <AButton type="primary" html-type="submit">查询</AButton
                    ><AButton @click="resetConversations"> 重置 </AButton>
                  </ASpace>
                </AFormItem>
              </AForm>

              <div class="inbox-scroll">
                <ASkeleton
                  v-if="conversationLoading && conversations.length === 0"
                  active
                  :paragraph="{ rows: 6 }"
                />
                <template v-else>
                  <button
                    v-for="item in conversations"
                    :key="item.id"
                    class="inbox-card"
                    :class="{ 'is-active': sameId(item.id, selected?.id) }"
                    type="button"
                    @click="selectConversation(item)"
                  >
                    <span class="inbox-avatar">{{ initialOf(item) }}</span>
                    <span class="inbox-main">
                      <span class="inbox-top">
                        <span class="inbox-name">{{
                          item.nickname || '渠道客户'
                        }}</span>
                        <span
                          class="inbox-time"
                          :title="formatDateTime(item.lastMessageTime)"
                          >{{ relativeTime(item.lastMessageTime) }}</span
                        >
                      </span>
                      <span class="inbox-meta">
                        <span class="inbox-channel">{{
                          nailOptionLabel(item.channelCode)
                        }}</span>
                        <StatusTag :status="item.status" />
                        <span
                          v-if="item.unresolvedCount > 0"
                          class="inbox-badge"
                          >{{ item.unresolvedCount }} 条待跟进</span
                        >
                      </span>
                    </span>
                  </button>
                  <AEmpty
                    v-if="conversations.length === 0"
                    description="没有符合条件的会话"
                  />
                </template>
              </div>

              <APagination
                :current="conversationPagination.current"
                :page-size="conversationPagination.pageSize"
                :total="conversationPagination.total"
                :show-size-changer="conversationPagination.showSizeChanger"
                :show-total="conversationPagination.showTotal"
                :page-size-options="[10, 20, 50]"
                size="small"
                @change="onConversationPageChange"
              />
            </section>

            <section class="timeline-panel">
              <div v-if="selected" class="timeline-header">
                <div class="timeline-identity">
                  <span class="timeline-avatar">{{ initialOf(selected) }}</span>
                  <div class="timeline-identity-text">
                    <div class="timeline-name">
                      {{ selected.nickname || '渠道客户' }}
                    </div>
                    <div class="timeline-sub">
                      {{ nailOptionLabel(selected.channelCode) }} ·
                      {{ selected.externalUserId }}
                    </div>
                  </div>
                </div>
                <div class="timeline-actions">
                  <StatusTag :status="selected.status" />
                  <ASpace :size="4">
                    <AButton
                      size="small"
                      type="link"
                      v-access:code="['nail:appointment-draft:query']"
                      @click="openDraft"
                    >
                      预约草稿
                    </AButton>
                    <AButton
                      v-if="canResumeAi"
                      size="small"
                      type="link"
                      v-access:code="['nail:conversation:resume']"
                      @click="openStateAction('resume-ai')"
                    >
                      恢复 AI
                    </AButton>
                    <AButton
                      v-if="canClose"
                      size="small"
                      type="link"
                      danger
                      v-access:code="['nail:conversation:close']"
                      @click="openStateAction('close')"
                    >
                      关闭会话
                    </AButton>
                  </ASpace>
                </div>
              </div>

              <div v-if="selected && handoffActive" class="handoff-notice">
                <UserSwitchOutlined />
                <span
                  >该会话已转人工接管，AI 暂停自动回复；处理完成后可「恢复
                  AI」。</span
                >
              </div>

              <div class="timeline-body">
                <div v-if="selected" class="timeline">
                  <ASkeleton
                    v-if="timelineLoading && timeline.length === 0"
                    active
                    :paragraph="{ rows: 5 }"
                  />
                  <template v-else>
                    <template v-for="item in timelineItems" :key="item.key">
                      <div v-if="item.label" class="timeline-date">
                        {{ item.label }}
                      </div>
                      <article
                        v-else-if="item.message"
                        class="message"
                        :class="item.message.direction.toLowerCase()"
                      >
                        <span class="message-avatar">{{
                          item.message.direction === 'INBOUND'
                            ? initialOf(selected)
                            : '店'
                        }}</span>
                        <div class="message-body">
                          <div class="message-bubble">
                            {{ item.message.content }}
                          </div>
                          <footer>
                            <span>{{
                              item.message.direction === 'INBOUND'
                                ? '客户'
                                : '门店'
                            }}</span>
                            <span>{{ messageTime(item.message) }}</span>
                            <StatusTag
                              v-if="item.message.processedStatus !== 'SENT'"
                              :status="item.message.processedStatus"
                            />
                          </footer>
                        </div>
                      </article>
                    </template>
                    <AEmpty
                      v-if="timeline.length === 0"
                      description="暂无消息记录"
                    />
                  </template>
                </div>
                <AEmpty v-else description="请选择左侧会话开始处理" />
              </div>

              <div v-if="selected" class="reply-box">
                <ATextarea
                  v-model:value="replyContent"
                  :maxlength="4000"
                  :rows="3"
                  show-count
                  placeholder="输入回复内容，回复会以门店身份发送给客户"
                  @keydown.ctrl.enter="sendReply"
                />
                <div class="reply-actions">
                  <span class="reply-hint"
                    ><kbd>Ctrl</kbd> + <kbd>Enter</kbd> 快速发送</span
                  >
                  <AButton
                    type="primary"
                    :disabled="!replyContent.trim()"
                    :loading="replySending"
                    v-access:code="['nail:conversation:reply']"
                    @click="sendReply"
                  >
                    <template #icon><SendOutlined /></template>发送回复
                  </AButton>
                </div>
              </div>
            </section>
          </div>
        </ATabPane>

        <ATabPane key="handoffs" tab="人工待办">
          <div class="handoff-panel">
            <AForm
              class="filter-form nail-filter-bar"
              layout="inline"
              :model="handoffQuery"
              @finish="searchHandoffs"
            >
              <AFormItem label="状态">
                <ASelect
                  v-model:value="handoffQuery.status"
                  allow-clear
                  placeholder="全部"
                  style="width: 130px"
                  :options="handoffStatusOptions"
                />
              </AFormItem>
              <AFormItem label="处理人">
                <ASelect
                  v-model:value="handoffQuery.assigneeId"
                  allow-clear
                  show-search
                  option-filter-prop="label"
                  placeholder="全部"
                  style="width: 150px"
                  :options="userOptions"
                />
              </AFormItem>
              <AFormItem>
                <ASpace>
                  <AButton type="primary" html-type="submit">查询</AButton
                  ><AButton @click="resetHandoffs">重置</AButton>
                </ASpace>
              </AFormItem>
            </AForm>
            <ATable
              :columns="handoffColumns"
              :data-source="handoffs"
              :loading="handoffLoading"
              :pagination="handoffPagination"
              row-key="id"
              :scroll="{ x: 1150 }"
              @change="changeHandoffPage"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.dataIndex === 'assigneeId'">
                  {{
                    users.find((item) => sameId(item.userId, record.assigneeId))
                      ?.nickName ??
                    record.assigneeId ??
                    '-'
                  }}
                </template>
                <template v-else-if="column.dataIndex === 'status'">
                  <StatusTag :status="record.status" />
                </template>
                <template v-else-if="column.key === 'action'">
                  <ASpace :size="2">
                    <ATooltip title="查看证据">
                      <AButton
                        type="text"
                        v-access:code="['nail:handoff:query']"
                        @click="showEvidence(record as HandoffTask)"
                      >
                        <template #icon><EyeOutlined /></template>
                      </AButton>
                    </ATooltip>
                    <AButton
                      v-if="record.status === 'OPEN'"
                      size="small"
                      type="link"
                      v-access:code="['nail:handoff:assign']"
                      @click="openAction(record as HandoffTask, 'assign')"
                    >
                      <template #icon><UserSwitchOutlined /></template>分配
                    </AButton>
                    <AButton
                      v-if="['OPEN', 'ASSIGNED'].includes(record.status)"
                      size="small"
                      type="link"
                      v-access:code="['nail:handoff:resolve']"
                      @click="openAction(record as HandoffTask, 'resolve')"
                    >
                      <template #icon><CheckOutlined /></template>结案
                    </AButton>
                  </ASpace>
                </template>
              </template>
            </ATable>
          </div>
        </ATabPane>
      </ATabs>
    </div>

    <AModal
      v-model:open="actionOpen"
      :confirm-loading="actionSaving"
      :title="actionMode === 'assign' ? '分配人工接管' : '完成接管任务'"
      @ok="saveAction"
    >
      <AForm layout="vertical">
        <AFormItem v-if="actionMode === 'assign'" label="处理人" required>
          <ASelect
            v-model:value="assigneeId"
            show-search
            option-filter-prop="label"
            :options="userOptions"
          />
        </AFormItem>
        <AFormItem v-else label="处理结果" required>
          <ATextarea
            v-model:value="resolutionNote"
            :maxlength="500"
            :rows="5"
          />
        </AFormItem>
      </AForm>
    </AModal>

    <AModal
      v-model:open="stateOpen"
      :confirm-loading="stateSaving"
      :title="stateMode === 'resume-ai' ? '恢复 AI 接待' : '关闭会话'"
      @ok="saveStateAction"
    >
      <AForm layout="vertical">
        <AFormItem label="操作原因" required>
          <ATextarea
            v-model:value="stateReason"
            :maxlength="500"
            :rows="4"
            :placeholder="
              stateMode === 'resume-ai'
                ? '例如：客户问题已由店员处理完毕，恢复 AI 接待'
                : '例如：客户明确表示不再咨询，关闭会话'
            "
          />
        </AFormItem>
        <AAlert
          v-if="stateMode === 'resume-ai'"
          message="恢复后，客户的下一条消息才会重新进入 AI 接待；本次操作会记录审计。"
          show-icon
          type="info"
        />
      </AForm>
    </AModal>

    <ADrawer
      v-model:open="evidenceOpen"
      title="接管证据"
      width="min(720px, 94vw)"
    >
      <template v-if="evidence">
        <NailDetailSection title="触发信息">
          <ADescriptions bordered :column="1" size="small">
            <ADescriptionsItem label="触发类型">
              {{ evidence.triggerType }} </ADescriptionsItem
            ><ADescriptionsItem label="原因">
              {{ evidence.reason }} </ADescriptionsItem
            ><ADescriptionsItem label="状态">
              <StatusTag :status="evidence.status" /> </ADescriptionsItem
            ><ADescriptionsItem label="处理结果">
              {{ evidence.resolutionNote || '-' }}
            </ADescriptionsItem>
          </ADescriptions>
        </NailDetailSection>
        <NailDetailSection title="摘要">
          <pre>{{ safeJson(evidence.summaryJson) }}</pre>
        </NailDetailSection>
        <NailDetailSection title="最近消息">
          <pre>{{ safeJson(evidence.recentMessagesJson) }}</pre>
        </NailDetailSection>
        <NailDetailSection title="工具轨迹">
          <pre>{{ safeJson(evidence.toolsJson) }}</pre>
        </NailDetailSection>
      </template>
    </ADrawer>

    <ADrawer v-model:open="draftOpen" title="预约草稿" width="min(680px, 94vw)">
      <AppointmentDraftPanel
        v-if="draftOpen && selected"
        :conversation-id="selected.id"
      />
    </ADrawer>
  </Page>
</template>

<style scoped>
.conversation-layout {
  display: grid;
  grid-template-columns: minmax(340px, 0.8fr) minmax(420px, 1.2fr);
  align-items: start;
  gap: var(--nail-page-gap);
}

/* ---------- 左栏：收件箱 ---------- */
.inbox-panel {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: var(--nail-space-3);
}

.inbox-scroll {
  display: grid;
  max-height: 560px;
  min-height: 240px;
  align-content: start;
  gap: var(--nail-space-1);
  overflow-y: auto;
  padding-right: var(--nail-space-1);
}

/* 收件箱行按 44px 级密度排布：头像收到 30px，行距收到 6px。 */
.inbox-card {
  display: grid;
  grid-template-columns: 30px minmax(0, 1fr);
  align-items: center;
  gap: var(--nail-space-3);
  margin: 0;
  padding: var(--nail-space-2) var(--nail-space-3);
  border: 1px solid transparent;
  border-radius: var(--nail-radius-sm);
  background: transparent;
  color: inherit;
  cursor: pointer;
  font: inherit;
  text-align: left;
  transition:
    border-color 140ms ease,
    background-color 140ms ease;
}

.inbox-card:hover {
  background: var(--nail-surface-sunken);
}

.inbox-card:focus-visible {
  outline: 2px solid var(--nail-accent);
  outline-offset: 1px;
}

/* 选中靠描边与底色表达：色条会把列表读成「带标记的表」，与控制台语义不符。 */
.inbox-card.is-active {
  border-color: var(--nail-accent-line);
  background: var(--nail-accent-soft);
}

.inbox-card.is-active .inbox-name {
  color: var(--nail-accent-strong);
}

.inbox-avatar {
  display: grid;
  width: 30px;
  height: 30px;
  place-items: center;
  border-radius: 50%;
  background: var(--nail-accent-soft);
  color: var(--nail-accent-strong);
  font-size: var(--nail-font-sm);
  font-weight: var(--nail-weight-strong);
}

.inbox-main {
  display: grid;
  min-width: 0;
  gap: 3px;
}

.inbox-top {
  display: flex;
  min-width: 0;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--nail-space-2);
}

.inbox-name {
  overflow: hidden;
  color: var(--nail-text);
  font-size: var(--nail-font-base);
  font-weight: var(--nail-weight-strong);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.inbox-time {
  flex: none;
  color: var(--nail-text-muted);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}

.inbox-meta {
  display: flex;
  min-width: 0;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.inbox-channel {
  padding: 1px 7px;
  border: 1px solid var(--nail-border);
  border-radius: 999px;
  color: var(--nail-text-muted);
  font-size: 11px;
}

.inbox-badge {
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--nail-accent);
  color: #fff;
  font-size: 11px;
  font-weight: 640;
  font-variant-numeric: tabular-nums;
}

.inbox-panel :deep(.ant-pagination) {
  margin: 4px 0 0;
}

/* ---------- 右栏：会话线程 ---------- */
.timeline-panel {
  display: flex;
  min-width: 0;
  min-height: 620px;
  flex-direction: column;
  gap: var(--nail-space-3);
  padding: var(--nail-space-4);
  border: 1px solid var(--nail-border);
  border-radius: var(--nail-radius-md);
  background: var(--nail-surface-raised);
  box-shadow: var(--nail-shadow);
}

.timeline-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--nail-space-3);
  padding-bottom: var(--nail-space-3);
  border-bottom: 1px solid var(--nail-split);
}

.timeline-identity {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: var(--nail-space-2);
}

.timeline-identity-text {
  min-width: 0;
}

.timeline-avatar {
  display: grid;
  width: 32px;
  height: 32px;
  flex: none;
  place-items: center;
  border-radius: 50%;
  background: var(--nail-accent-soft);
  color: var(--nail-accent-strong);
  font-size: var(--nail-font-base);
  font-weight: var(--nail-weight-strong);
}

.timeline-name {
  color: var(--nail-text);
  font-size: var(--nail-font-md);
  font-weight: var(--nail-weight-strong);
}

.timeline-sub {
  overflow: hidden;
  margin-top: 1px;
  color: var(--nail-text-muted);
  font-size: var(--nail-font-micro);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.timeline-actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: var(--nail-space-2);
}

.handoff-notice {
  display: flex;
  align-items: center;
  gap: var(--nail-space-2);
  padding: var(--nail-space-2) var(--nail-space-3);
  border: 1px solid color-mix(in srgb, var(--nail-warn) 34%, var(--nail-border));
  border-radius: var(--nail-radius-sm);
  background: color-mix(in srgb, var(--nail-warn) 9%, transparent);
  color: var(--nail-text);
  font-size: var(--nail-font-sm);
  line-height: var(--nail-leading-base);
}

.timeline-body {
  display: flex;
  min-height: 0;
  flex: 1;
  flex-direction: column;
}

.timeline-body .timeline {
  height: 100%;
}

.reply-box {
  display: grid;
  gap: var(--nail-space-2);
  padding-top: var(--nail-space-3);
  border-top: 1px solid var(--nail-split);
}

.reply-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--nail-space-3);
}

.reply-hint {
  color: var(--nail-text-muted);
  font-size: var(--nail-font-micro);
}

.reply-hint kbd {
  padding: 1px 5px;
  border: 1px solid var(--nail-border);
  border-radius: var(--nail-radius-sm);
  background: var(--nail-surface-sunken);
  font-family: inherit;
  font-size: var(--nail-font-micro);
}

.handoff-panel {
  display: grid;
  gap: var(--nail-space-3);
  padding-top: 0;
}

pre {
  max-height: 280px;
  overflow: auto;
  padding: 12px;
  border: 1px solid var(--nail-border);
  border-radius: var(--nail-radius-sm);
  background: var(--nail-canvas);
  font-size: 12px;
  white-space: pre-wrap;
}

@media (max-width: 1100px) {
  .conversation-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .inbox-scroll {
    max-height: 420px;
  }
}

@media (max-width: 640px) {
  .timeline-panel {
    min-height: 0;
    padding: 14px;
  }

  .timeline-header {
    flex-direction: column;
    align-items: stretch;
  }

  .timeline-actions {
    justify-content: space-between;
  }

  .reply-actions {
    flex-direction: column-reverse;
    align-items: stretch;
  }

  .filter-form {
    display: grid;
    width: 100%;
    max-width: 100%;
    grid-template-columns: minmax(0, 1fr);
    gap: 10px;
  }

  .filter-form :deep(.ant-form-item) {
    min-width: 0;
    margin: 0;
  }

  .filter-form :deep(.ant-form-item-control),
  .filter-form :deep(.ant-form-item-control-input),
  .filter-form :deep(.ant-form-item-control-input-content),
  .filter-form :deep(.ant-select) {
    width: 100% !important;
    min-width: 0;
  }
}
</style>
