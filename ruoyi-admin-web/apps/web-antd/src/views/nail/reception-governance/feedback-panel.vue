<script setup lang="ts">
import type {
  FeedbackResolutionAction,
  FeedbackRootCause,
  ReceptionFeedbackVo,
  ReceptionRegressionCaseVo,
} from '#/api/nail/reception-governance';

import { computed, ref } from 'vue';

import {
  Alert,
  Button,
  Descriptions,
  Input,
  message,
  Select,
  Space,
  Tag,
  Textarea,
} from 'ant-design-vue';

import { receptionGovernanceApi } from '#/api/nail/reception-governance';

import { safeJson, statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import NailDetailSection from '../components/detail-section.vue';

const emit = defineEmits<{ recorded: [] }>();

const ROOT_CAUSE_OPTIONS: { label: string; value: FeedbackRootCause }[] = [
  { label: '规则问题', value: 'RULE' },
  { label: '知识问题', value: 'KNOWLEDGE' },
  { label: '检索问题', value: 'RETRIEVAL' },
  { label: '模型问题', value: 'MODEL' },
  { label: '工具问题', value: 'TOOL' },
  { label: '上下文问题', value: 'CONTEXT' },
  { label: '渠道问题', value: 'CHANNEL' },
];

const RESOLUTION_ACTION_OPTIONS: {
  label: string;
  value: FeedbackResolutionAction;
}[] = [
  { label: '更新规则', value: 'UPDATE_RULE' },
  { label: '更新知识', value: 'UPDATE_KNOWLEDGE' },
  { label: '调整阈值', value: 'ADJUST_THRESHOLD' },
  { label: '补充测试用例', value: 'ADD_TEST' },
  { label: '转人工', value: 'HANDOFF' },
  { label: '不修改', value: 'NO_CHANGE' },
];

// ---------- 记录修正 ----------
const recordRunId = ref('');
const correctedReply = ref('');
const reasonCategory = ref('');
const rootCause = ref<FeedbackRootCause>();
const resolutionAction = ref<FeedbackResolutionAction>();
const note = ref('');
const recording = ref(false);

async function submitRecord() {
  const runIdValue = recordRunId.value.trim();
  const corrected = correctedReply.value.trim();
  const category = reasonCategory.value.trim();
  if (!runIdValue) {
    message.warning('请填写运行 ID');
    return;
  }
  if (!corrected) {
    message.warning('请填写修正后的回复');
    return;
  }
  if (!category) {
    message.warning('请填写原因分类');
    return;
  }
  if (!rootCause.value || !resolutionAction.value) {
    message.warning('请选择根因与处理动作');
    return;
  }
  const trimmedNote = note.value.trim();
  const payload = {
    correctedReply: corrected,
    reasonCategory: category,
    rootCause: rootCause.value,
    resolutionAction: resolutionAction.value,
    ...(trimmedNote ? { note: trimmedNote } : {}),
  };
  recording.value = true;
  try {
    await runIdempotent(
      `reception-feedback-record:${runIdValue}:${corrected}:${category}:${rootCause.value}:${resolutionAction.value}:${trimmedNote}`,
      (requestId) =>
        receptionGovernanceApi.recordFeedback(runIdValue, payload, requestId),
    );
    message.success(
      '修正已记录。该操作可能触发租户自动降级为规则模式，请到「接待模式」页签确认当前状态。',
    );
    correctedReply.value = '';
    reasonCategory.value = '';
    rootCause.value = undefined;
    resolutionAction.value = undefined;
    note.value = '';
    emit('recorded');
  } catch {
    // 请求拦截器已提示错误
  } finally {
    recording.value = false;
  }
}

// ---------- 反馈详情 ----------
const feedbackId = ref('');
const feedback = ref<ReceptionFeedbackVo>();
const feedbackLoading = ref(false);
const feedbackFailed = ref(false);

const canResolve = computed(() => feedback.value?.status === 'CONFIRMED');
const canPromote = computed(
  () =>
    !feedback.value?.regressionCaseId &&
    ['CONFIRMED', 'RESOLVED'].includes(feedback.value?.status ?? ''),
);

async function loadFeedback() {
  const trimmed = feedbackId.value.trim();
  if (!trimmed) {
    return;
  }
  feedbackLoading.value = true;
  feedbackFailed.value = false;
  try {
    feedback.value = await receptionGovernanceApi.feedback(trimmed);
  } catch {
    feedback.value = undefined;
    feedbackFailed.value = true;
  } finally {
    feedbackLoading.value = false;
  }
}

const evidenceJsonText = computed(() => {
  const raw = feedback.value?.knowledgeEvidenceJson;
  if (!raw) return '-';
  const parsed = safeJson(raw);
  return typeof parsed === 'string' ? parsed : JSON.stringify(parsed, null, 2);
});

// ---------- 办结 ----------
const resolveAction = ref<FeedbackResolutionAction>();
const resolveNote = ref('');
const resolving = ref(false);

async function submitResolve() {
  const current = feedback.value;
  if (!current) return;
  if (!canResolve.value) {
    message.warning('仅已确认的反馈可以办结');
    return;
  }
  if (!resolveAction.value) {
    message.warning('请选择处理动作');
    return;
  }
  const actionValue = resolveAction.value;
  const trimmedNote = resolveNote.value.trim();
  resolving.value = true;
  try {
    feedback.value = await runIdempotent(
      `reception-feedback-resolve:${current.id}:${actionValue}:${trimmedNote}`,
      (requestId) =>
        receptionGovernanceApi.resolveFeedback(
          current.id,
          { resolutionAction: actionValue, resolutionNote: trimmedNote },
          requestId,
        ),
    );
    message.success('反馈已办结');
    resolveNote.value = '';
    resolveAction.value = undefined;
  } catch {
    // 请求拦截器已提示错误
  } finally {
    resolving.value = false;
  }
}

// ---------- 提回归 ----------
const expectedRoute = ref('');
const promoting = ref(false);
const promotedCase = ref<ReceptionRegressionCaseVo>();

async function submitRegression() {
  const current = feedback.value;
  if (!current) return;
  if (!canPromote.value) {
    message.warning('仅已确认或已办结、且未提过回归的反馈可以提回归');
    return;
  }
  const route = expectedRoute.value.trim();
  if (!route) {
    message.warning('请填写期望路由');
    return;
  }
  promoting.value = true;
  try {
    const result = await runIdempotent(
      `reception-feedback-regression:${current.id}:${route}`,
      (requestId) =>
        receptionGovernanceApi.promoteRegression(
          current.id,
          { expectedRoute: route },
          requestId,
        ),
    );
    promotedCase.value = result;
    message.success(`已生成回归用例 ${result.caseKey}`);
    await loadFeedback();
  } catch {
    // 请求拦截器已提示错误
  } finally {
    promoting.value = false;
  }
}
</script>

<template>
  <div class="nail-panel-stack">
    <div v-access:code="['nail:feedback:record']">
      <NailDetailSection title="记录人工修正">
        <p class="text-muted-foreground mb-4 text-sm">
          按运行 ID 记录人工修正，用于后续规则、知识与模型迭代。记录成功后可能触发租户自动降级。
        </p>
      <div class="grid grid-cols-1 gap-4 md:grid-cols-2">
        <div>
          <label class="mb-1 block text-sm" for="feedback-run-id">运行 ID</label>
          <Input
            id="feedback-run-id"
            v-model:value="recordRunId"
            placeholder="接待运行 ID"
            :disabled="recording"
          />
        </div>
        <div>
          <label class="mb-1 block text-sm" for="feedback-reason-category">
            原因分类
          </label>
          <Input
            id="feedback-reason-category"
            v-model:value="reasonCategory"
            :maxlength="64"
            placeholder="例如：回复不准确"
            :disabled="recording"
          />
        </div>
        <div>
          <label class="mb-1 block text-sm" for="feedback-root-cause">根因</label>
          <Select
            id="feedback-root-cause"
            v-model:value="rootCause"
            :options="ROOT_CAUSE_OPTIONS"
            class="w-full"
            placeholder="选择根因"
            :disabled="recording"
          />
        </div>
        <div>
          <label class="mb-1 block text-sm" for="feedback-resolution-action">
            处理动作
          </label>
          <Select
            id="feedback-resolution-action"
            v-model:value="resolutionAction"
            :options="RESOLUTION_ACTION_OPTIONS"
            class="w-full"
            placeholder="选择处理动作"
            :disabled="recording"
          />
        </div>
      </div>
      <div class="mt-4">
        <label class="mb-1 block text-sm" for="feedback-corrected-reply">
          修正后的回复
        </label>
        <Textarea
          id="feedback-corrected-reply"
          v-model:value="correctedReply"
          :rows="3"
          :maxlength="2000"
          placeholder="填写期望的正确回复内容"
          :disabled="recording"
        />
      </div>
      <div class="mt-4">
        <label class="mb-1 block text-sm" for="feedback-note">备注（可选）</label>
        <Textarea
          id="feedback-note"
          v-model:value="note"
          :rows="2"
          :maxlength="500"
          placeholder="补充说明"
          :disabled="recording"
        />
      </div>
      <Button
        v-access:code="['nail:feedback:record']"
        class="mt-4"
        type="primary"
        :loading="recording"
        @click="submitRecord"
      >
        记录修正
      </Button>
      </NailDetailSection>
    </div>

    <div v-access:code="['nail:feedback:list']">
      <NailDetailSection title="反馈详情与处置">
        <Space class="mb-4" wrap>
          <label for="feedback-id">反馈 ID</label>
          <Input
            id="feedback-id"
            v-model:value="feedbackId"
            class="w-56"
            placeholder="输入反馈 ID"
            @press-enter="loadFeedback"
          />
          <Button :loading="feedbackLoading" @click="loadFeedback">查询反馈</Button>
        </Space>
        <Alert
          v-if="feedbackFailed"
          type="error"
          show-icon
          message="反馈详情读取失败，请重试。"
          class="mb-4"
        />
      <template v-if="feedback">
        <Descriptions :column="2" bordered size="small">
          <Descriptions.Item label="反馈 ID">
            {{ feedback.id }}
          </Descriptions.Item>
          <Descriptions.Item label="运行 ID">
            {{ feedback.runId }}
          </Descriptions.Item>
          <Descriptions.Item label="入站消息 ID">
            {{ feedback.inboundMessageId ?? '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="出站消息 ID">
            {{ feedback.outboundMessageId ?? '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="状态">
            <Tag :color="statusColor(feedback.status)">
              {{ statusLabel(feedback.status) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="路由">
            {{ feedback.route || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="策略结果">
            {{ feedback.policyResult || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="原因分类">
            {{ feedback.reasonCategory || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="根因">
            {{ feedback.rootCause || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="处理动作">
            {{ feedback.resolutionAction || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="回归用例 ID">
            {{ feedback.regressionCaseId ?? '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="操作人 ID">
            {{ feedback.operatorId ?? '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="审核人 ID">
            {{ feedback.reviewedBy ?? '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="审核时间">
            {{ feedback.reviewedTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="过期时间">
            {{ feedback.expiresTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="创建时间">
            {{ feedback.createTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="更新时间">
            {{ feedback.updateTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="办结说明">
            {{ feedback.resolutionNote || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="问题（脱敏）">
            {{ feedback.questionMasked || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="原始回复（脱敏）">
            {{ feedback.originalReplyMasked || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="修正回复（脱敏）">
            {{ feedback.correctedReplyMasked || '-' }}
          </Descriptions.Item>
        </Descriptions>
        <h3 class="mb-2 mt-4 text-sm font-semibold">知识证据 JSON</h3>
        <pre
          class="max-h-64 overflow-auto rounded border p-3 text-xs whitespace-pre-wrap"
        >{{ evidenceJsonText }}</pre>

        <h3 class="mb-2 mt-6 text-sm font-semibold">办结</h3>
        <p class="text-muted-foreground mb-2 text-sm">
          仅「已确认」状态的反馈可以办结，办结后状态变为「已完成」。
        </p>
        <Space class="mb-4" wrap>
          <Select
            v-model:value="resolveAction"
            class="w-44"
            placeholder="处理动作"
            :options="RESOLUTION_ACTION_OPTIONS"
            :disabled="!canResolve || resolving"
          />
          <Textarea
            v-model:value="resolveNote"
            :rows="2"
            :maxlength="500"
            class="w-80"
            placeholder="办结说明"
            :disabled="!canResolve || resolving"
          />
          <Button
            v-access:code="['nail:feedback:review']"
            type="primary"
            :loading="resolving"
            :disabled="!canResolve"
            @click="submitResolve"
          >
            办结反馈
          </Button>
        </Space>

        <h3 class="mb-2 text-sm font-semibold">提回归</h3>
        <p class="text-muted-foreground mb-2 text-sm">
          仅「已确认」或「已完成」且未提过回归的反馈可以提升为回归用例，每条反馈只能提升一次。
        </p>
        <Space class="mb-4" wrap>
          <Input
            v-model:value="expectedRoute"
            class="w-64"
            placeholder="期望路由"
            :disabled="!canPromote || promoting"
          />
          <Button
            v-access:code="['nail:regression:manage']"
            :loading="promoting"
            :disabled="!canPromote"
            @click="submitRegression"
          >
            提回归
          </Button>
        </Space>
        <Descriptions v-if="promotedCase" :column="2" bordered size="small">
          <Descriptions.Item label="用例 ID">
            {{ promotedCase.id }}
          </Descriptions.Item>
          <Descriptions.Item label="用例键">
            {{ promotedCase.caseKey }}
          </Descriptions.Item>
          <Descriptions.Item label="来源反馈 ID">
            {{ promotedCase.sourceFeedbackId }}
          </Descriptions.Item>
          <Descriptions.Item label="期望路由">
            {{ promotedCase.expectedRoute }}
          </Descriptions.Item>
          <Descriptions.Item label="状态">
            <Tag :color="statusColor(promotedCase.status)">
              {{ statusLabel(promotedCase.status) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="创建时间">
            {{ promotedCase.createTime || '-' }}
          </Descriptions.Item>
        </Descriptions>
      </template>
      </NailDetailSection>
    </div>
  </div>
</template>