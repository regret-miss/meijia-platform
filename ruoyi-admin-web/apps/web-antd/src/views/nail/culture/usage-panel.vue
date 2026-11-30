<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { CultureSubject, CultureUsage } from '#/api/nail/culture';
import { ref } from 'vue';
import { Alert, Button, Input, Select, Space, Table, message } from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { channelLabels, formatCultureTime, purposeLabels, subjectOptions } from './options';

const subject = ref<CultureSubject>('ORDER');
const subjectId = ref('');
const rows = ref<CultureUsage[]>([]);
const loading = ref(false);
const queried = ref(false);
const failed = ref(false);
const columns: TableColumnsType<CultureUsage> = [
  { title: '授权 ID', dataIndex: 'licenseId', width: 200 },
  { title: '用途', key: 'purpose', width: 100 },
  { title: '地域', dataIndex: 'region', width: 100 },
  { title: '渠道', key: 'channel', width: 120 },
  { title: '使用时间', key: 'time', width: 180 },
  { title: '条款摘要', dataIndex: 'termsHash', ellipsis: true },
];
async function search() {
  if (loading.value) return;
  if (!/^[1-9]\d{0,18}$/.test(subjectId.value.trim())) { message.warning('请输入有效的业务 ID'); return; }
  loading.value = true; queried.value = true; failed.value = false; rows.value = [];
  try { rows.value = await cultureApi.usage(subject.value, subjectId.value.trim()); }
  catch { failed.value = true; }
  finally { loading.value = false; }
}
</script>

<template>
  <Space class="mb-4" wrap>
    <Select v-model:value="subject" aria-label="业务类型" :options="subjectOptions" :disabled="loading" class="w-36" />
    <Input v-model:value="subjectId" aria-label="业务 ID" placeholder="输入业务 ID" :maxlength="19" :disabled="loading" @press-enter="search" />
    <Button type="primary" :loading="loading" @click="search">查询使用证据</Button>
  </Space>
  <Alert v-if="failed" type="error" show-icon message="查询失败，请重试。" class="mb-4" />
  <Table :columns="columns" :data-source="rows" row-key="id" :loading="loading" :scroll="{ x: 1000 }" :locale="{ emptyText: queried ? '该业务暂无授权使用记录' : '选择业务类型并输入 ID 后查询' }">
    <template #bodyCell="{ column, record }">
      <template v-if="column.key === 'purpose'">{{ purposeLabels[record.purpose as keyof typeof purposeLabels] }}</template>
      <template v-else-if="column.key === 'channel'">{{ channelLabels[record.channel as keyof typeof channelLabels] }}</template>
      <template v-else-if="column.key === 'time'">{{ formatCultureTime(record.usedAt) }}</template>
    </template>
  </Table>
</template>
