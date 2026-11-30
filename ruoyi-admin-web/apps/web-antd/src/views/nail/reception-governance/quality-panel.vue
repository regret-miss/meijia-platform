<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  ReceptionQualitySummaryVo,
  ReceptionRunStepVo,
  ReceptionRunVo,
} from '#/api/nail/reception-governance';

import { computed, onMounted, ref } from 'vue';

import {
  Alert,
  Button,
  DatePicker,
  Descriptions,
  FormItem,
  Input,
  Space,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import { receptionGovernanceApi } from '#/api/nail/reception-governance';

import {
  formatCent,
  formatRate,
  statusColor,
  statusLabel,
} from '../_shared/format';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';

const summary = ref<ReceptionQualitySummaryVo>();
const summaryLoading = ref(false);
const summaryFailed = ref(false);
const from = ref<string>();
const to = ref<string>();

async function loadSummary() {
  summaryLoading.value = true;
  summaryFailed.value = false;
  try {
    summary.value = await receptionGovernanceApi.qualitySummary({
      from: from.value || undefined,
      to: to.value || undefined,
    });
  } catch {
    summaryFailed.value = true;
  } finally {
    summaryLoading.value = false;
  }
}

/** 清空起止日期即回到后端默认的近 7 天窗口。 */
function resetSummary() {
  from.value = undefined;
  to.value = undefined;
  void loadSummary();
}

// 打开面板即拉取一次默认窗口，避免首屏只剩「尚未加载看板数据」的空态。
onMounted(loadSummary);

interface SummaryTile {
  color: string;
  label: string;
  value: number | string;
}

/** 复用事件外流监控的汇总磁贴结构；转人工率与相似度按百分比渲染。 */
const tiles = computed<SummaryTile[]>(() => {
  const current = summary.value;
  if (!current) return [];
  return [
    { label: '运行总数', value: current.totalRuns, color: 'blue' },
    { label: '已完成', value: current.completedRuns, color: 'green' },
    { label: '转人工', value: current.handoffRuns, color: 'orange' },
    { label: '转人工率', value: formatRate(current.handoffRate), color: 'gold' },
    { label: '平均耗时', value: `${current.avgLatencyMs} ms`, color: 'default' },
    { label: 'P95 耗时', value: `${current.p95LatencyMs} ms`, color: 'default' },
    { label: '输入 Token', value: current.inputTokens, color: 'default' },
    { label: '输出 Token', value: current.outputTokens, color: 'default' },
    { label: '评测用例', value: current.evalTotal, color: 'cyan' },
    { label: '评测通过', value: current.evalPassed, color: 'purple' },
  ];
});

const runId = ref('');
const run = ref<ReceptionRunVo>();
const runLoading = ref(false);
const runFailed = ref(false);

async function loadRun() {
  const trimmed = runId.value.trim();
  if (!trimmed) {
    return;
  }
  runLoading.value = true;
  runFailed.value = false;
  try {
    run.value = await receptionGovernanceApi.run(trimmed);
  } catch {
    run.value = undefined;
    runFailed.value = true;
  } finally {
    runLoading.value = false;
  }
}

const stepColumns: TableColumnsType<ReceptionRunStepVo> = [
  { title: '步骤序号', dataIndex: 'stepNo', width: 90 },
  { title: '步骤类型', dataIndex: 'stepType', width: 140 },
  { title: '能力', dataIndex: 'capability', width: 140 },
  { title: '工具', dataIndex: 'toolName', width: 140 },
  { title: '输入摘要', dataIndex: 'inputSummary', width: 220 },
  { title: '输出摘要', dataIndex: 'outputSummary', width: 220 },
  { title: '证据 JSON', key: 'evidenceJson', width: 220 },
  { title: '状态', key: 'status', width: 100 },
  { title: '耗时(ms)', dataIndex: 'latencyMs', width: 110 },
  { title: '失败码', dataIndex: 'failureCode', width: 160 },
  { title: '创建时间', dataIndex: 'createTime', width: 180 },
];
</script>

<template>
  <div class="nail-panel-stack">
    <NailFilterBar
      :model="{ from, to }"
      @search="loadSummary"
      @reset="resetSummary"
    >
      <FormItem label="起始日期">
        <DatePicker v-model:value="from" value-format="YYYY-MM-DD" class="w-40" />
      </FormItem>
      <FormItem label="结束日期">
        <DatePicker v-model:value="to" value-format="YYYY-MM-DD" class="w-40" />
      </FormItem>
    </NailFilterBar>

    <NailDetailSection title="质量看板">
      <template #extra>
        <Button size="small" :loading="summaryLoading" @click="loadSummary">
          刷新看板
        </Button>
      </template>
      <p class="text-muted-foreground mb-4 text-sm">
        起止日期留空时默认统计最近 7 天；区间颠倒由后端自动纠正，请以下方返回的统计窗口为准。
      </p>
      <Alert
        v-if="summaryFailed"
        type="error"
        show-icon
        message="质量看板读取失败，请重试。"
        class="mb-4"
      />
      <template v-if="summary">
        <p class="mb-4 text-sm">
          统计窗口：{{ summary.windowStart }} 至 {{ summary.windowEnd }}
        </p>
        <div class="nail-metric-grid">
          <div
            v-for="item in tiles"
            :key="item.label"
            class="nail-metric-tile"
          >
            <Tag :color="item.color">{{ item.label }}</Tag>
            <div class="nail-metric-tile__value">{{ item.value }}</div>
          </div>
        </div>
      </template>
      <p v-else-if="!summaryLoading" class="text-muted-foreground text-sm">
        尚未加载看板数据
      </p>
    </NailDetailSection>

    <div v-access:code="['nail:reception-run:query']" class="nail-panel-stack">
      <NailDetailSection title="运行审计">
        <Space class="mb-4" wrap>
          <label for="quality-run-id">运行 ID</label>
          <Input
            id="quality-run-id"
            v-model:value="runId"
            class="w-56"
            placeholder="输入接待运行 ID"
            @press-enter="loadRun"
          />
          <Button :loading="runLoading" @click="loadRun">查询运行</Button>
        </Space>
        <Alert
          v-if="runFailed"
          type="error"
          show-icon
          message="运行详情读取失败，请重试。"
          class="mb-4"
        />
        <Descriptions v-if="run" :column="2" bordered size="small">
          <Descriptions.Item label="运行 ID">{{ run.id }}</Descriptions.Item>
          <Descriptions.Item label="会话 ID">
            {{ run.conversationId }}
          </Descriptions.Item>
          <Descriptions.Item label="入站消息 ID">
            {{ run.inboundMessageId }}
          </Descriptions.Item>
          <Descriptions.Item label="请求 ID">
            {{ run.requestId }}
          </Descriptions.Item>
          <Descriptions.Item label="状态">
            <Tag :color="statusColor(run.status)">
              {{ statusLabel(run.status) }}
            </Tag>
          </Descriptions.Item>
          <Descriptions.Item label="路由">
            {{ run.route || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="模型编码">
            {{ run.modelCode || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="提示词版本">
            {{ run.promptVersion || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="开始时间">
            {{ run.startedTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="结束时间">
            {{ run.finishedTime || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="耗时(ms)">
            {{ run.latencyMs }}
          </Descriptions.Item>
          <Descriptions.Item label="估算成本">
            {{ formatCent(run.estimatedCostCent) }}
          </Descriptions.Item>
          <Descriptions.Item label="输入 Token">
            {{ run.inputToken }}
          </Descriptions.Item>
          <Descriptions.Item label="输出 Token">
            {{ run.outputToken }}
          </Descriptions.Item>
          <Descriptions.Item label="转人工任务 ID">
            {{ run.handoffTaskId ?? '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="链路追踪 ID">
            {{ run.traceId || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="失败码">
            {{ run.failureCode || '-' }}
          </Descriptions.Item>
          <Descriptions.Item label="失败原因">
            {{ run.failureReason || '-' }}
          </Descriptions.Item>
        </Descriptions>
      </NailDetailSection>

      <NailDetailSection v-if="run" title="执行步骤">
        <Table
          :columns="stepColumns"
          :data-source="run.steps"
          :pagination="false"
          row-key="id"
          size="small"
          :scroll="{ x: 1700 }"
        >
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'evidenceJson'">
              <Tooltip
                v-if="(record as ReceptionRunStepVo).evidenceJson"
                :title="(record as ReceptionRunStepVo).evidenceJson"
              >
                <span class="block truncate">
                  {{ (record as ReceptionRunStepVo).evidenceJson }}
                </span>
              </Tooltip>
              <span v-else>-</span>
            </template>
            <template v-else-if="column.key === 'status'">
              <Tag :color="statusColor((record as ReceptionRunStepVo).status)">
                {{ statusLabel((record as ReceptionRunStepVo).status) }}
              </Tag>
            </template>
          </template>
        </Table>
      </NailDetailSection>
    </div>
  </div>
</template>