<script setup lang="ts">
import type { CultureIp, CultureLicense } from '#/api/nail/culture';
import { ref, watch } from 'vue';
import { Alert, Button, Space } from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { useCursorList } from '../_shared/use-cursor-list';
import LicenseForm from './license-form.vue';
import LicenseTable from './license-table.vue';

const props = defineProps<{ ip: CultureIp; revision: number }>();
defineEmits<{ inspect: [license: CultureLicense]; revoke: [license: CultureLicense] }>();
const formOpen = ref(false);
const { rows, loading, failed, hasMore, reset, next } = useCursorList<CultureLicense, number | undefined>(
  (cursor) => cultureApi.licenses(props.ip.id, cursor), undefined, (row) => row.version,
);
watch(() => [props.ip.id, props.revision], reset, { immediate: true });
</script>

<template>
  <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
    <div><h3 class="font-semibold">{{ ip.name }} · 授权版本</h3><p class="text-muted-foreground">{{ ip.rightsHolder }}</p></div>
    <Space><Button :loading="loading" @click="reset">刷新</Button><Button v-access:code="['nail:culture:license']" type="primary" @click="formOpen = true">追加授权版本</Button></Space>
  </div>
  <Alert v-if="failed" type="error" show-icon message="授权读取失败，请重试。" class="mb-4" />
  <LicenseTable :rows="rows" :loading="loading" @inspect="$emit('inspect', $event)" @revoke="$emit('revoke', $event)" />
  <Button v-if="hasMore" class="mt-4" :loading="loading" @click="next">{{ failed ? '重试加载' : '加载更多版本' }}</Button>
  <LicenseForm :key="ip.id" v-model:open="formOpen" :ip="ip" @saved="reset" />
</template>
