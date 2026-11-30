<script setup lang="ts">
import type { AdminAiArtwork } from '#/api/nail/miniprogram';

import { onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Image,
  Input,
  message,
  Popconfirm,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import { miniProgramAdminApi } from '#/api/nail/miniprogram';

const keyword = ref('');
const loading = ref(false);
const rows = ref<AdminAiArtwork[]>([]);

function fullImgUrl(url: string) {
  if (!url) return '';
  if (/^https?:\/\//i.test(url)) return url;
  return `/api${url}`;
}

async function load() {
  loading.value = true;
  try {
    rows.value =
      (await miniProgramAdminApi.listAiArtworks(
        keyword.value.trim() || undefined,
      )) || [];
  } catch {
    message.error('加载 AI 作品失败');
  } finally {
    loading.value = false;
  }
}

async function toggleFeatured(row: AdminAiArtwork) {
  try {
    await miniProgramAdminApi.setArtworkFeatured(row.id, !row.featured);
    message.success(row.featured ? '已取消精选' : '已设为精选作品');
    await load();
  } catch {
    message.error('操作失败');
  }
}

async function handleDelete(id: string) {
  try {
    await miniProgramAdminApi.deleteAiArtwork(id);
    message.success('已删除 AI 作品');
    await load();
  } catch {
    message.error('删除失败');
  }
}

onMounted(() => {
  void load();
});
</script>

<template>
  <Page
    title="小程序 AI 美甲作品管理"
    description="审核与精选小程序用户通过 Seedream 5.0 Pro 生成的真实 2K AI 穿戴甲设计作品"
  >
    <Card class="mb-4" size="small">
      <Space>
        <Input
          v-model:value="keyword"
          placeholder="搜索提示词或创作者昵称"
          allow-clear
          style="width: 240px"
          @press-enter="load"
        />
        <Button type="primary" @click="load">查询</Button>
      </Space>
    </Card>

    <Card size="small">
      <Table
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :columns="[
          { title: '成品预览', key: 'image', width: 100 },
          { title: '创作者', dataIndex: 'consumerName', width: 120 },
          { title: '描述词', dataIndex: 'prompt', width: 260 },
          { title: '甲型', dataIndex: 'shape', width: 130 },
          { title: '生成模型', dataIndex: 'modelUsed', width: 190 },
          { title: '状态', key: 'status', width: 100 },
          { title: '生成时间', dataIndex: 'createTime', width: 170 },
          { title: '操作', key: 'action', width: 160 },
        ]"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'image'">
            <Image
              v-if="record.resultImageUrl"
              :src="fullImgUrl(record.resultImageUrl)"
              :width="64"
              :height="64"
            />
            <span v-else class="text-xs text-gray-400">无图</span>
          </template>
          <template v-else-if="column.key === 'status'">
            <Space>
              <Tag :color="record.status === 'DONE' ? 'green' : 'red'">
                {{ record.status }}
              </Tag>
              <Tag v-if="record.featured" color="gold">精选</Tag>
            </Space>
          </template>
          <template v-else-if="column.key === 'action'">
            <Space>
              <Button
                size="small"
                type="link"
                @click="toggleFeatured(record)"
              >
                {{ record.featured ? '取消精选' : '设为精选' }}
              </Button>
              <Popconfirm
                title="删除该 AI 作品？"
                @confirm="handleDelete(String(record.id))"
              >
                <Button danger size="small" type="link">删除</Button>
              </Popconfirm>
            </Space>
          </template>
        </template>
      </Table>
    </Card>
  </Page>
</template>
