<script setup lang="ts">
import type {
  AdminAuthLogItem,
  AdminMiniProgramUser,
  AdminUserDetail,
  MiniProgramOverview,
} from '#/api/nail/miniprogram';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Avatar,
  Button,
  Card,
  Col,
  Descriptions,
  DescriptionsItem,
  Drawer,
  Image,
  Input,
  message,
  Popconfirm,
  Row,
  Select,
  Space,
  Statistic,
  Table,
  TabPane,
  Tabs,
  Tag,
} from 'ant-design-vue';

import { miniProgramAdminApi } from '#/api/nail/miniprogram';

const activeTab = ref('users');
const overviewLoading = ref(false);
const overview = ref<MiniProgramOverview>({
  totalProducts: 0,
  totalOrders: 0,
  totalUsers: 0,
  wechatAuthorizedUsers: 0,
  todayLoginCount: 0,
  totalLoginLogs: 0,
  totalPosts: 0,
  activePosts: 0,
  totalComments: 0,
  totalCartItems: 0,
  totalFavorites: 0,
  totalHistory: 0,
});

const keyword = ref('');
const authStatusFilter = ref<string | undefined>();
const loading = ref(false);
const users = ref<AdminMiniProgramUser[]>([]);

const logsLoading = ref(false);
const authLogs = ref<AdminAuthLogItem[]>([]);
const logFilter = reactive({
  keyword: '',
  action: undefined as string | undefined,
  identityType: undefined as string | undefined,
  outcome: undefined as string | undefined,
});

const detailOpen = ref(false);
const detailLoading = ref(false);
const currentUser = ref<AdminMiniProgramUser | null>(null);
const detail = ref<AdminUserDetail | null>(null);

const ACTION_META: Record<string, { color: string; label: string }> = {
  ADMIN_DISABLE: { label: '后台禁用', color: 'red' },
  ADMIN_ENABLE: { label: '后台启用', color: 'green' },
  BIND: { label: '绑定身份', color: 'purple' },
  FORCE_LOGOUT: { label: '强制下线', color: 'orange' },
  LOGIN: { label: '身份登录', color: 'blue' },
  LOGOUT: { label: '主动退出', color: 'default' },
  REFRESH: { label: '令牌续签', color: 'cyan' },
  SESSION_LOGIN: { label: '会话签发', color: 'green' },
  SMS_SEND: { label: '发送验证码', color: 'default' },
};

const IDENTITY_META: Record<string, { color: string; label: string }> = {
  ADMIN: { label: '后台操作', color: 'orange' },
  PHONE: { label: '手机号', color: 'blue' },
  SESSION: { label: '会话令牌', color: 'default' },
  WECHAT: { label: '微信授权', color: 'green' },
  WECHAT_OPENID: { label: '微信 OpenID', color: 'green' },
  WECHAT_PHONE: { label: '微信手机号', color: 'cyan' },
  WECHAT_UNIONID: { label: '微信 UnionID', color: 'lime' },
};

function fmtYuan(cent: number) {
  return `¥${((cent || 0) / 100).toFixed(2)}`;
}

function fullImgUrl(url: string) {
  if (!url) return '';
  if (/^https?:\/\//i.test(url)) return url;
  return `/api${url}`;
}

function authStatusMeta(status?: string) {
  if (status === 'WECHAT_AUTHORIZED') {
    return { label: '微信已授权', color: 'green' };
  }
  if (status === 'PHONE_AUTHORIZED') {
    return { label: '手机已登录', color: 'blue' };
  }
  return { label: '未授权/访客', color: 'default' };
}

function authChannelLabel(channel?: string) {
  if (channel === 'WECHAT_MINI') return '微信小程序';
  if (channel === 'WECHAT_MINI_DEV') return '小程序联调';
  if (channel === 'SMS') return '短信登录';
  return '-';
}

function actionTag(action?: string) {
  if (!action) return { label: '-', color: 'default' };
  return ACTION_META[action] ?? { label: action, color: 'default' };
}

function identityTag(identityType?: string) {
  if (!identityType) return { label: '-', color: 'default' };
  return IDENTITY_META[identityType] ?? { label: identityType, color: 'default' };
}

function splitIdentityTypes(raw?: string) {
  if (!raw) return [];
  return raw
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);
}

async function loadOverview() {
  overviewLoading.value = true;
  try {
    overview.value = await miniProgramAdminApi.overview();
  } catch {
    // 忽略概览统计次要失败，避免阻断主表
  } finally {
    overviewLoading.value = false;
  }
}

async function loadUsers() {
  loading.value = true;
  try {
    users.value =
      (await miniProgramAdminApi.listUsers({
        keyword: keyword.value.trim() || undefined,
        authStatus: authStatusFilter.value || undefined,
      })) || [];
  } catch {
    message.error('加载小程序用户档案失败');
  } finally {
    loading.value = false;
  }
}

async function loadAuthLogs() {
  logsLoading.value = true;
  try {
    authLogs.value =
      (await miniProgramAdminApi.listAuthLogs({
        keyword: logFilter.keyword.trim() || undefined,
        action: logFilter.action || undefined,
        identityType: logFilter.identityType || undefined,
        outcome: logFilter.outcome || undefined,
      })) || [];
  } catch {
    message.error('加载微信授权审计日志失败');
  } finally {
    logsLoading.value = false;
  }
}

function refreshAll() {
  void loadOverview();
  if (activeTab.value === 'logs') {
    void loadAuthLogs();
  } else {
    void loadUsers();
  }
}

function onTabChange(key: number | string) {
  if (String(key) === 'logs' && authLogs.value.length === 0) {
    void loadAuthLogs();
  }
}

async function openDetail(row: AdminMiniProgramUser) {
  currentUser.value = row;
  detailOpen.value = true;
  detailLoading.value = true;
  try {
    detail.value = await miniProgramAdminApi.userDetail(String(row.consumerId));
  } catch {
    message.error('加载用户详情失败');
  } finally {
    detailLoading.value = false;
  }
}

async function toggleStatus(row: AdminMiniProgramUser) {
  const next = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE';
  try {
    await miniProgramAdminApi.updateUserStatus(String(row.consumerId), next);
    message.success(next === 'ACTIVE' ? '已恢复启用' : '已禁用并撤销当前登录态');
    await Promise.all([loadUsers(), loadOverview()]);
    if (activeTab.value === 'logs') {
      void loadAuthLogs();
    }
  } catch {
    message.error('状态更新失败');
  }
}

async function forceLogout(row: AdminMiniProgramUser) {
  try {
    await miniProgramAdminApi.forceLogoutUser(String(row.consumerId));
    message.success('已强制下线，该用户需重新授权登录');
    void loadOverview();
    if (activeTab.value === 'logs') {
      void loadAuthLogs();
    }
  } catch {
    message.error('强制下线失败');
  }
}

onMounted(() => {
  void Promise.all([loadOverview(), loadUsers()]);
});
</script>

<template>
  <Page
    title="小程序用户与微信授权管理"
    description="集中记录与管理微信小程序授权登录用户、脱敏 OpenID 身份绑定、协议同意版本、登录频次与全链路安全审计日志"
  >
    <!-- 顶部 KPI 概览 -->
    <Row :gutter="16" class="mb-4">
      <Col :span="6">
        <Card :loading="overviewLoading" size="small">
          <Statistic title="注册小程序用户" :value="overview.totalUsers || 0" />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="overviewLoading" size="small">
          <Statistic
            title="微信已授权用户"
            :value="overview.wechatAuthorizedUsers || 0"
            :value-style="{ color: '#1E6B3A' }"
          />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="overviewLoading" size="small">
          <Statistic
            title="今日授权/登录人次"
            :value="overview.todayLoginCount || 0"
            :value-style="{ color: '#9A7942' }"
          />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="overviewLoading" size="small">
          <Statistic
            title="累计认证审计记录"
            :value="overview.totalLoginLogs || 0"
          />
        </Card>
      </Col>
    </Row>

    <Card size="small">
      <Tabs v-model:active-key="activeTab" @change="onTabChange">
        <!-- Tab 1: 用户与微信授权档案 -->
        <TabPane key="users" tab="微信授权用户档案">
          <Space class="mb-4" wrap>
            <Input
              v-model:value="keyword"
              placeholder="搜索昵称 / 用户ID / 手机号 / 脱敏OpenID"
              allow-clear
              style="width: 280px"
              @press-enter="loadUsers"
            />
            <Select
              v-model:value="authStatusFilter"
              placeholder="授权状态"
              allow-clear
              style="width: 150px"
              :options="[
                { label: '微信已授权', value: 'WECHAT_AUTHORIZED' },
                { label: '未授权/访客', value: 'GUEST' },
              ]"
              @change="loadUsers"
            />
            <Button type="primary" @click="loadUsers">查询</Button>
            <Button @click="refreshAll">刷新</Button>
          </Space>

          <Table
            :data-source="users"
            :loading="loading"
            row-key="consumerId"
            :scroll="{ x: 1380 }"
            :columns="[
              { title: '用户', key: 'user', width: 220, fixed: 'left' },
              { title: '微信授权状态', key: 'auth', width: 190 },
              { title: '已绑定身份', key: 'identities', width: 170 },
              { title: '联系电话', dataIndex: 'phone', width: 130 },
              { title: '登录统计', key: 'loginStat', width: 185 },
              { title: '授权时间 / 协议', key: 'authTime', width: 185 },
              { title: '设备 / 尺码', key: 'device', width: 200 },
              { title: '账号状态', key: 'status', width: 92 },
              { title: '操作', key: 'action', fixed: 'right', width: 200 },
            ]"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'user'">
                <Space>
                  <Avatar :src="fullImgUrl(record.avatarUrl)" :size="36">
                    {{ (record.nickname || 'U').slice(0, 1) }}
                  </Avatar>
                  <div>
                    <div class="font-medium">{{ record.nickname }}</div>
                    <div class="text-xs text-gray-400">
                      ID: {{ record.consumerId }}
                    </div>
                  </div>
                </Space>
              </template>

              <template v-else-if="column.key === 'auth'">
                <Space direction="vertical" :size="2">
                  <Space :size="4">
                    <Tag :color="authStatusMeta(record.authStatus).color">
                      {{ authStatusMeta(record.authStatus).label }}
                    </Tag>
                    <span v-if="record.authChannel" class="text-xs text-gray-400">
                      {{ authChannelLabel(record.authChannel) }}
                    </span>
                  </Space>
                  <div
                    v-if="record.openidMasked"
                    class="text-xs text-gray-500 font-mono"
                  >
                    {{ record.openidMasked }}
                  </div>
                </Space>
              </template>

              <template v-else-if="column.key === 'identities'">
                <Space wrap :size="4">
                  <Tag
                    v-for="idType in splitIdentityTypes(record.identityTypes)"
                    :key="idType"
                    :color="identityTag(idType).color"
                  >
                    {{ identityTag(idType).label }}
                  </Tag>
                  <span
                    v-if="splitIdentityTypes(record.identityTypes).length === 0"
                    class="text-xs text-gray-400"
                  >
                    -
                  </span>
                </Space>
              </template>

              <template v-else-if="column.key === 'loginStat'">
                <div class="text-sm font-medium">
                  累计 {{ record.loginCount || 0 }} 次
                </div>
                <div class="text-xs text-gray-400">
                  最近：{{ record.lastLoginAt || record.createTime || '-' }}
                </div>
              </template>

              <template v-else-if="column.key === 'authTime'">
                <div class="text-xs">
                  {{ record.authorizedAt || '-' }}
                </div>
                <div
                  v-if="record.agreedTermsVersion"
                  class="text-xs text-gray-400"
                >
                  协议 {{ record.agreedTermsVersion }}
                </div>
              </template>

              <template v-else-if="column.key === 'device'">
                <div class="text-xs text-gray-700">
                  {{ record.deviceInfo || '未上报设备' }}
                </div>
                <div class="text-xs text-gray-400">
                  {{ record.nailSize || '-' }} · {{ record.preferredShape || '-' }}
                </div>
              </template>

              <template v-else-if="column.key === 'status'">
                <Tag :color="record.status === 'ACTIVE' ? 'green' : 'red'">
                  {{ record.status === 'ACTIVE' ? '正常' : '已禁用' }}
                </Tag>
              </template>

              <template v-else-if="column.key === 'action'">
                <Space :size="4">
                  <Button size="small" type="link" @click="openDetail(record)">
                    详情
                  </Button>
                  <Popconfirm
                    title="强制下线将立即使该用户当前小程序登录态失效，确认执行？"
                    @confirm="forceLogout(record)"
                  >
                    <Button size="small" type="link">下线</Button>
                  </Popconfirm>
                  <Popconfirm
                    :title="
                      record.status === 'ACTIVE'
                        ? '确定禁用该用户并使其下线？'
                        : '确定恢复启用该用户？'
                    "
                    @confirm="toggleStatus(record)"
                  >
                    <Button
                      :danger="record.status === 'ACTIVE'"
                      size="small"
                      type="link"
                    >
                      {{ record.status === 'ACTIVE' ? '禁用' : '启用' }}
                    </Button>
                  </Popconfirm>
                </Space>
              </template>
            </template>
          </Table>
        </TabPane>

        <!-- Tab 2: 微信授权与登录审计日志 -->
        <TabPane key="logs" tab="微信授权与登录审计日志">
          <Space class="mb-4" wrap>
            <Input
              v-model:value="logFilter.keyword"
              placeholder="搜索用户昵称 / 用户ID / RequestId"
              allow-clear
              style="width: 260px"
              @press-enter="loadAuthLogs"
            />
            <Select
              v-model:value="logFilter.action"
              placeholder="操作动作"
              allow-clear
              style="width: 145px"
              :options="[
                { label: '身份登录 LOGIN', value: 'LOGIN' },
                { label: '会话签发 SESSION_LOGIN', value: 'SESSION_LOGIN' },
                { label: '绑定身份 BIND', value: 'BIND' },
                { label: '主动退出 LOGOUT', value: 'LOGOUT' },
                { label: '后台强制下线', value: 'FORCE_LOGOUT' },
                { label: '令牌续签 REFRESH', value: 'REFRESH' },
              ]"
              @change="loadAuthLogs"
            />
            <Select
              v-model:value="logFilter.identityType"
              placeholder="认证方式"
              allow-clear
              style="width: 155px"
              :options="[
                { label: '微信 OpenID', value: 'WECHAT_OPENID' },
                { label: '微信授权', value: 'WECHAT' },
                { label: '微信手机号', value: 'WECHAT_PHONE' },
                { label: '短信手机号', value: 'PHONE' },
                { label: '后台操作', value: 'ADMIN' },
              ]"
              @change="loadAuthLogs"
            />
            <Select
              v-model:value="logFilter.outcome"
              placeholder="执行结果"
              allow-clear
              style="width: 120px"
              :options="[
                { label: '成功', value: 'SUCCESS' },
                { label: '失败/拦截', value: 'FAILED' },
              ]"
              @change="loadAuthLogs"
            />
            <Button type="primary" @click="loadAuthLogs">查询日志</Button>
          </Space>

          <Table
            :data-source="authLogs"
            :loading="logsLoading"
            row-key="id"
            :scroll="{ x: 1200 }"
            :columns="[
              { title: '发生时间', dataIndex: 'createTime', width: 180 },
              { title: '用户', key: 'user', width: 200 },
              { title: '动作', key: 'action', width: 120 },
              { title: '认证方式', key: 'identityType', width: 130 },
              { title: '结果', key: 'outcome', width: 140 },
              { title: '脱敏标识 / 设备', key: 'extra', width: 210 },
              { title: '网络指纹', dataIndex: 'networkFingerprint', width: 140 },
              { title: '追踪 RequestId', dataIndex: 'requestId', width: 220 },
            ]"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'user'">
                <Space>
                  <Avatar :src="fullImgUrl(record.avatarUrl)" :size="28">
                    {{ (record.consumerName || 'U').slice(0, 1) }}
                  </Avatar>
                  <div>
                    <div class="text-sm font-medium">
                      {{ record.consumerName }}
                    </div>
                    <div class="text-xs text-gray-400">
                      ID: {{ record.consumerId || '-' }}
                    </div>
                  </div>
                </Space>
              </template>
              <template v-else-if="column.key === 'action'">
                <Tag :color="actionTag(record.action).color">
                  {{ actionTag(record.action).label }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'identityType'">
                <Tag :color="identityTag(record.identityType).color">
                  {{ identityTag(record.identityType).label }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'outcome'">
                <Tag :color="record.outcomeCode === 'SUCCESS' ? 'green' : 'red'">
                  {{
                    record.outcomeCode === 'SUCCESS'
                      ? '成功'
                      : record.outcomeCode
                  }}
                </Tag>
              </template>
              <template v-else-if="column.key === 'extra'">
                <div class="text-xs font-mono text-gray-600">
                  {{ record.openidMasked || '-' }}
                </div>
                <div v-if="record.deviceInfo" class="text-xs text-gray-400">
                  {{ record.deviceInfo }}
                </div>
              </template>
            </template>
          </Table>
        </TabPane>
      </Tabs>
    </Card>

    <!-- 用户全景详情抽屉 -->
    <Drawer
      v-model:open="detailOpen"
      :title="`用户全景档案 · ${currentUser?.nickname || ''}`"
      width="760"
    >
      <div v-if="detailLoading" class="py-8 text-center text-gray-400">
        加载中...
      </div>
      <template v-else-if="detail">
        <Descriptions :column="2" bordered size="small" class="mb-4">
          <DescriptionsItem label="用户昵称">
            {{ detail.nickname || currentUser?.nickname }}
          </DescriptionsItem>
          <DescriptionsItem label="微信授权状态">
            <Tag :color="authStatusMeta(detail.profile?.authStatus).color">
              {{ authStatusMeta(detail.profile?.authStatus).label }}
            </Tag>
            <span class="ml-1 text-xs text-gray-400">
              {{ authChannelLabel(detail.profile?.authChannel) }}
            </span>
          </DescriptionsItem>
          <DescriptionsItem label="脱敏 OpenID">
            <span class="font-mono text-xs">
              {{ detail.profile?.openidMasked || '-' }}
            </span>
          </DescriptionsItem>
          <DescriptionsItem label="联系电话">
            {{ detail.profile?.phone || '-' }}
          </DescriptionsItem>
          <DescriptionsItem label="首次/确认授权时间">
            {{ detail.profile?.authorizedAt || '-' }}
          </DescriptionsItem>
          <DescriptionsItem label="最近登录 / 累计次数">
            {{ detail.profile?.lastLoginAt || '-' }}（{{
              detail.profile?.loginCount || 0
            }}
            次）
          </DescriptionsItem>
          <DescriptionsItem label="最近设备 / IP">
            {{ detail.profile?.deviceInfo || '-' }} /
            {{ detail.profile?.lastLoginIp || '-' }}
          </DescriptionsItem>
          <DescriptionsItem label="同意协议版本">
            {{ detail.profile?.agreedTermsVersion || '-' }}
          </DescriptionsItem>
          <DescriptionsItem label="收货地址" :span="2">
            {{ detail.profile?.address || '-' }}
          </DescriptionsItem>
          <DescriptionsItem label="甲片尺码">
            {{ detail.profile?.nailSize || '-' }}
          </DescriptionsItem>
          <DescriptionsItem label="偏好甲型 / 肤色">
            {{ detail.profile?.preferredShape || '-' }} /
            {{ detail.profile?.skinTone || '-' }}
          </DescriptionsItem>
        </Descriptions>

        <Tabs>
          <TabPane
            key="loginLogs"
            :tab="`授权与登录记录 (${(detail.loginLogs || []).length})`"
          >
            <Table
              :data-source="detail.loginLogs || []"
              row-key="id"
              size="small"
              :pagination="false"
              :columns="[
                { title: '时间', dataIndex: 'createTime', width: 170 },
                { title: '动作', key: 'action', width: 105 },
                { title: '方式', key: 'identityType', width: 115 },
                { title: '结果', key: 'outcome', width: 100 },
                { title: '网络指纹', dataIndex: 'networkFingerprint' },
              ]"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'action'">
                  <Tag :color="actionTag(record.action).color">
                    {{ actionTag(record.action).label }}
                  </Tag>
                </template>
                <template v-else-if="column.key === 'identityType'">
                  <Tag :color="identityTag(record.identityType).color">
                    {{ identityTag(record.identityType).label }}
                  </Tag>
                </template>
                <template v-else-if="column.key === 'outcome'">
                  <Tag
                    :color="record.outcomeCode === 'SUCCESS' ? 'green' : 'red'"
                  >
                    {{
                      record.outcomeCode === 'SUCCESS'
                        ? '成功'
                        : record.outcomeCode
                    }}
                  </Tag>
                </template>
              </template>
            </Table>
          </TabPane>

          <TabPane
            key="identities"
            :tab="`绑定身份 (${(detail.identities || []).length})`"
          >
            <Table
              :data-source="detail.identities || []"
              row-key="id"
              size="small"
              :pagination="false"
              :columns="[
                { title: '身份类型', key: 'type', width: 130 },
                { title: 'AppId / 命名空间', dataIndex: 'appId', width: 190 },
                { title: 'HMAC 脱敏摘要', dataIndex: 'externalHashMasked' },
                { title: '绑定时间', dataIndex: 'createTime', width: 170 },
              ]"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'type'">
                  <Tag :color="identityTag(record.identityType).color">
                    {{ identityTag(record.identityType).label }}
                  </Tag>
                </template>
              </template>
            </Table>
          </TabPane>

          <TabPane key="orders" :tab="`订单 (${detail.orders.length})`">
            <Table
              :data-source="detail.orders"
              row-key="id"
              size="small"
              :pagination="false"
              :columns="[
                { title: '订单号', dataIndex: 'shortNo' },
                { title: '状态', dataIndex: 'orderStatus' },
                { title: '支付', dataIndex: 'paymentStatus' },
                { title: '金额', key: 'amt' },
                { title: '时间', dataIndex: 'createTime' },
              ]"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'amt'">
                  {{ fmtYuan(record.totalAmount) }}
                </template>
              </template>
            </Table>
          </TabPane>

          <TabPane key="carts" :tab="`购物车 (${detail.carts.length})`">
            <Table
              :data-source="detail.carts"
              row-key="id"
              size="small"
              :pagination="false"
              :columns="[
                { title: '商品', dataIndex: 'productName' },
                { title: '规格', dataIndex: 'skuName' },
                { title: '数量', dataIndex: 'qty' },
                { title: '单价', key: 'amt' },
              ]"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'amt'">
                  {{ fmtYuan(record.priceCent) }}
                </template>
              </template>
            </Table>
          </TabPane>

          <TabPane key="favs" :tab="`收藏 (${detail.favorites.length})`">
            <Table
              :data-source="detail.favorites"
              row-key="id"
              size="small"
              :pagination="false"
              :columns="[
                { title: '类型', dataIndex: 'targetType' },
                { title: '标题', dataIndex: 'title' },
                { title: '时间', dataIndex: 'createTime' },
              ]"
            />
          </TabPane>

          <TabPane key="ai" :tab="`AI 作品 (${detail.aiArtworks.length})`">
            <Table
              :data-source="detail.aiArtworks"
              row-key="id"
              size="small"
              :pagination="false"
              :columns="[
                { title: '成图', key: 'img', width: 80 },
                { title: '提示词', dataIndex: 'prompt' },
                { title: '模型', dataIndex: 'modelUsed', width: 150 },
              ]"
            >
              <template #bodyCell="{ column, record }">
                <template v-if="column.key === 'img'">
                  <Image
                    v-if="record.resultImageUrl"
                    :src="fullImgUrl(record.resultImageUrl)"
                    :width="48"
                    :height="48"
                  />
                </template>
              </template>
            </Table>
          </TabPane>
        </Tabs>
      </template>
    </Drawer>
  </Page>
</template>
