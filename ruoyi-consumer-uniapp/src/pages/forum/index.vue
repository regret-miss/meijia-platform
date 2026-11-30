<script setup lang="ts">
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import LumiTabbar from '@/components/LumiTabbar.vue'
import {
  listHotTopics,
  listPosts,
  reactPost,
  type CommunityPost,
  type HotTopic
} from '@/api/community'
import { formatCent } from '@/utils/format'
import { showError } from '@/utils/request'

const tabs = [
  { key: 'all', label: '全部' },
  { key: 'daily', label: '美甲日常' },
  { key: 'match', label: '找搭子' },
  { key: 'qa', label: '问答' },
  { key: 'review', label: '测评吐槽' }
]

const activeCat = ref('all')
const posts = ref<CommunityPost[]>([])
const topics = ref<HotTopic[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const [p, t] = await Promise.all([listPosts(activeCat.value, 30), listHotTopics()])
    posts.value = p || []
    topics.value = t || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '美甲墙加载失败')
  } finally {
    loading.value = false
  }
}

onShow(() => {
  void load()
})

function switchCat(cat: string) {
  if (activeCat.value === cat) return
  activeCat.value = cat
  void load()
}

function openPost(id: string) {
  uni.navigateTo({ url: `/pages-sub/forum/detail?id=${id}` })
}

function goPublish() {
  uni.navigateTo({ url: '/pages-sub/forum/publish' })
}

async function onLike(post: CommunityPost) {
  try {
    const res = await reactPost(post.id, 'LIKE')
    post.liked = res.active
    post.likeCount = res.likeCount
  } catch (e) {
    showError(e instanceof Error ? e.message : '请先登录后互动')
  }
}
</script>

<template>
  <view class="page">
    <view class="hero-card">
      <view class="row">
        <view>
          <view class="hero-title">LUMI 美甲墙</view>
          <view class="hero-sub">分享上手实拍 · 找拼单搭子 · 交流显白甲型</view>
        </view>
        <button class="pub-btn" @tap="goPublish">+ 发笔记</button>
      </view>
    </view>

    <view v-if="topics.length > 0" class="card">
      <view class="list-title">热门话题榜</view>
      <view class="topic-grid">
        <view v-for="t in topics" :key="t.topicTag" class="topic-pill">
          <text class="rank">{{ t.rank }}</text>
          <text class="topic-name">{{ t.topicTag }}</text>
          <text class="muted" style="font-size: 20rpx;">{{ t.totalViews }} 浏览</text>
        </view>
      </view>
    </view>

    <scroll-view scroll-x class="cat-bar">
      <view class="cat-list">
        <view
          v-for="tab in tabs"
          :key="tab.key"
          class="cat-chip"
          :class="{ active: activeCat === tab.key }"
          @tap="switchCat(tab.key)"
        >
          {{ tab.label }}
        </view>
      </view>
    </scroll-view>

    <view v-if="loading" class="card"><view class="empty">加载中...</view></view>
    <view v-else-if="posts.length === 0" class="card"><view class="empty">暂无笔记，快来发布第一条吧</view></view>

    <view v-for="post in posts" :key="post.id" class="card post-card" @tap="openPost(post.id)">
      <view class="row" style="margin-bottom: 14rpx;">
        <view class="row" style="gap: 14rpx;">
          <image :src="post.authorAvatar" mode="aspectFill" class="avatar" />
          <view>
            <view style="font-weight: 600; font-size: 26rpx;">{{ post.authorName }}</view>
            <view class="muted" style="font-size: 22rpx;">{{ post.topicTag }}</view>
          </view>
        </view>
        <text class="tag-chip">{{ post.category }}</text>
      </view>

      <view class="post-title">{{ post.title }}</view>
      <view class="post-content">{{ post.content }}</view>

      <view v-if="post.images && post.images.length > 0" class="img-row">
        <image
          v-for="(img, idx) in post.images.slice(0, 3)"
          :key="idx"
          :src="img"
          mode="aspectFill"
          class="post-img"
        />
      </view>

      <view v-if="post.linkedProductName" class="linked-prod">
        <text class="muted" style="font-size: 22rpx;">同款推荐：</text>
        <text style="font-size: 24rpx; font-weight: 600; flex: 1;">{{ post.linkedProductName }}</text>
        <text class="price">{{ formatCent(post.linkedProductPriceCent) }}</text>
      </view>

      <view class="row post-footer" @tap.stop>
        <text class="muted" style="font-size: 22rpx;">{{ post.viewCount }} 浏览 · {{ post.commentCount }} 评论</text>
        <view class="like-btn" :class="{ liked: post.liked }" @tap="onLike(post)">
          {{ post.liked ? '♥' : '♡' }} {{ post.likeCount }}
        </view>
      </view>
    </view>

    <LumiTabbar active="forum" />
  </view>
</template>

<style scoped>
.hero-card {
  background: linear-gradient(135deg, #e7f6e2, #f5fbf2);
  border-radius: 24rpx;
  padding: 28rpx;
  margin-bottom: 20rpx;
}
.hero-title {
  font-size: 36rpx;
  font-weight: 700;
  color: #1f3d23;
}
.hero-sub {
  font-size: 22rpx;
  color: #5d7461;
  margin-top: 6rpx;
}
.pub-btn {
  margin: 0;
  background: #2f7d32;
  color: #ffffff;
  border-radius: 36rpx;
  font-size: 24rpx;
  padding: 0 28rpx;
  height: 64rpx;
  line-height: 64rpx;
}
.topic-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
}
.topic-pill {
  background: #f4f8f3;
  border-radius: 16rpx;
  padding: 10rpx 16rpx;
  display: flex;
  align-items: center;
  gap: 8rpx;
}
.rank {
  width: 30rpx;
  height: 30rpx;
  border-radius: 15rpx;
  background: #4fa328;
  color: #fff;
  font-size: 20rpx;
  text-align: center;
  line-height: 30rpx;
}
.topic-name {
  font-size: 24rpx;
  font-weight: 600;
}
.cat-bar {
  white-space: nowrap;
  margin-bottom: 20rpx;
}
.cat-list {
  display: inline-flex;
  gap: 14rpx;
}
.cat-chip {
  padding: 12rpx 28rpx;
  border-radius: 32rpx;
  background: #ffffff;
  color: #5d6c61;
  font-size: 26rpx;
}
.cat-chip.active {
  background: #2f7d32;
  color: #ffffff;
  font-weight: 600;
}
.avatar {
  width: 64rpx;
  height: 64rpx;
  border-radius: 32rpx;
  background: #eee;
}
.tag-chip {
  font-size: 20rpx;
  padding: 4rpx 14rpx;
  border-radius: 20rpx;
  background: #eef6ec;
  color: #2f7d32;
}
.post-title {
  font-size: 30rpx;
  font-weight: 700;
  margin-bottom: 8rpx;
}
.post-content {
  font-size: 26rpx;
  color: #4b554e;
  line-height: 1.5;
  margin-bottom: 14rpx;
}
.img-row {
  display: flex;
  gap: 12rpx;
  margin-bottom: 14rpx;
}
.post-img {
  width: 200rpx;
  height: 200rpx;
  border-radius: 16rpx;
  background: #f2f4f2;
}
.linked-prod {
  display: flex;
  align-items: center;
  gap: 8rpx;
  padding: 12rpx 16rpx;
  background: #f7faf6;
  border-radius: 12rpx;
  margin-bottom: 14rpx;
}
.price {
  color: #2f7d32;
  font-weight: 700;
  font-size: 26rpx;
}
.post-footer {
  padding-top: 12rpx;
  border-top: 1rpx solid #f0f2f0;
}
.like-btn {
  padding: 6rpx 20rpx;
  border-radius: 24rpx;
  background: #f5f7f5;
  font-size: 24rpx;
  color: #5b695e;
}
.like-btn.liked {
  background: #ffeef0;
  color: #e53935;
}
</style>
