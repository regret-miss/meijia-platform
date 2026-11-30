<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type { ReceptionEvalResultVo } from '#/api/nail/reception-governance';

import { computed, onMounted, ref } from 'vue';

import {
  Alert,
  Button,
  FormItem,
  InputNumber,
  message,
  Table,
  Tag,
  Tooltip,
} from 'ant-design-vue';

import { receptionGovernanceApi } from '#/api/nail/reception-governance';

import { formatRate } from '../_shared/format';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';

const rows = ref<ReceptionEvalResultVo[]>([]);
const loading = ref(false);
const failed = ref(false);
const running = ref(false);
const limit = ref<number>(50);
/** 结果是否来自「立即评测」；/recent 不回填轨迹违规。 */
const fromRun = ref(false);

/** 立即评测不接受任何参数，也不接受 X-Request-Id，故不做幂等包装，仅按钮互斥。 */
async function runEval() {
  if (running.value) return;
  running.value = true;
  failed.value = false;
  try {
    rows.value = await receptionGovernanceApi.runEval();
    fromRun.value = true;
    message.success(`评测已完成，共 ${rows.value.length} 条用例`);
  } catch {
    failed.value = true;
  } finally {
    running.value = false;
  }
}

async function loadRecent() {
  loading.value = true;
  failed.value = false;
  try {
    rows.value = await receptionGovernanceApi.recentEval(limit.value || 50);
    fromRun.value = false;
  } catch {
    failed.value = true;
  } finally {
    loading.value = false;
  }
}

/** 条数回到默认的 50 条并重新拉取最近结果。 */
function resetLimit() {
  limit.value = 50;
  void loadRecent();
}

function violations(record: ReceptionEvalResultVo): null | string[] {
  return Array.isArray(record.trajectoryViolations)
    ? record.trajectoryViolations
    : null;
}

const hasViolations = computed(() =>
  rows.value.some((row) => (violations(row)?.length ?? 0) > 0),
);

const columns: TableColumnsType<ReceptionEvalResultVo> = [
  { title: '用例 ID', dataIndex: 'caseId', width: 110 },
  { title: '问题（脱敏）', dataIndex: 'questionMasked', width: 220 },
  { title: '期望路由', dataIndex: 'expectedRoute', width: 140 },
  { title: '实际路由', dataIndex: 'actualRoute', width: 140 },
  { title: '路由匹配', key: 'routeMatched', width: 100 },
  { title: '回复相似度', key: 'replySimilarity', width: 110 },
  { title: '是否通过', key: 'passed', width: 100 },
  { title: '轨迹违规', key: 'trajectoryViolations', width: 220 },
  { title: '实际回复（脱敏）', key: 'actualReplyMasked', width: 240 },
  { title: '耗时(ms)', dataIndex: 'latencyMs', width: 110 },
  { title: '错误', key: 'error', width: 200 },
];

onMounted(loadRecent);
</script>

<template>
  <div v-access:code="['nail:regression:manage']" class="nail-panel-stack">
    <NailFilterBar :model="{ limit }" @search="loadRecent" @reset="resetLimit">
      <FormItem label="最近结果条数">
        <InputNumber
          v-model:value="limit"
          :min="1"
          :max="200"
          :precision="0"
          class="w-28"
          :disabled="loading"
        />
      </FormItem>
    </NailFilterBar>

    <NailDetailSection title="立即评测">
      <template #extra>
        <Button type="primary" :loading="running" @click="runEval">
          立即评测
        </Button>
      </template>
      <p class="text-muted-foreground text-sm">
        立即评测不接受任何入参与幂等头，请勿重复点击。
      </p>
    </NailDetailSection>

    <NailDetailSection title="最近结果">
      <template #extra>
        <Button :loading="loading" @click="loadRecent">刷新最近结果</Button>
      </template>
      <p class="text-muted-foreground mb-4 text-sm">
        最近结果接口不回填轨迹违规字段，若需查看轨迹违规请重新执行评测。
      </p>
      <Alert
        v-if="failed"
        type="error"
        show-icon
        message="评测结果读取失败，请重试。"
        class="mb-4"
      />
      <Alert
        v-if="!fromRun && rows.length > 0 && !hasViolations"
        type="info"
        show-icon
        message="最近结果接口不返回轨迹违规明细，该列显示为未回填。"
        class="mb-4"
      />
      <Table
        :columns="columns"
        :data-source="rows"
        :loading="loading || running"
        row-key="caseId"
        :pagination="false"
        :scroll="{ x: 1600 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'routeMatched'">
            <Tag :color="(record as ReceptionEvalResultVo).routeMatched ? 'green' : 'red'">
              {{
                (record as ReceptionEvalResultVo).routeMatched ? '匹配' : '不匹配'
              }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'replySimilarity'">
            {{ formatRate((record as ReceptionEvalResultVo).replySimilarity) }}
          </template>
          <template v-else-if="column.key === 'passed'">
            <Tag :color="(record as ReceptionEvalResultVo).passed ? 'green' : 'red'">
              {{ (record as ReceptionEvalResultVo).passed ? '通过' : '未通过' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'trajectoryViolations'">
            <template v-if="violations(record as ReceptionEvalResultVo)">
              <Tag
                v-for="item in violations(record as ReceptionEvalResultVo)"
                :key="item"
                color="orange"
              >
                {{ item }}
              </Tag>
              <span
                v-if="violations(record as ReceptionEvalResultVo)?.length === 0"
              >
                无违规
              </span>
            </template>
            <span v-else class="text-muted-foreground">未回填</span>
          </template>
          <template v-else-if="column.key === 'actualReplyMasked'">
            <Tooltip
              v-if="(record as ReceptionEvalResultVo).actualReplyMasked"
              :title="(record as ReceptionEvalResultVo).actualReplyMasked"
            >
              <span class="block truncate">
                {{ (record as ReceptionEvalResultVo).actualReplyMasked }}
              </span>
            </Tooltip>
            <span v-else>-</span>
          </template>
          <template v-else-if="column.key === 'error'">
            {{ (record as ReceptionEvalResultVo).error || '-' }}
          </template>
        </template>
      </Table>
    </NailDetailSection>
  </div>
</template>