<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { CultureLicense } from '#/api/nail/culture';
import { Button, Space, Table, Tag } from 'ant-design-vue';
import { formatCultureTime } from './options';

defineProps<{ rows: CultureLicense[]; loading: boolean }>();
defineEmits<{ inspect: [license: CultureLicense]; revoke: [license: CultureLicense] }>();
const columns: TableColumnsType<CultureLicense> = [
  { title: '授权 ID / IP', key: 'identity', width: 205 },
  { title: '版本', dataIndex: 'version', width: 70 },
  { title: '合同', key: 'contract', width: 170 },
  { title: '有效期', key: 'period', width: 205 },
  { title: '用途', key: 'purposes', width: 155 },
  { title: '状态', key: 'status', width: 90 },
  { title: '操作', key: 'actions', width: 140, fixed: 'right' },
];
function status(license: CultureLicense) {
  if (license.status === 'REVOKED') return { text: '已撤销', color: 'red' };
  if (Date.now() < new Date(license.terms.validFrom).getTime()) return { text: '待生效', color: 'default' };
  if (Date.now() >= new Date(license.terms.validUntil).getTime()) return { text: '已过期', color: 'default' };
  return { text: '有效', color: 'green' };
}
</script>

<template>
  <Table :columns="columns" :data-source="rows" row-key="id" :loading="loading" :pagination="false" :scroll="{ x: 1040 }">
    <template #bodyCell="{ column, record }">
      <template v-if="column.key === 'identity'"><div>{{ record.id }}</div><div class="text-xs text-muted-foreground">IP {{ record.ipId }}</div></template>
      <template v-else-if="column.key === 'contract'">{{ record.terms.contractReference }}</template>
      <template v-else-if="column.key === 'period'"><div>{{ formatCultureTime(record.terms.validFrom) }}</div><div>至 {{ formatCultureTime(record.terms.validUntil) }}</div></template>
      <template v-else-if="column.key === 'purposes'">
        <Tag v-if="record.terms.allowSale" color="blue">销售</Tag><Tag v-if="record.terms.allowAiAdaptation" color="purple">AI 改编</Tag>
        <Tag v-if="record.terms.allowTraining">训练</Tag><Tag v-if="record.terms.allowCrossBorder">跨境</Tag>
        <span v-if="!record.terms.allowSale && !record.terms.allowAiAdaptation && !record.terms.allowTraining">仅展示</span>
      </template>
      <template v-else-if="column.key === 'status'"><Tag :color="status(record as CultureLicense).color">{{ status(record as CultureLicense).text }}</Tag></template>
      <template v-else-if="column.key === 'actions'">
        <Space>
          <Button type="link" size="small" @click="$emit('inspect', record as CultureLicense)">条款</Button>
          <Button v-if="record.status === 'ACTIVE'" v-access:code="['nail:culture:license']" type="link" danger size="small" @click="$emit('revoke', record as CultureLicense)">撤销</Button>
        </Space>
      </template>
    </template>
  </Table>
</template>
