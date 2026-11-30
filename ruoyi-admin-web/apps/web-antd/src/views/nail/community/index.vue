<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';

import type {
  AdminCommunityComment,
  AdminCommunityPost,
  CommunityStats,
} from '#/api/nail/community';

import { onMounted, reactive, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  Button,
  Card,
  Col,
  Drawer,
  Form,
  FormItem,
  Image,
  Input,
  message,
  Modal,
  Popconfirm,
  Row,
  Select,
  Space,
  Statistic,
  Table,
  Tag,
  Textarea,
} from 'ant-design-vue';

import { communityAdminApi } from '#/api/nail/community';

const CATEGORY_OPTIONS = [
  { label: '全部分类', value: 'all' },
  { label: '美甲日常', value: 'daily' },
  { label: '找搭子', value: 'match' },
  { label: '问答', value: 'qa' },
  { label: '测评吐槽', value: 'review' },
];

const STATUS_OPTIONS = [
  { label: '全部状态', value: '' },
  { label: '展示中', value: '0' },
  { label: '已隐藏', value: '1' },
];

const loading = ref(false);
const stats = ref<CommunityStats>({
  totalPosts: 0,
  activePosts: 0,
  totalComments: 0,
  totalCartItems: 0,
  totalFavorites: 0,
  totalHistory: 0,
});
const posts = ref<AdminCommunityPost[]>([]);
const filter = reactive({
  category: 'all',
  status: '',
  keyword: '',
});

const publishOpen = ref(false);
const publishing = ref(false);
const publishForm = reactive({
  title: '',
  content: '',
  authorName: 'LUMI 官方美学官',
  category: 'daily',
  topicTag: '#官方精选',
  imageUrl:
    'https://images.unsplash.com/photo-1604654894610-df63bc536371?w=700&auto=format&fit=crop&q=80',
  linkedProductName: '',
});

const commentDrawerOpen = ref(false);
const currentPost = ref<AdminCommunityPost | null>(null);
const comments = ref<AdminCommunityComment[]>([]);
const commentsLoading = ref(false);
const previewOpen = ref(false);
const previewPost = ref<AdminCommunityPost | null>(null);

const columns: TableColumnsType<AdminCommunityPost> = [
  { title: 'ID', dataIndex: 'id', width: 90 },
  { title: '笔记标题', key: 'title', width: 250 },
  { title: '作者', dataIndex: 'authorName', width: 120 },
  { title: '分类', dataIndex: 'category', width: 100 },
  { title: '话题标签', dataIndex: 'topicTag', width: 130 },
  { title: '关联商品', dataIndex: 'linkedProductName', width: 170 },
  { title: '互动 (赞/藏/评/阅)', key: 'metrics', width: 170 },
  { title: '状态', key: 'status', width: 90 },
  { title: '发布时间', dataIndex: 'createTime', width: 170 },
  { title: '操作', key: 'action', fixed: 'right', width: 290 },
];

function fullImgUrl(url: string) {
  if (!url) return '';
  if (/^https?:\/\//i.test(url)) return url;
  return `/api${url}`;
}

async function togglePin(row: AdminCommunityPost) {
  try {
    await communityAdminApi.updatePin(row.id, !row.pinned);
    message.success(row.pinned ? '已取消置顶' : '已置顶至美甲墙前列');
    await loadAll();
  } catch {
    message.error('置顶操作失败');
  }
}

function openPreview(row: AdminCommunityPost) {
  previewPost.value = row;
  previewOpen.value = true;
}

async function loadAll() {
  loading.value = true;
  try {
    const [s, list] = await Promise.all([
      communityAdminApi.stats(),
      communityAdminApi.listPosts({
        category: filter.category,
        status: filter.status,
        keyword: filter.keyword.trim() || undefined,
      }),
    ]);
    stats.value = s;
    posts.value = list || [];
  } catch {
    message.error('加载美甲墙社区数据失败');
  } finally {
    loading.value = false;
  }
}

async function handlePublish() {
  if (!publishForm.title.trim() || !publishForm.content.trim()) {
    message.warning('请填写标题和正文');
    return;
  }
  publishing.value = true;
  try {
    await communityAdminApi.createPost({
      title: publishForm.title.trim(),
      content: publishForm.content.trim(),
      authorName: publishForm.authorName.trim() || 'LUMI 官方美学官',
      category: publishForm.category,
      topicTag: publishForm.topicTag.trim() || '#官方精选',
      images: publishForm.imageUrl.trim() ? [publishForm.imageUrl.trim()] : [],
      linkedProductName: publishForm.linkedProductName.trim(),
      linkedProductThumb: publishForm.imageUrl.trim(),
    });
    message.success('官方笔记已发布，小程序美甲墙已实时同步');
    publishOpen.value = false;
    publishForm.title = '';
    publishForm.content = '';
    await loadAll();
  } catch {
    message.error('发布失败');
  } finally {
    publishing.value = false;
  }
}

async function toggleStatus(row: AdminCommunityPost) {
  const next = row.status === '0' ? '1' : '0';
  try {
    await communityAdminApi.updateStatus(row.id, next);
    message.success(next === '0' ? '已恢复展示' : '已隐藏下架');
    await loadAll();
  } catch {
    message.error('状态切换失败');
  }
}

async function removePost(row: AdminCommunityPost) {
  try {
    await communityAdminApi.deletePost(row.id);
    message.success('笔记已删除');
    await loadAll();
  } catch {
    message.error('删除失败');
  }
}

async function openComments(row: AdminCommunityPost) {
  currentPost.value = row;
  commentDrawerOpen.value = true;
  commentsLoading.value = true;
  try {
    comments.value = (await communityAdminApi.listComments(row.id)) || [];
  } catch {
    message.error('加载评论失败');
  } finally {
    commentsLoading.value = false;
  }
}

async function removeComment(id: string) {
  try {
    await communityAdminApi.deleteComment(id);
    message.success('评论已删除');
    if (currentPost.value) {
      comments.value =
        (await communityAdminApi.listComments(currentPost.value.id)) || [];
    }
    await loadAll();
  } catch {
    message.error('删除评论失败');
  }
}

onMounted(() => {
  void loadAll();
});
</script>

<template>
  <Page
    title="美甲墙社区与小程序互动管理"
    description="管理 LUMI NAIL 小程序美甲墙笔记、评论审核，并实时查看购物车、收藏与试戴历史统计"
  >
    <Row :gutter="12" class="mb-4">
      <Col :span="4">
        <Card size="small">
          <Statistic title="美甲墙笔记总数" :value="stats.totalPosts" />
        </Card>
      </Col>
      <Col :span="4">
        <Card size="small">
          <Statistic title="展示中笔记" :value="stats.activePosts" />
        </Card>
      </Col>
      <Col :span="4">
        <Card size="small">
          <Statistic title="社区评论数" :value="stats.totalComments" />
        </Card>
      </Col>
      <Col :span="4">
        <Card size="small">
          <Statistic title="小程序购物车项" :value="stats.totalCartItems" />
        </Card>
      </Col>
      <Col :span="4">
        <Card size="small">
          <Statistic title="用户收藏数" :value="stats.totalFavorites" />
        </Card>
      </Col>
      <Col :span="4">
        <Card size="small">
          <Statistic title="试戴/浏览足迹" :value="stats.totalHistory" />
        </Card>
      </Col>
    </Row>

    <Card class="mb-4" size="small">
      <Space wrap>
        <Select
          v-model:value="filter.category"
          :options="CATEGORY_OPTIONS"
          style="width: 140px"
          @change="loadAll"
        />
        <Select
          v-model:value="filter.status"
          :options="STATUS_OPTIONS"
          style="width: 130px"
          @change="loadAll"
        />
        <Input
          v-model:value="filter.keyword"
          placeholder="搜索笔记标题或作者"
          allow-clear
          style="width: 220px"
          @press-enter="loadAll"
        />
        <Button type="primary" @click="loadAll">查询</Button>
        <Button type="primary" ghost @click="publishOpen = true">
          + 发布官方精选笔记
        </Button>
      </Space>
    </Card>

    <Card size="small">
      <Table
        :columns="columns"
        :data-source="posts"
        :loading="loading"
        row-key="id"
        :scroll="{ x: 1300 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'title'">
            <Space>
              <Tag v-if="record.pinned" color="volcano">置顶</Tag>
              <span>{{ record.title }}</span>
            </Space>
          </template>
          <template v-else-if="column.key === 'metrics'">
            <span>
              ♡{{ record.likeCount }} / ★{{ record.starCount }} / 评{{
                record.commentCount
              }}
              / 阅{{ record.viewCount }}
            </span>
          </template>
          <template v-else-if="column.key === 'status'">
            <Tag :color="record.status === '0' ? 'green' : 'default'">
              {{ record.status === '0' ? '展示中' : '已隐藏' }}
            </Tag>
          </template>
          <template v-else-if="column.key === 'action'">
            <Space>
              <Button size="small" type="link" @click="openPreview(record)">
                预览
              </Button>
              <Button size="small" type="link" @click="togglePin(record)">
                {{ record.pinned ? '取消置顶' : '置顶' }}
              </Button>
              <Button size="small" type="link" @click="openComments(record)">
                评论
              </Button>
              <Button size="small" type="link" @click="toggleStatus(record)">
                {{ record.status === '0' ? '隐藏' : '恢复' }}
              </Button>
              <Popconfirm
                title="确定删除该笔记及全部评论？"
                @confirm="removePost(record)"
              >
                <Button danger size="small" type="link">删除</Button>
              </Popconfirm>
            </Space>
          </template>
        </template>
      </Table>
    </Card>

    <Modal
      v-model:open="publishOpen"
      title="发布官方美甲墙笔记"
      :confirm-loading="publishing"
      @ok="handlePublish"
    >
      <Form layout="vertical">
        <FormItem label="标题" required>
          <Input v-model:value="publishForm.title" placeholder="输入笔记标题" />
        </FormItem>
        <FormItem label="正文" required>
          <Textarea
            v-model:value="publishForm.content"
            :rows="4"
            placeholder="输入笔记正文内容"
          />
        </FormItem>
        <FormItem label="分类">
          <Select
            v-model:value="publishForm.category"
            :options="CATEGORY_OPTIONS.slice(1)"
          />
        </FormItem>
        <FormItem label="话题标签">
          <Input v-model:value="publishForm.topicTag" placeholder="#官方精选" />
        </FormItem>
        <FormItem label="封面图片 URL">
          <Input v-model:value="publishForm.imageUrl" />
        </FormItem>
        <FormItem label="关联推荐商品名称（可选）">
          <Input v-model:value="publishForm.linkedProductName" />
        </FormItem>
      </Form>
    </Modal>

    <Drawer
      v-model:open="commentDrawerOpen"
      :title="`评论管理 · ${currentPost?.title || ''}`"
      width="560"
    >
      <Table
        :data-source="comments"
        :loading="commentsLoading"
        row-key="id"
        size="small"
        :pagination="false"
        :columns="[
          { title: '作者', dataIndex: 'authorName', width: 100 },
          { title: '标签', dataIndex: 'roleTag', width: 110 },
          { title: '内容', dataIndex: 'content' },
          { title: '操作', key: 'op', width: 70 },
        ]"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'op'">
            <Popconfirm
              title="删除该评论？"
              @confirm="removeComment(String(record.id))"
            >
              <Button danger size="small" type="link">删除</Button>
            </Popconfirm>
          </template>
        </template>
      </Table>
    </Drawer>

    <Modal
      v-model:open="previewOpen"
      :title="previewPost?.title || '笔记预览'"
      :footer="null"
      width="620"
    >
      <template v-if="previewPost">
        <div class="mb-2 text-xs text-gray-500">
          作者：{{ previewPost.authorName }} · {{ previewPost.topicTag }} ·
          {{ previewPost.createTime }}
        </div>
        <div class="mb-4 whitespace-pre-wrap text-sm">
          {{ previewPost.content }}
        </div>
        <Space v-if="previewPost.images?.length" wrap>
          <Image
            v-for="(img, idx) in previewPost.images"
            :key="idx"
            :src="fullImgUrl(img)"
            :width="150"
            :height="150"
          />
        </Space>
      </template>
    </Modal>
  </Page>
</template>
