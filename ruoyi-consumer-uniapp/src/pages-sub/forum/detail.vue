<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import {
  addComment,
  getPostDetail,
  likeComment,
  reactPost,
  type CommunityComment,
  type CommunityPost
} from '@/api/community'
import { formatCent } from '@/utils/format'
import { showError } from '@/utils/request'

const post = ref<CommunityPost | null>(null)
const comments = ref<CommunityComment[]>([])
const loading = ref(false)
const commentText = ref('')
const replyParentId = ref<string | null>(null)
const replyTargetName = ref('')
const skinTags = ['黄一白 · M码', '冷白皮 · S码', '求拼单同款', '宽甲床友好']
const selectedTag = ref(skinTags[0])
let postId = ''

async function load() {
  loading.value = true
  try {
    const res = await getPostDetail(postId)
    post.value = res.post
    comments.value = res.comments || []
  } catch (e) {
    showError(e instanceof Error ? e.message : '加载失败')
  } finally {
    loading.value = false
  }
}

onLoad((query) => {
  postId = query && query.id ? String(query.id) : ''
  if (postId) void load()
})

async function onReact(type: 'LIKE' | 'STAR') {
  if (!post.value) return
  try {
    const res = await reactPost(post.value.id, type)
    if (type === 'LIKE') post.value.liked = res.active
    else post.value.starred = res.active
    post.value.likeCount = res.likeCount
    post.value.starCount = res.starCount
  } catch (e) {
    showError(e instanceof Error ? e.message : '请先登录')
  }
}

function startReply(c: CommunityComment) {
  replyParentId.value = c.id
  replyTargetName.value = c.authorName
}

function cancelReply() {
  replyParentId.value = null
  replyTargetName.value = ''
}

async function submitComment() {
  if (!post.value) return
  const text = commentText.value.trim()
  if (!text) return
  try {
    await addComment(post.value.id, {
      parentId: replyParentId.value ? Number(replyParentId.value) : 0,
      content: text,
      roleTag: selectedTag.value
    })
    commentText.value = ''
    cancelReply()
    uni.showToast({ title: '评论成功', icon: 'success' })
    void load()
  } catch (e) {
    showError(e instanceof Error ? e.message : '请先登录后评论')
  }
}

async function onLikeComment(c: CommunityComment) {
  try {
    const res = await likeComment(c.id)
    c.liked = res.liked
    c.likeCount += res.liked ? 1 : -1
  } catch (e) {
    showError(e instanceof Error ? e.message : '操作失败')
  }
}

function openLinkedProduct() {
  if (!post.value || !post.value.linkedProductId) return
  uni.navigateTo({ url: `/pages/product/detail?id=${post.value.linkedProductId}` })
}
</script>

<template>
  <view class="page" style="padding-bottom: 160rpx;">
    <view v-if="loading" class="card"><view class="empty">加载中...</view></view>

    <template v-else-if="post">
      <swiper v-if="post.images && post.images.length > 0" indicator-dots circular class="hero-swiper">
        <swiper-item v-for="(img, idx) in post.images" :key="idx">
          <image :src="img" mode="aspectFill" class="hero-img" />
        </swiper-item>
      </swiper>

      <view class="card">
        <view class="row" style="margin-bottom: 16rpx;">
          <view class="row" style="gap: 14rpx;">
            <image :src="post.authorAvatar" mode="aspectFill" class="avatar" />
            <view>
              <view style="font-weight: 600;">{{ post.authorName }}</view>
              <view class="muted" style="font-size: 22rpx;">{{ post.topicTag }}</view>
            </view>
          </view>
          <view class="row" style="gap: 12rpx;">
            <view class="action-pill" :class="{ active: post.liked }" @tap="onReact('LIKE')">
              {{ post.liked ? '♥' : '♡' }} {{ post.likeCount }}
            </view>
            <view class="action-pill" :class="{ active: post.starred }" @tap="onReact('STAR')">
              {{ post.starred ? '★' : '☆' }} {{ post.starCount }}
            </view>
          </view>
        </view>

        <view style="font-size: 34rpx; font-weight: 700; margin-bottom: 12rpx;">{{ post.title }}</view>
        <view style="font-size: 28rpx; line-height: 1.6; color: #364139;">{{ post.content }}</view>

        <view v-if="post.linkedProductName" class="prod-box" @tap="openLinkedProduct">
          <image v-if="post.linkedProductThumb" :src="post.linkedProductThumb" mode="aspectFill" class="prod-thumb" />
          <view style="flex: 1;">
            <view style="font-weight: 600;">{{ post.linkedProductName }}</view>
            <view style="color: #2f7d32; font-weight: 700; margin-top: 6rpx;">{{ formatCent(post.linkedProductPriceCent) }}</view>
          </view>
          <text class="go-buy">去看看 ›</text>
        </view>
      </view>

      <view class="card">
        <view class="list-title">评论区 ({{ post.commentCount }})</view>
        <view v-if="comments.length === 0" class="empty">还没有评论，快来抢沙发~</view>

        <view v-for="c in comments" :key="c.id" class="comment-item">
          <image :src="c.authorAvatar" mode="aspectFill" class="c-avatar" />
          <view style="flex: 1;">
            <view class="row">
              <view class="row" style="gap: 8rpx;">
                <text style="font-weight: 600; font-size: 26rpx;">{{ c.authorName }}</text>
                <text v-if="c.isAuthor" class="author-tag">作者</text>
                <text v-if="c.roleTag" class="role-tag">{{ c.roleTag }}</text>
              </view>
              <text class="muted" style="font-size: 22rpx;" @tap="onLikeComment(c)">
                {{ c.liked ? '♥' : '♡' }} {{ c.likeCount }}
              </text>
            </view>
            <view class="c-body" @tap="startReply(c)">{{ c.content }}</view>
            <view class="muted" style="font-size: 20rpx;">{{ c.location }} · 点击回复</view>

            <view v-if="c.replies && c.replies.length > 0" class="reply-box">
              <view v-for="r in c.replies" :key="r.id" class="reply-item">
                <text style="font-weight: 600;">{{ r.authorName }}：</text>
                <text>{{ r.content }}</text>
              </view>
            </view>
          </view>
        </view>
      </view>

      <view class="comment-bar">
        <scroll-view scroll-x class="tag-scroll">
          <view class="row" style="gap: 10rpx;">
            <view
              v-for="tag in skinTags"
              :key="tag"
              class="skin-tag"
              :class="{ active: selectedTag === tag }"
              @tap="selectedTag = tag"
            >
              {{ tag }}
            </view>
          </view>
        </scroll-view>
        <view class="row" style="gap: 12rpx; margin-top: 10rpx;">
          <input
            v-model="commentText"
            class="c-input"
            :placeholder="replyTargetName ? `回复 @${replyTargetName}` : '说点什么，交流甲型/显白体验...'"
          />
          <text v-if="replyTargetName" class="muted" style="font-size: 22rpx;" @tap="cancelReply">取消</text>
          <button class="send-btn" @tap="submitComment">发送</button>
        </view>
      </view>
    </template>
  </view>
</template>

<style scoped>
.hero-swiper {
  height: 520rpx;
  border-radius: 20rpx;
  overflow: hidden;
  margin-bottom: 20rpx;
}
.hero-img {
  width: 100%;
  height: 100%;
}
.avatar {
  width: 68rpx;
  height: 68rpx;
  border-radius: 34rpx;
}
.action-pill {
  padding: 8rpx 20rpx;
  border-radius: 28rpx;
  background: #f3f6f3;
  font-size: 24rpx;
}
.action-pill.active {
  background: #ffeef0;
  color: #e53935;
}
.prod-box {
  display: flex;
  align-items: center;
  gap: 16rpx;
  margin-top: 24rpx;
  padding: 16rpx;
  border-radius: 16rpx;
  background: #f5f9f4;
}
.prod-thumb {
  width: 100rpx;
  height: 100rpx;
  border-radius: 12rpx;
}
.go-buy {
  color: #2f7d32;
  font-weight: 600;
  font-size: 24rpx;
}
.comment-item {
  display: flex;
  gap: 16rpx;
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f1f3f1;
}
.c-avatar {
  width: 56rpx;
  height: 56rpx;
  border-radius: 28rpx;
  flex-shrink: 0;
}
.author-tag {
  font-size: 18rpx;
  background: #2f7d32;
  color: #fff;
  padding: 2rpx 10rpx;
  border-radius: 12rpx;
}
.role-tag {
  font-size: 18rpx;
  background: #eef5ee;
  color: #4b6e4d;
  padding: 2rpx 10rpx;
  border-radius: 12rpx;
}
.c-body {
  font-size: 26rpx;
  margin: 8rpx 0;
  line-height: 1.5;
}
.reply-box {
  margin-top: 10rpx;
  padding: 12rpx 16rpx;
  background: #f7f9f7;
  border-radius: 12rpx;
  font-size: 24rpx;
}
.reply-item {
  margin-bottom: 6rpx;
}
.comment-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  background: #ffffff;
  padding: 14rpx 20rpx 22rpx;
  box-shadow: 0 -6rpx 24rpx rgba(0, 0, 0, 0.06);
}
.tag-scroll {
  white-space: nowrap;
}
.skin-tag {
  padding: 4rpx 16rpx;
  border-radius: 20rpx;
  background: #f2f5f2;
  font-size: 20rpx;
  color: #5b6a5e;
}
.skin-tag.active {
  background: #2f7d32;
  color: #ffffff;
}
.c-input {
  flex: 1;
  background: #f4f6f4;
  border-radius: 32rpx;
  padding: 12rpx 24rpx;
  font-size: 26rpx;
}
.send-btn {
  margin: 0;
  background: #2f7d32;
  color: #ffffff;
  border-radius: 32rpx;
  height: 64rpx;
  line-height: 64rpx;
  padding: 0 28rpx;
  font-size: 26rpx;
}
</style>
