<script setup lang="ts">
import type { AdminBanner } from '#/api/nail/miniprogram';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Form,
  FormItem,
  Image,
  Input,
  InputNumber,
  message,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
} from 'ant-design-vue';

import { miniProgramAdminApi } from '#/api/nail/miniprogram';

const SLOT_OPTIONS = [
  { label: '全部位置', value: '' },
  { label: '展厅顶部 Banner', value: 'SHOP_BANNER' },
  { label: '首页推荐位', value: 'HOME_HERO' },
  { label: '美甲墙热议卡', value: 'FORUM_DEBATE' },
];

const slotFilter = ref('');
const loading = ref(false);
const rows = ref<AdminBanner[]>([]);
const modalOpen = ref(false);
const saving = ref(false);
const editId = ref<string | null>(null);

const form = reactive<AdminBanner>({
  slot: 'SHOP_BANNER',
  title: '',
  subtitle: '',
  ctaText: '立即选购',
  imageUrl:
    'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=900&auto=format&fit=crop&q=80',
  linkUrl: '/pages/products/products',
  linkedProductId: null,
  sort: 1,
  status: '0',
});

async function load() {
  loading.value = true;
  try {
    rows.value =
      (await miniProgramAdminApi.listBanners(slotFilter.value || undefined)) ||
      [];
  } catch {
    message.error('加载 Banner 列表失败');
  } finally {
    loading.value = false;
  }
}

function openCreate() {
  editId.value = null;
  Object.assign(form, {
    slot: 'SHOP_BANNER',
    title: '',
    subtitle: '',
    ctaText: '立即选购',
    imageUrl:
      'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=900&auto=format&fit=crop&q=80',
    linkUrl: '/pages/products/products',
    linkedProductId: null,
    sort: 1,
    status: '0',
  });
  modalOpen.value = true;
}

function openEdit(row: AdminBanner) {
  editId.value = String(row.id || '');
  Object.assign(form, { ...row });
  modalOpen.value = true;
}

async function handleSave() {
  if (!form.title.trim()) {
    message.warning('请输入标题');
    return;
  }
  saving.value = true;
  try {
    if (editId.value) {
      await miniProgramAdminApi.updateBanner(editId.value, { ...form });
      message.success('Banner 已更新，小程序端将实时同步');
    } else {
      await miniProgramAdminApi.createBanner({ ...form });
      message.success('Banner 已创建，小程序端将实时同步');
    }
    modalOpen.value = false;
    await load();
  } catch {
    message.error('保存失败');
  } finally {
    saving.value = false;
  }
}

async function handleDelete(id: string) {
  try {
    await miniProgramAdminApi.deleteBanner(id);
    message.success('已删除');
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
    title="小程序首页装修与 Banner 管理"
    description="配置小程序展厅顶部轮播图与活动推荐位，修改后小程序端实时生效"
  >
    <Card class="mb-4" size="small">
      <Space>
        <Select
          v-model:value="slotFilter"
          :options="SLOT_OPTIONS"
          style="width: 180px"
          @change="load"
        />
        <Button type="primary" @click="load">刷新</Button>
        <Button type="primary" ghost @click="openCreate">+ 新增 Banner</Button>
      </Space>
    </Card>

    <Card size="small">
      <Table
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :columns="[
          { title: '预览图', key: 'image', width: 110 },
          { title: '展示位', dataIndex: 'slot', width: 140 },
          { title: '主标题', dataIndex: 'title', width: 180 },
          { title: '副标题', dataIndex: 'subtitle', width: 220 },
          { title: '按钮文案', dataIndex: 'ctaText', width: 100 },
          { title: '排序', dataIndex: 'sort', width: 80 },
          { title: '状态', key: 'status', width: 90 },
          { title: '操作', key: 'action', width: 150 },
        ]"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'image'">
            <Image :src="record.imageUrl" :width="84" :height="48" />
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="record.status === '0' ? 'green' : 'default'">
              {{ record.status === '0' ? '展示中' : '已停用' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Space>
              <Button size="small" type="link" @click="openEdit(record)">
                编辑
              </Button>
              <Popconfirm
                title="确定删除该 Banner？"
                @confirm="handleDelete(String(record.id))"
              >
                <Button danger size="small" type="link">删除</Button>
              </Popconfirm>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Modal
      v-model:open="modalOpen"
      :title="editId ? '编辑 Banner' : '新增 Banner'"
      :confirm-loading="saving"
      @ok="handleSave"
    >
      <Form layout="vertical">
        <FormItem label="展示位置">
          <Select v-model:value="form.slot" :options="SLOT_OPTIONS.slice(1)" />
        </FormItem>
        <FormItem label="主标题" required>
          <Input v-model:value="form.title" placeholder="例如：当季非遗鲜甲" />
        </FormItem>
        <FormItem label="副标题">
          <Input
            v-model:value="form.subtitle"
            placeholder="例如：手工定制 · 清透显白"
          />
        </FormItem>
        <FormItem label="按钮文案">
          <Input v-model:value="form.ctaText" placeholder="立即选购" />
        </FormItem>
        <FormItem label="封面图片 URL">
          <Input v-model:value="form.imageUrl" />
        </FormItem>
        <FormItem label="跳转路径（可选）">
          <Input
            v-model:value="form.linkUrl"
            placeholder="/pages/product-detail/product-detail?id=..."
          />
        </FormItem>
        <FormItem label="排序（数字越小越靠前）">
          <InputNumber v-model:value="form.sort" :min="0" style="width: 100%" />
        </FormItem>
        <FormItem label="状态">
          <Select
            v-model:value="form.status"
            :options="[
              { label: '展示中', value: '0' },
              { label: '已停用', value: '1' },
            ]"
          />
        </FormItem>
      </Form>
    </Modal>
  </Page>
</template>
