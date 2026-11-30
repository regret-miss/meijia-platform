<script setup lang="ts">
import type {
  ReceptionModeChangeInput,
  ReceptionTenantModeVo,
} from '#/api/nail/reception-governance';

import { onMounted, ref, watch } from 'vue';

import {
  Alert,
  Button,
  Descriptions,
  InputNumber,
  message,
  Space,
  Tag,
  Textarea,
} from 'ant-design-vue';

import { receptionGovernanceApi } from '#/api/nail/reception-governance';

import { statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import NailDetailSection from '../components/detail-section.vue';

const props = defineProps<{ revision: number }>();

const mode = ref<ReceptionTenantModeVo>();
const loading = ref(false);
const failed = ref(false);

async function load() {
  loading.value = true;
  failed.value = false;
  try {
    mode.value = await receptionGovernanceApi.mode();
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

const reason = ref('');
const assigneeId = ref<number>();
const submitting = ref<'' | 'resume-model' | 'rules-only'>('');

function booleanLabel(value: boolean | null | undefined) {
  if (value === null || value === undefined) return '未设置';
  return value ? '是' : '否';
}

async function change(target: 'resume-model' | 'rules-only') {
  const trimmed = reason.value.trim();
  if (!trimmed) {
    message.warning('请填写变更原因');
    return;
  }
  submitting.value = target;
  const assignee = assigneeId.value ?? null;
  const payload: ReceptionModeChangeInput =
    assignee === null
      ? { reason: trimmed }
      : { reason: trimmed, escalationAssigneeId: assignee };
  const key =
    target === 'rules-only'
      ? `reception-mode:rules-only:${trimmed}:${assignee === null ? 'unchanged' : assignee}`
      : `reception-mode:resume-model:${trimmed}:${assignee === null ? 'unchanged' : assignee}`;
  try {
    mode.value = await runIdempotent(key, (requestId) =>
      target === 'rules-only'
        ? receptionGovernanceApi.rulesOnly(payload, requestId)
        : receptionGovernanceApi.resumeModel(payload, requestId),
    );
    message.success(
      target === 'rules-only' ? '已降级为规则模式' : '已恢复模型接待',
    );
    reason.value = '';
    assigneeId.value = undefined;
  } catch {
    // 请求拦截器已提示错误
  } finally {
    submitting.value = '';
  }
}

watch(
  () => props.revision,
  () => {
    void load();
  },
);
onMounted(load);
</script>

<template>
  <div v-access:code="['nail:reception-mode:query']" class="nail-panel-stack">
    <NailDetailSection title="当前接待模式">
      <template #extra>
        <Button size="small" :loading="loading" @click="load">刷新模式</Button>
      </template>
      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="接待模式读取失败，请重试。"
        class="mb-4"
      />
      <p v-if="loading && !mode">正在读取当前接待模式…</p>
      <template v-else-if="mode">
        <p class="text-muted-foreground mb-4 text-sm">
          未配置记录的租户返回正常模式；降级后接待仅走规则链路，恢复后回到模型接待。
        </p>
        <Descriptions :column="2" bordered size="small">
          <Descriptions.Item label="接待模式">
            <Tag :color="statusColor(mode.mode)">
              {{ statusLabel(mode.mode) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="触发方式">
            {{ booleanLabel(mode.automatic) }}（是否自动触发）
          </Descriptions.Item>
          <Descriptions.Item label="变更原因">
            {{ mode.reason || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="配置版本">
            {{ mode.version }}
          </Descriptions.Item>
          <Descriptions.Item label="模型连续失败次数">
            {{ mode.consecutiveModelFailures ?? 0 }}
          </Descriptions.Item>
          <Descriptions.Item label="模型失败窗口起点">
            {{ mode.failureWindowStart || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="质量连续失败次数">
            {{ mode.consecutiveQualityFailures ?? 0 }}
          </Descriptions.Item>
          <Descriptions.Item label="质量失败窗口起点">
            {{ mode.qualityWindowStart || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="升级处理人 ID">
            {{ mode.escalationAssigneeId ?? '未指定' }}
          </Descriptions.Item>
          <Descriptions.Item label="更新时间">
            {{ mode.updateTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="降级触发时间">
            {{ mode.triggeredTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="恢复时间">
            {{ mode.recoveredTime || '-' }}
          </Descriptions.Item>
        </Descriptions>
      </template>
    </NailDetailSection>

    <NailDetailSection title="变更接待模式">
      <p class="text-muted-foreground mb-4 text-sm">
        原因必填，最长 500 字。升级处理人 ID 留空表示不变更，填 0
        表示清除并回退全局配置，填正数表示指定员工。
      </p>
      <Space class="w-full" direction="vertical" size="middle">
        <div class="w-full">
          <label class="mb-1 block text-sm" for="reception-mode-reason">
            变更原因
          </label>
          <Textarea
            id="reception-mode-reason"
            v-model:value="reason"
            :rows="3"
            :maxlength="500"
            show-count
            :disabled="submitting !== ''"
            placeholder="例如：模型连续超时，先切规则链路兜底"
          />
        </div>
        <div>
          <label class="mb-1 block text-sm" for="reception-mode-assignee">
            升级处理人 ID（可选）
          </label>
          <InputNumber
            id="reception-mode-assignee"
            v-model:value="assigneeId"
            :min="0"
            :precision="0"
            class="w-48"
            :disabled="submitting !== ''"
            placeholder="留空 = 不变更"
          />
        </div>
      </Space>
      <Space class="mt-4" wrap>
        <Button
          v-access:code="['nail:reception-mode:edit']"
          type="primary"
          danger
          :loading="submitting === 'rules-only'"
          @click="change('rules-only')"
        >
          降级为规则模式
        </Button>
        <Button
          v-access:code="['nail:reception-mode:edit']"
          :loading="submitting === 'resume-model'"
          @click="change('resume-model')"
        >
          恢复模型接待
        </Button>
      </Space>
    </NailDetailSection>
  </div>
</template>