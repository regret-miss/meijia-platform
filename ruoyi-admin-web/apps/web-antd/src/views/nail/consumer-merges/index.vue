<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { ConsumerMergeAssessment, ConsumerMergeRequest, MergeRequestState } from '#/api/nail/consumer-merge';
import { onBeforeUnmount, ref, watch } from 'vue';
import { Page } from '@vben/common-ui';
import { ReloadOutlined } from '@ant-design/icons-vue';
import { Alert, Button, Descriptions, Drawer, FormItem as AFormItem, Select, Space, Table, Tag, Tooltip } from 'ant-design-vue';
import { consumerMergeApi } from '#/api/nail/consumer-merge';
import { useCursorList } from '../_shared/use-cursor-list';
import NailDetailSection from '../components/detail-section.vue';
import NailFilterBar from '../components/filter-bar.vue';
import NailPageHeader from '../components/page-header.vue';
import { formatMergeTime, reasonLabel, stateLabels, stateOptions } from './options';
import RejectForm from './reject-form.vue';
import AssessmentPanel from './assessment-panel.vue';
import ExecutionForm from './execution-form.vue';

const state = ref<MergeRequestState>('PENDING_REVIEW');
const { rows, loading, failed, hasMore, reset, next } = useCursorList<ConsumerMergeRequest, string | undefined>(
  cursor => consumerMergeApi.list(state.value, cursor), undefined, row => row.id, 50,
);
const selected = ref<ConsumerMergeRequest>();
const rejecting = ref<ConsumerMergeRequest>();
const detailsOpen = ref(false);
const rejectOpen = ref(false);
const detailLoading = ref(false);
const detailFailed = ref(false);
const assessment = ref<ConsumerMergeAssessment>();
const executionOpen = ref(false);
const executionMode = ref<'execute' | 'rollback'>('execute');
let detailGeneration = 0;
const columns: TableColumnsType<ConsumerMergeRequest> = [
  { title: '申请 ID', dataIndex: 'id', width: 200 },
  { title: '拟保留账号', dataIndex: 'targetConsumerId', width: 200 },
  { title: '拟并入账号', dataIndex: 'sourceConsumerId', width: 200 },
  { title: '申请时间', key: 'created', width: 180 },
  { title: '验证截止', key: 'expires', width: 180 },
  { title: '状态', key: 'status', width: 110 },
  { title: '操作', key: 'actions', width: 135, fixed: 'right' },
];
watch(state, reset, { immediate: true });
watch(detailsOpen, value => { if (!value) { detailGeneration++; detailLoading.value = false; } });
onBeforeUnmount(() => { detailGeneration++; });

async function inspect(request: ConsumerMergeRequest) {
  assessment.value = undefined;
  const generation = ++detailGeneration;
  selected.value = request; detailsOpen.value = true; detailLoading.value = true; detailFailed.value = false;
  try {
    const result = await consumerMergeApi.get(request.id);
    if (generation === detailGeneration) selected.value = result;
  } catch { if (generation === detailGeneration) detailFailed.value = true; }
  finally { if (generation === detailGeneration) detailLoading.value = false; }
}
function reject(request: ConsumerMergeRequest) { rejecting.value = request; rejectOpen.value = true; }
function saved() { detailsOpen.value = false; void reset(); }
function act(mode: 'execute' | 'rollback') { executionMode.value = mode; executionOpen.value = true; }
function canReject(request: ConsumerMergeRequest) {
  return request.status === 'PENDING_REVIEW' && new Date(request.expiresAt).getTime() > Date.now();
}
/** 筛选条查询：回到游标首页重读当前状态的申请。 */
function search() { void reset(); }
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader title="身份合并申请" description="处理双身份验证后提交的申请，核对账号归属与申请状态。">
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="reset"><template #icon><ReloadOutlined /></template></Button>
          </Tooltip>
        </template>
      </NailPageHeader>
      <NailFilterBar :model="{ state }" @search="search" @reset="reset">
        <AFormItem label="申请状态">
          <Select id="consumer-merge-state" v-model:value="state" :options="stateOptions" style="width: 144px" />
        </AFormItem>
      </NailFilterBar>
      <Alert v-if="failed" type="error" show-icon message="申请读取失败，请重试。" />
      <Table :columns="columns" :data-source="rows" :loading="loading" row-key="id" :pagination="false" :scroll="{ x: 1205 }">
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'created'">{{ formatMergeTime(record.createdAt) }}</template>
          <template v-else-if="column.key === 'expires'">{{ formatMergeTime(record.expiresAt) }}</template>
          <template v-else-if="column.key === 'status'"><Tag :color="record.status === 'PENDING_REVIEW' ? 'blue' : 'default'">{{ stateLabels[record.status as MergeRequestState] }}</Tag></template>
          <template v-else-if="column.key === 'actions'">
            <Space>
              <Button type="link" size="small" @click="inspect(record as ConsumerMergeRequest)">详情</Button>
              <Button v-if="canReject(record as ConsumerMergeRequest)" v-access:code="['nail:consumer-merge:review']" type="link" size="small" danger @click="reject(record as ConsumerMergeRequest)">驳回</Button>
            </Space>
          </template>
        </template>
      </Table>
      <Button v-if="hasMore" class="mt-4" :loading="loading" @click="next">{{ failed ? '重试加载' : '加载更多申请' }}</Button>
    </div>
    <Drawer v-model:open="detailsOpen" title="申请详情" :width="600">
      <Alert v-if="detailFailed" type="error" show-icon message="详情刷新失败，下方是列表快照。请重新打开重试。" class="mb-4" />
      <p v-if="detailLoading">正在读取最新状态…</p>
      <NailDetailSection v-if="selected" title="申请概览">
        <Descriptions :column="2" bordered size="small">
          <Descriptions.Item label="申请 ID">{{ selected.id }}</Descriptions.Item>
          <Descriptions.Item label="拟保留账号">{{ selected.targetConsumerId }}</Descriptions.Item>
          <Descriptions.Item label="拟并入账号">{{ selected.sourceConsumerId }}</Descriptions.Item>
          <Descriptions.Item label="状态">{{ stateLabels[selected.status] }}</Descriptions.Item>
          <Descriptions.Item label="申请时间">{{ formatMergeTime(selected.createdAt) }}</Descriptions.Item>
          <Descriptions.Item label="验证截止">{{ formatMergeTime(selected.expiresAt) }}</Descriptions.Item>
          <Descriptions.Item label="处理原因">{{ reasonLabel(selected.reason) }}</Descriptions.Item>
        </Descriptions>
      </NailDetailSection>
      <AssessmentPanel v-if="selected && detailsOpen && !detailLoading && !detailFailed"
        v-access:code="['nail:consumer-merge:review']" :request-id="selected.id" @assessed="assessment = $event" />
      <NailDetailSection v-if="selected && !detailLoading && !detailFailed" title="处理操作">
        <Space>
          <Button v-if="selected.status === 'PENDING_REVIEW'" v-access:code="['nail:consumer-merge:execute']"
            type="primary" :disabled="!assessment?.eligible" @click="act('execute')">执行合并</Button>
          <Button v-if="selected.status === 'EXECUTED'" v-access:code="['nail:consumer-merge:rollback']"
            danger @click="act('rollback')">申请回滚</Button>
        </Space>
      </NailDetailSection>
    </Drawer>
    <RejectForm v-model:open="rejectOpen" :request="rejecting" @saved="saved" />
    <ExecutionForm v-if="selected" v-model:open="executionOpen" :request="selected" :assessment="assessment" :mode="executionMode" @saved="saved" />
  </Page>
</template>
