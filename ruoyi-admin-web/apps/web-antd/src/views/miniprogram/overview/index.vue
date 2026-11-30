<script setup lang="ts">
import type { MiniProgramOverview } from '#/api/nail/miniprogram';

import { onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';

import { Page } from '@vben/common-ui';

import { Button, Card, Col, message, Row, Statistic } from 'ant-design-vue';

import { miniProgramAdminApi } from '#/api/nail/miniprogram';

const router = useRouter();
const loading = ref(false);
const data = ref<MiniProgramOverview>({
  totalProducts: 0,
  totalOrders: 0,
  totalUsers: 0,
  totalPosts: 0,
  activePosts: 0,
  totalComments: 0,
  totalCartItems: 0,
  totalFavorites: 0,
  totalHistory: 0,
});

const quickLinks = [
  {
    title: '小程序商品管理',
    desc: '维护展厅穿戴甲商品、SKU 规格、价格与上下架状态',
    path: '/miniprogram/mp-products',
  },
  {
    title: '美甲墙论坛管理',
    desc: '发布官方精选笔记、隐藏/删除违规内容、审核评论',
    path: '/miniprogram/mp-forum',
  },
  {
    title: '小程序订单管理',
    desc: '查看消费者下单记录、支付状态、手工履约与物流',
    path: '/miniprogram/mp-orders',
  },
  {
    title: '购物车与互动管理',
    desc: '实时查看小程序购物车明细、用户收藏与试戴/浏览足迹',
    path: '/miniprogram/mp-cart',
  },
  {
    title: '小程序用户与微信授权',
    desc: '查看微信授权登录用户、脱敏 OpenID 绑定、登录审计日志，支持强制下线与全景抽屉穿透',
    path: '/miniprogram/mp-users',
  },
  {
    title: '首页装修与 Banner',
    desc: '配置展厅顶部活动轮播图与推荐位，小程序实时刷新',
    path: '/miniprogram/mp-banners',
  },
  {
    title: '小程序消息推送',
    desc: '向全体或指定小程序用户发送活动公告与站内提醒',
    path: '/miniprogram/mp-notices',
  },
  {
    title: 'AI 美甲作品管理',
    desc: '审核用户 Seedream 5.0 Pro 生成的 2K 穿戴甲图并设为精选',
    path: '/miniprogram/mp-ai-works',
  },
  {
    title: '小程序售后工单',
    desc: '统一处理小程序退款、重做与售后审核',
    path: '/miniprogram/mp-aftersales',
  },
];

async function load() {
  loading.value = true;
  try {
    data.value = await miniProgramAdminApi.overview();
  } catch {
    message.error('加载小程序概览数据失败');
  } finally {
    loading.value = false;
  }
}

function go(path: string) {
  void router.push(path);
}

onMounted(() => {
  void load();
});
</script>

<template>
  <Page
    title="LUMI NAIL 小程序管理总览"
    description="独立微信小程序业务中台：一站式管理商品、美甲墙论坛、订单、购物车、收藏、足迹与用户档案"
  >
    <Row :gutter="16" class="mb-4">
      <Col :span="6">
        <Card :loading="loading" size="small">
          <Statistic title="展厅在售商品" :value="data.totalProducts" />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="loading" size="small">
          <Statistic title="小程序订单总数" :value="data.totalOrders" />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="loading" size="small">
          <Statistic
            title="微信已授权 / 总用户"
            :value="data.wechatAuthorizedUsers || 0"
            :suffix="`/ ${data.totalUsers || 0}`"
          />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="loading" size="small">
          <Statistic title="美甲墙展示笔记" :value="data.activePosts" />
        </Card>
      </Col>
    </Row>

    <Row :gutter="16" class="mb-4">
      <Col :span="6">
        <Card :loading="loading" size="small">
          <Statistic title="美甲墙评论总数" :value="data.totalComments" />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="loading" size="small">
          <Statistic title="购物车加购条目" :value="data.totalCartItems" />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="loading" size="small">
          <Statistic title="商品收藏总数" :value="data.totalFavorites" />
        </Card>
      </Col>
      <Col :span="6">
        <Card :loading="loading" size="small">
          <Statistic title="试戴与浏览足迹" :value="data.totalHistory" />
        </Card>
      </Col>
    </Row>

    <Card title="小程序核心管理模块" size="small">
      <Row :gutter="16">
        <Col v-for="item in quickLinks" :key="item.path" :span="8" class="mb-4">
          <Card hoverable size="small" @click="go(item.path)">
            <div class="mb-2 text-base font-semibold">{{ item.title }}</div>
            <div class="mb-3 text-xs text-gray-500">{{ item.desc }}</div>
            <Button size="small" type="primary" ghost>进入管理</Button>
          </Card>
        </Col>
      </Row>
    </Card>
  </Page>
</template>
