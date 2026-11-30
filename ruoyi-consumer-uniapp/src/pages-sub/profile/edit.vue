<script setup lang="ts">
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getProfileExt, updateProfileExt } from '@/api/profile'
import { useAuthStore } from '@/stores/auth'
import { showError } from '@/utils/request'

const auth = useAuthStore()
const loading = ref(false)
const saving = ref(false)

const form = ref({
  nickname: '',
  avatarUrl: '',
  gender: '女',
  bio: '',
  nailSize: 'M码 (16/12/13/12/9mm)',
  preferredShape: '杏仁甲',
  skinTone: '黄一白'
})

const presetAvatars = [
  'https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=200&auto=format&fit=crop&q=80',
  'https://images.unsplash.com/photo-1517841905240-472988babdf9?w=200&auto=format&fit=crop&q=80',
  'https://images.unsplash.com/photo-1544005313-94ddf0286df2?w=200&auto=format&fit=crop&q=80',
  'https://images.unsplash.com/photo-1524504388940-b1c1722653e1?w=200&auto=format&fit=crop&q=80'
]
const genders = ['女', '男', '保密']
const sizes = [
  'XS码 (14/10/11/10/8mm)',
  'S码 (15/11/12/11/8.5mm)',
  'M码 (16/12/13/12/9mm)',
  'L码 (17/13/14/13/10mm)'
]
const shapes = ['杏仁甲', '短方圆', '芭蕾甲', '水滴甲', '长椭圆甲']
const skins = ['冷一白', '黄一白', '自然暖肤', '健康小麦']

onLoad(async () => {
  loading.value = true
  try {
    const p = await getProfileExt()
    form.value = {
      nickname: p.nickname,
      avatarUrl: p.avatarUrl,
      gender: p.gender,
      bio: p.bio,
      nailSize: p.nailSize,
      preferredShape: p.preferredShape,
      skinTone: p.skinTone
    }
  } catch (e) {
    showError(e instanceof Error ? e.message : '资料加载失败')
  } finally {
    loading.value = false
  }
})

async function save() {
  saving.value = true
  try {
    const updated = await updateProfileExt(form.value)
    if (auth.consumer) {
      auth.consumer.displayName = updated.nickname
    }
    uni.showToast({ title: '资料已保存', icon: 'success' })
    setTimeout(() => uni.navigateBack(), 500)
  } catch (e) {
    showError(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <view class="page">
    <view v-if="loading" class="card"><view class="empty">加载中...</view></view>
    <view v-else class="card">
      <view class="list-title">编辑美甲档案资料</view>

      <view class="form-item">
        <text class="label">选择头像</text>
        <view class="avatar-row">
          <image
            v-for="av in presetAvatars"
            :key="av"
            :src="av"
            mode="aspectFill"
            class="av-img"
            :class="{ active: form.avatarUrl === av }"
            @tap="form.avatarUrl = av"
          />
        </view>
      </view>

      <view class="form-item">
        <text class="label">昵称</text>
        <input v-model="form.nickname" class="input" maxlength="40" placeholder="请输入昵称" />
      </view>

      <view class="form-item">
        <text class="label">性别</text>
        <view class="chip-row">
          <view v-for="g in genders" :key="g" class="chip" :class="{ active: form.gender === g }" @tap="form.gender = g">{{ g }}</view>
        </view>
      </view>

      <view class="form-item">
        <text class="label">常用甲片尺码</text>
        <view class="chip-row">
          <view v-for="s in sizes" :key="s" class="chip" :class="{ active: form.nailSize === s }" @tap="form.nailSize = s">{{ s }}</view>
        </view>
      </view>

      <view class="form-item">
        <text class="label">偏好甲型</text>
        <view class="chip-row">
          <view v-for="sh in shapes" :key="sh" class="chip" :class="{ active: form.preferredShape === sh }" @tap="form.preferredShape = sh">{{ sh }}</view>
        </view>
      </view>

      <view class="form-item">
        <text class="label">肤色标签</text>
        <view class="chip-row">
          <view v-for="sk in skins" :key="sk" class="chip" :class="{ active: form.skinTone === sk }" @tap="form.skinTone = sk">{{ sk }}</view>
        </view>
      </view>

      <view class="form-item">
        <text class="label">个性签名</text>
        <input v-model="form.bio" class="input" maxlength="120" placeholder="写点美甲宣言吧~" />
      </view>

      <button class="btn btn-primary" :disabled="saving" @tap="save">
        {{ saving ? '保存中...' : '保存资料' }}
      </button>
    </view>
  </view>
</template>

<style scoped>
.avatar-row {
  display: flex;
  gap: 16rpx;
  margin-top: 8rpx;
}
.av-img {
  width: 100rpx;
  height: 100rpx;
  border-radius: 50rpx;
  border: 4rpx solid transparent;
}
.av-img.active {
  border-color: #2f7d32;
}
.chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 8rpx;
}
.chip {
  padding: 8rpx 20rpx;
  border-radius: 26rpx;
  background: #f2f5f2;
  font-size: 24rpx;
  color: #4f5d52;
}
.chip.active {
  background: #2f7d32;
  color: #ffffff;
}
</style>
