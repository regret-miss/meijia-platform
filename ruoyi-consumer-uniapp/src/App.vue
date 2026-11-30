<script setup lang="ts">
import { onLaunch } from '@dcloudio/uni-app'

onLaunch(() => {
  // 消费者端入口：登录态由 auth store 从本地缓存恢复
})
</script>

<style>
/* 全局共享样式（少量公共类） */
page {
  background-color: #f6f6f6;
  color: #1f1f1f;
  font-size: 28rpx;
  line-height: 1.5;
}

.page {
  padding: 24rpx;
  box-sizing: border-box;
}

.card {
  background: #ffffff;
  border-radius: 16rpx;
  padding: 24rpx;
  margin-bottom: 24rpx;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.cell {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 24rpx 0;
  border-bottom: 1rpx solid #f0f0f0;
}
.cell:last-child {
  border-bottom: none;
}

.muted {
  color: #9a9a9a;
  font-size: 24rpx;
}

.tag {
  display: inline-block;
  padding: 4rpx 16rpx;
  border-radius: 8rpx;
  font-size: 22rpx;
  background: #f2f3f5;
  color: #666666;
}
.tag-success { background: #e8f7ee; color: #1f9d55; }
.tag-warn { background: #fff4e5; color: #d97a1a; }
.tag-danger { background: #fdecec; color: #d64545; }
.tag-info { background: #e8f1fd; color: #2f6fd6; }

.btn {
  display: block;
  width: 100%;
  text-align: center;
  padding: 22rpx 0;
  border-radius: 44rpx;
  font-size: 30rpx;
  box-sizing: border-box;
  border: none;
  line-height: 1.4;
}
.btn-primary {
  background: #2f6fd6;
  color: #ffffff;
}
.btn-ghost {
  background: #ffffff;
  color: #2f6fd6;
  border: 1rpx solid #2f6fd6;
}
.btn-disabled { opacity: 0.5; }

.btn + .btn { margin-top: 20rpx; }

.form-item {
  margin-bottom: 24rpx;
}
.form-item .label {
  font-size: 26rpx;
  color: #666666;
  margin-bottom: 12rpx;
  display: block;
}
.input,
.textarea {
  width: 100%;
  box-sizing: border-box;
  background: #ffffff;
  border: 1rpx solid #e5e5e5;
  border-radius: 12rpx;
  padding: 18rpx 20rpx;
  font-size: 28rpx;
}
.textarea { min-height: 160rpx; }

.empty {
  text-align: center;
  color: #aaaaaa;
  padding: 80rpx 0;
  font-size: 26rpx;
}

.list-title {
  font-size: 30rpx;
  font-weight: 600;
  margin-bottom: 16rpx;
}
</style>