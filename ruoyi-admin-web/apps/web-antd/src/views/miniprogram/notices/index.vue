<script setup lang="ts">
import type {
  AdminMiniProgramUser,
  AdminNotificationItem,
} from '#/api/nail/miniprogram';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Form,
  FormItem,
  Input,
  message,
  Modal,
  Select,
  Space,
  Table,
  Tag,
  Textarea,
} from 'ant-design-vue';

import { miniProgramAdminApi } from '#/api/nail/miniprogram';

const loading = ref(false);
const rows = ref<AdminNotificationItem[]>([]);
const users = ref<AdminMiniProgramUser[]>([]);
const sendOpen = ref(false);
const sending = ref(false);

const form = reactive({
  consumerId: '' as string,
  bizType: 'ACTIVITY',
  title: '',
  body: '',
});

async function load() {
  loading.value = true;
  try {
    const [n, u] = await Promise.all([
      miniProgramAdminApi.listNotifications(),
      miniProgramAdminApi.listUsers(),
    ]);
    rows.value = n || [];
    users.value = u || [];
  } catch {
    message.error('加载消息推送记录失败');
  } finally {
    loading.value = false;
  }
}

async function handleSend() {
  if (!form.title.trim() || !form.body.trim()) {
    message.warning('请填写通知标题和正文');
    return;
  }
  sending.value = true;
  try {
    const res = await miniProgramAdminApi.sendNotification({
      consumerId: form.consumerId ? String(form.consumerId) : null,
      bizType: form.bizType,
      title: form.title.trim(),
      body: form.body.trim(),
    });
    message.success(`发送成功，已推送给 ${res.sentCount} 位小程序用户`);
    sendOpen.value = false;
    form.title = '';
    form.body = '';
    await load();
  } catch {
    message.error('推送失败');
  } finally {
    sending.value = false;
  }
}

onMounted(() => {
  void load();
});
</script>

<template>
  <Page
    title="小程序站内消息推送"
    description="向全体或指定小程序用户发送活动公告、上新提醒或订单通知，用户点顶部铃铛即可实时查看"
  >
    <Card class="mb-4" size="small">
      <Space>
        <Button type="primary" @click="sendOpen = true">+ 发送站内通知</Button>
        <Button @click="load">刷新记录</Button>
      </Space>
    </Card>

    <Card size="small">
      <Table
        :data-source="rows"
        :loading="loading"
        row-key="id"
        :columns="[
          { title: '接收用户', dataIndex: 'consumerName', width: 140 },
          { title: '分类', dataIndex: 'bizType', width: 110 },
          { title: '通知标题', dataIndex: 'title', width: 220 },
          { title: '正文内容', dataIndex: 'body' },
          { title: '状态', key: 'read', width: 90 },
          { title: '发送时间', dataIndex: 'createTime', width: 170 },
        ]"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'read'">
            <Tag :color="record.readFlag ? 'default' : 'blue'">
              {{ record.readFlag ? '已读' : '未读' }}
            </Tag>
          </template>
        </template>
      </Table>
    </Card>

    <Modal
      v-model:open="sendOpen"
      title="推送小程序站内消息"
      :confirm-loading="sending"
      @ok="handleSend"
    >
      <Form layout="vertical">
        <FormItem label="接收对象">
          <Select
            v-model:value="form.consumerId"
            :options="[
              { label: '全体活跃小程序用户', value: '' },
              ...users.map((u) => ({
                label: `${u.nickname} (ID: ${u.consumerId})`,
                value: String(u.consumerId),
              })),
            ]"
          />
        </FormItem>
        <FormItem label="消息类型">
          <Select
            v-model:value="form.bizType"
            :options="[
              { label: '活动公告', value: 'ACTIVITY' },
              { label: '新品上新', value: 'NEW_ARRIVAL' },
              { label: '订单提醒', value: 'ORDER' },
              { label: '系统通知', value: 'SYSTEM' },
            ]"
          />
        </FormItem>
        <FormItem label="标题" required>
          <Input
            v-model:value="form.title"
            placeholder="例如：非遗湘绣新款穿戴甲限时立减"
          />
        </FormItem>
        <FormItem label="正文" required>
          <Textarea
            v-model:value="form.body"
            :rows="4"
            placeholder="输入推送给小程序用户的详细通知内容"
          />
        </FormItem>
      </Form>
    </Modal>
  </Page>
</template>
