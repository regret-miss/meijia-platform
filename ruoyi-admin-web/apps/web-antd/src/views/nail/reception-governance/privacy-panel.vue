<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  DataSubjectAuditVo,
  DataSubjectExportVo,
  ReceptionRetentionPolicyVo,
} from '#/api/nail/reception-governance';

import { computed, onMounted, ref } from 'vue';

import {
  Alert,
  Button,
  Descriptions,
  Input,
  InputNumber,
  message,
  Modal,
  Space,
  Table,
  Tag,
  Textarea,
} from 'ant-design-vue';

import { receptionGovernanceApi } from '#/api/nail/reception-governance';

import { safeJson, statusColor, statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import NailDetailSection from '../components/detail-section.vue';

const REQUEST_TYPE_LABELS: Record<string, string> = {
  ERASE: '抹除',
  EXPORT: '导出',
};

// ---------- 留存策略 ----------
interface RetentionRow {
  field: string;
  label: string;
  value: string;
}

const RETENTION_FIELDS: { field: keyof ReceptionRetentionPolicyVo; label: string }[] =
  [
    { field: 'rawPayloadRetention', label: '渠道原始报文' },
    { field: 'messageContentRetention', label: '消息内容' },
    { field: 'handoffContentRetention', label: '转人工内容' },
    { field: 'runAuditRetention', label: '运行审计' },
    { field: 'feedbackContentRetention', label: '人工修正反馈' },
    { field: 'exportSnapshotRetention', label: '导出快照' },
    { field: 'complianceSummaryRetention', label: '合规摘要' },
  ];

/** 后端返回 ISO-8601 时长（如 PT168H）或合规摘要的固定字面量。 */
function formatDuration(value?: null | string) {
  if (!value) return '-';
  if (value === 'INDEFINITE_IRREVERSIBLE_SUMMARY') {
    return '无限期保留（不可逆摘要）';
  }
  const matched =
    /^P(?:(\d+)D)?(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$/.exec(value);
  if (!matched) return value;
  const days = Number(matched[1] ?? 0);
  const hours = Number(matched[2] ?? 0);
  const minutes = Number(matched[3] ?? 0);
  const seconds = Number(matched[4] ?? 0);
  const parts: string[] = [];
  if (days > 0) parts.push(`${days} 天`);
  if (hours > 0) parts.push(`${hours} 小时`);
  if (minutes > 0) parts.push(`${minutes} 分钟`);
  if (seconds > 0) parts.push(`${seconds} 秒`);
  if (parts.length === 0) return `0 秒（${value}）`;
  return `${parts.join(' ')}（${value}）`;
}

const policy = ref<ReceptionRetentionPolicyVo>();
const policyLoading = ref(false);
const policyFailed = ref(false);

async function loadPolicy() {
  policyLoading.value = true;
  policyFailed.value = false;
  try {
    policy.value = await receptionGovernanceApi.retentionPolicy();
  } catch {
    policyFailed.value = true;
  } finally {
    policyLoading.value = false;
  }
}

const retentionRows = computed<RetentionRow[]>(() => {
  const current = policy.value;
  if (!current) return [];
  return RETENTION_FIELDS.map((item) => ({
    field: item.field,
    label: item.label,
    value: formatDuration(current[item.field]),
  }));
});

const retentionColumns: TableColumnsType<RetentionRow> = [
  { title: '数据项', dataIndex: 'label', width: 200 },
  { title: '配置字段', dataIndex: 'field', width: 260 },
  { title: '留存时长', dataIndex: 'value' },
];

// ---------- 数据主体操作状态 ----------
const channelUserId = ref('');
const reason = ref('');
const auditId = ref<string>();
const audit = ref<DataSubjectAuditVo>();
const exportView = ref<DataSubjectExportVo>();
const exporting = ref(false);
const erasing = ref(false);
const actionFailed = ref(false);

// ---------- 导出 / 抹除 ----------
async function submitExport() {
  const idValue = channelUserId.value.trim();
  const trimmed = reason.value.trim();
  if (!idValue) {
    message.warning('请填写渠道用户 ID');
    return;
  }
  if (!trimmed) {
    message.warning('请填写原因');
    return;
  }
  exporting.value = true;
  actionFailed.value = false;
  try {
    exportView.value = await runIdempotent(
      `reception-privacy-export:${idValue}:${trimmed}`,
      (requestId) =>
        receptionGovernanceApi.exportChannelUser(
          idValue,
          { reason: trimmed },
          requestId,
        ),
    );
    message.success('导出快照已生成');
  } catch {
    actionFailed.value = true;
  } finally {
    exporting.value = false;
  }
}

async function submitErase(idValue: string, reasonValue: string) {
  erasing.value = true;
  actionFailed.value = false;
  try {
    const result = await runIdempotent(
      `reception-privacy-erase:${idValue}:${reasonValue}`,
      (requestId) =>
        receptionGovernanceApi.eraseChannelUser(
          idValue,
          { reason: reasonValue },
          requestId,
        ),
    );
    audit.value = result;
    exportView.value = undefined;
    message.success(`抹除请求已受理，审计 ID ${result.id}`);
  } catch {
    actionFailed.value = true;
  } finally {
    erasing.value = false;
  }
}

function confirmErase() {
  const idValue = channelUserId.value.trim();
  const trimmed = reason.value.trim();
  if (!idValue) {
    message.warning('请填写渠道用户 ID');
    return;
  }
  if (!trimmed) {
    message.warning('请填写原因');
    return;
  }
  Modal.confirm({
    title: '确认抹除该渠道用户数据？',
    content: `${idValue} 的接待相关数据将被抹除，操作不可逆。`,
    okText: '确认抹除',
    okType: 'danger',
    cancelText: '取消',
    onOk: () => submitErase(idValue, trimmed),
  });
}

// ---------- 审计记录 ----------
const auditLoading = ref(false);
const auditFailed = ref(false);

interface ResourceRow {
  count: unknown;
  key: string;
}

const resourceColumns: TableColumnsType<ResourceRow> = [
  { title: '资源表', dataIndex: 'key', width: 260 },
  { title: '记录数', dataIndex: 'count', width: 120 },
];

const resourceRows = computed<ResourceRow[]>(() => {
  const parsed = safeJson(audit.value?.resourceCountsJson);
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return [];
  return Object.entries(parsed as Record<string, unknown>).map(
    ([key, count]) => ({ count, key }),
  );
});

async function loadAudit() {
  if (auditId.value === undefined || auditId.value === null) {
    message.warning('请填写审计 ID（数字主键）');
    return;
  }
  auditLoading.value = true;
  auditFailed.value = false;
  try {
    audit.value = await receptionGovernanceApi.privacyRequest(auditId.value);
  } catch {
    audit.value = undefined;
    auditFailed.value = true;
  } finally {
    auditLoading.value = false;
  }
}

// ---------- 导出快照 ----------
// exportView 在上方"数据主体操作状态"中声明：导出动作与快照查询共用同一份结果。
const snapshotLoading = ref(false);
const snapshotFailed = ref(false);

async function loadSnapshot() {
  if (auditId.value === undefined || auditId.value === null) {
    message.warning('请填写审计 ID（数字主键）');
    return;
  }
  snapshotLoading.value = true;
  snapshotFailed.value = false;
  try {
    exportView.value = await receptionGovernanceApi.privacyRequestExport(
      auditId.value,
    );
  } catch {
    exportView.value = undefined;
    snapshotFailed.value = true;
  } finally {
    snapshotLoading.value = false;
  }
}

const EXPORT_COLLECTIONS: { key: string; label: string }[] = [
  { key: 'channelIdentity', label: '渠道身份' },
  { key: 'customerProfiles', label: '客户档案' },
  { key: 'conversations', label: '会话' },
  { key: 'messages', label: '消息' },
  { key: 'handoffs', label: '转人工任务' },
  { key: 'receptionRuns', label: '接待运行' },
  { key: 'receptionRunSteps', label: '运行步骤' },
  { key: 'receptionFeedback', label: '人工修正反馈' },
  { key: 'feedbackTransitions', label: '反馈流转记录' },
  { key: 'regressionCases', label: '回归用例' },
  { key: 'appointmentDrafts', label: '预约草稿' },
  { key: 'appointments', label: '预约' },
  { key: 'waitlists', label: '候补记录' },
  { key: 'touchTasks', label: '触达任务' },
  { key: 'attachmentObjects', label: '附件对象' },
  { key: 'ocrArtifacts', label: 'OCR 产物' },
  { key: 'customerVectors', label: '客户向量' },
];

const parsedExportData = computed<null | Record<string, unknown>>(() => {
  const parsed = safeJson(exportView.value?.dataJson);
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return null;
  return parsed as Record<string, unknown>;
});

function collectionCount(value: unknown) {
  if (Array.isArray(value)) return value.length;
  if (value === null || value === undefined) return 0;
  return 1;
}

const exportCollections = computed(() => {
  const data = parsedExportData.value;
  if (!data) return [];
  return EXPORT_COLLECTIONS.map((item) => ({
    ...item,
    count: collectionCount(data[item.key]),
    json: JSON.stringify(data[item.key] ?? null, null, 2),
  }));
});

onMounted(loadPolicy);
</script>

<template>
  <div class="nail-panel-stack">
    <div v-access:code="['nail:privacy:audit']">
      <NailDetailSection title="数据留存策略">
        <template #extra>
          <Button size="small" :loading="policyLoading" @click="loadPolicy">
            刷新策略
          </Button>
        </template>
        <Alert
          v-if="policyFailed"
          type="error"
          show-icon
          message="留存策略读取失败，请重试。"
          class="mb-4"
        />
        <Table
          :columns="retentionColumns"
          :data-source="retentionRows"
          :loading="policyLoading"
          row-key="field"
          :pagination="false"
          :scroll="{ x: 760 }"
        />
      </NailDetailSection>
    </div>

    <NailDetailSection title="数据主体导出 / 抹除">
      <p class="text-muted-foreground mb-4 text-sm">
        原因必填，最长 500 字。抹除不可逆，导出快照仅在有效期内可读取。
      </p>
      <div class="grid grid-cols-1 gap-4 md:grid-cols-2">
        <div>
          <label class="mb-1 block text-sm" for="privacy-channel-user-id">
            渠道用户 ID
          </label>
          <Input
            id="privacy-channel-user-id"
            v-model:value="channelUserId"
            placeholder="渠道侧的渠道用户 ID"
            :disabled="exporting || erasing"
          />
        </div>
        <div>
          <label class="mb-1 block text-sm" for="privacy-reason">原因</label>
          <Textarea
            id="privacy-reason"
            v-model:value="reason"
            :rows="2"
            :maxlength="500"
            placeholder="填写导出或抹除的原因"
            :disabled="exporting || erasing"
          />
        </div>
      </div>
      <Alert
        v-if="actionFailed"
        type="error"
        show-icon
        message="数据主体操作失败，请重试。"
        class="mt-4 mb-4"
      />
      <Space class="mt-4" wrap>
        <Button
          v-access:code="['nail:privacy:export']"
          type="primary"
          :loading="exporting"
          @click="submitExport"
        >
          导出数据
        </Button>
        <Button
          v-access:code="['nail:privacy:erase']"
          danger
          :loading="erasing"
          @click="confirmErase"
        >
          抹除数据
        </Button>
      </Space>
    </NailDetailSection>

    <div v-access:code="['nail:privacy:audit']">
      <NailDetailSection title="审计记录查询">
        <template #extra>
          <Button
            v-access:code="['nail:privacy:export']"
            :loading="snapshotLoading"
            @click="loadSnapshot"
          >
            查看导出快照
          </Button>
        </template>
        <p class="text-muted-foreground mb-4 text-sm">
          接口路径变量名为 requestId，但后端按审计记录的数值主键检索，请填写下方审计 ID（数字）。
        </p>
        <Space class="mb-4" wrap>
          <label for="privacy-audit-id">审计 ID（数字）</label>
          <InputNumber
            id="privacy-audit-id"
            v-model:value="auditId"
            string-mode
            :min="'1'"
            class="w-52"
            placeholder="数值主键"
          />
          <Button :loading="auditLoading" @click="loadAudit">查询审计</Button>
        </Space>
        <Alert
          v-if="auditFailed"
          type="error"
          show-icon
          message="审计记录读取失败，请重试。"
          class="mb-4"
        />
        <Alert
          v-if="snapshotFailed"
          type="error"
          show-icon
          message="导出快照读取失败，请重试。"
          class="mb-4"
        />
      <template v-if="audit">
        <Descriptions :column="2" bordered size="small">
          <Descriptions.Item label="审计 ID（数值主键）">
            {{ audit.id }}
          </Descriptions.Item>
          <Descriptions.Item label="请求 ID（字符串）">
            {{ audit.requestId }}
          </Descriptions.Item>
          <Descriptions.Item label="渠道用户 ID">
            {{ audit.channelUserId }}
          </Descriptions.Item>
          <Descriptions.Item label="请求类型">
            <Tag color="blue">
              {{ REQUEST_TYPE_LABELS[audit.requestType] ?? audit.requestType }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="状态">
            <Tag :color="statusColor(audit.status)">
              {{ statusLabel(audit.status) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="主体哈希">
            {{ audit.subjectHash }}
          </Descriptions.Item>
          <Descriptions.Item label="原因（加盐哈希，非明文）">
            {{ audit.reason }}
          </Descriptions.Item>
          <Descriptions.Item label="证据哈希">
            {{ audit.evidenceHash }}
          </Descriptions.Item>
          <Descriptions.Item label="申请人 ID">
            {{ audit.requestedBy }}
          </Descriptions.Item>
          <Descriptions.Item label="完成时间">
            {{ audit.completedTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="过期时间">
            {{ audit.expiresTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="创建时间">
            {{ audit.createTime || '-' }}
          </Descriptions.Item>
        </Descriptions>
        <h3 class="mb-2 mt-4 text-sm font-semibold">资源计数</h3>
        <Table
          :columns="resourceColumns"
          :data-source="resourceRows"
          :pagination="false"
          row-key="key"
          size="small"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'count'">
              {{ (record as ResourceRow).count }}
            </template>
          </template>
        </Table>
      </template>
      </NailDetailSection>
    </div>

    <NailDetailSection v-if="exportView" title="导出快照">
      <Descriptions :column="2" bordered size="small">
        <Descriptions.Item label="导出请求 ID（数值主键）">
          {{ exportView.requestId }}
        </Descriptions.Item>
        <Descriptions.Item label="主体哈希">
          {{ exportView.subjectHash }}
        </Descriptions.Item>
        <Descriptions.Item label="生成时间">
          {{ exportView.generatedTime }}
        </Descriptions.Item>
        <Descriptions.Item label="过期时间">
          {{ exportView.expiresTime }}
        </Descriptions.Item>
        <Descriptions.Item label="证据哈希">
          {{ exportView.evidenceHash }}
        </Descriptions.Item>
      </Descriptions>
      <Alert
        v-if="!parsedExportData"
        type="error"
        show-icon
        message="dataJson 解析失败，以下按原始文本展示。"
        class="mt-4 mb-4"
      />
      <template v-if="parsedExportData">
        <div
          v-for="item in exportCollections"
          :key="item.key"
          class="nail-export-collection"
        >
          <div class="mb-2 text-sm font-semibold">
            {{ item.label }}（{{ item.key }}）：{{ item.count }} 条
          </div>
          <pre
            class="max-h-64 overflow-auto text-xs whitespace-pre-wrap"
          >{{ item.json }}</pre>
        </div>
      </template>
      <pre v-else class="mt-4 max-h-64 overflow-auto text-xs whitespace-pre-wrap">{{ exportView.dataJson }}</pre>
    </NailDetailSection>
  </div>
</template>