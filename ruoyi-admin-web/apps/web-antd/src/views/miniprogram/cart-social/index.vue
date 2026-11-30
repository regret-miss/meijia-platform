<script setup lang="ts">
import type {
  AdminCartItem,
  AdminFavoriteItem,
  AdminHistoryItem,
} from '#/api/nail/miniprogram';

import { onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Input,
  message,
  Popconfirm,
  Space,
  Table,
  TabPane,
  Tabs,
  Tag,
} from 'ant-design-vue';

import { miniProgramAdminApi } from '#/api/nail/miniprogram';

const activeTab = ref('cart');
const keyword = ref('');
const loading = ref(false);
const carts = ref<AdminCartItem[]>([]);
const favorites = ref<AdminFavoriteItem[]>([]);
const history = ref<AdminHistoryItem[]>([]);

function fmtYuan(cent: number) {
  return `¥${((cent || 0) / 100).toFixed(2)}`;
}

async function load() {
  loading.value = true;
  const kw = keyword.value.trim() || undefined;
  try {
    const [c, f, h] = await Promise.all([
      miniProgramAdminApi.listCarts(kw),
      miniProgramAdminApi.listFavorites(kw),
      miniProgramAdminApi.listHistory(kw),
    ]);
    carts.value = c || [];
    favorites.value = f || [];
    history.value = h || [];
  } catch {
    message.error('加载购物车与互动数据失败');
  } finally {
    loading.value = false;
  }
}

async function removeCart(id: string) {
  try {
    await miniProgramAdminApi.deleteCart(id);
    message.success('已清理购物车记录');
    await load();
  } catch {
    message.error('删除失败');
  }
}

async function removeFav(id: string) {
  try {
    await miniProgramAdminApi.deleteFavorite(id);
    message.success('已移除收藏记录');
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
    title="小程序购物车与互动管理"
    description="集中查看与管理小程序用户的购物车明细、收藏夹以及试戴/浏览足迹"
  >
    <Card class="mb-4" size="small">
      <Space>
        <Input
          v-model:value="keyword"
          placeholder="搜索商品名称或用户昵称"
          allow-clear
          style="width: 240px"
          @press-enter="load"
        />
        <Button type="primary" @click="load">刷新查询</Button>
      </Space>
    </Card>

    <Card size="small">
      <Tabs v-model:active-key="activeTab">
        <TabPane key="cart" :tab="`购物车明细 (${carts.length})`">
          <Table
            :data-source="carts"
            :loading="loading"
            row-key="id"
            :columns="[
              { title: '用户', dataIndex: 'consumerName', width: 130 },
              { title: '商品名称', dataIndex: 'productName', width: 220 },
              { title: '规格', dataIndex: 'skuName', width: 160 },
              { title: '单价', key: 'price', width: 100 },
              { title: '数量', dataIndex: 'qty', width: 80 },
              { title: '勾选', key: 'checked', width: 90 },
              { title: '更新时间', dataIndex: 'updateTime', width: 170 },
              { title: '操作', key: 'action', width: 90 },
            ]"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'price'">
                {{ fmtYuan(record.priceCent) }}
              </template>
              <template v-else-if="column.key === 'checked'">
                <Tag :color="record.checked ? 'green' : 'default'">
                  {{ record.checked ? '已勾选' : '未勾选' }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'action'">
                <Popconfirm
                  title="清理这条购物车记录？"
                  @confirm="removeCart(String(record.id))"
                >
                  <Button danger size="small" type="link">删除</Button>
                </Popconfirm>
              </template>
            </template>
          </Table>
        </TabPane>

        <TabPane key="favorite" :tab="`用户收藏 (${favorites.length})`">
          <Table
            :data-source="favorites"
            :loading="loading"
            row-key="id"
            :columns="[
              { title: '用户', dataIndex: 'consumerName', width: 130 },
              { title: '类型', dataIndex: 'targetType', width: 100 },
              { title: '标题', dataIndex: 'title', width: 240 },
              { title: '价格', key: 'price', width: 100 },
              { title: '收藏时间', dataIndex: 'createTime', width: 170 },
              { title: '操作', key: 'action', width: 90 },
            ]"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'price'">
                {{ fmtYuan(record.priceCent) }}
              </template>
              <template v-else-if="column.key === 'action'">
                <Popconfirm
                  title="移除这条收藏记录？"
                  @confirm="removeFav(String(record.id))"
                >
                  <Button danger size="small" type="link">移除</Button>
                </Popconfirm>
              </template>
            </template>
          </Table>
        </TabPane>

        <TabPane key="history" :tab="`试戴与浏览足迹 (${history.length})`">
          <Table
            :data-source="history"
            :loading="loading"
            row-key="id"
            :columns="[
              { title: '用户', dataIndex: 'consumerName', width: 130 },
              { title: '行为类型', key: 'type', width: 110 },
              { title: '商品', dataIndex: 'title', width: 240 },
              { title: '甲型', dataIndex: 'shapeLabel', width: 120 },
              { title: '价格', key: 'price', width: 100 },
              { title: '最近访问时间', dataIndex: 'lastViewedAt', width: 170 },
            ]"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'type'">
                <Tag :color="record.historyType === 'TRYON' ? 'purple' : 'blue'">
                  {{ record.historyType === 'TRYON' ? 'AR试戴' : '商品浏览' }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'price'">
                {{ fmtYuan(record.priceCent) }}
              </template>
            </template>
          </Table>
        </TabPane>
      </Tabs>
    </Card>
  </Page>
</template>
