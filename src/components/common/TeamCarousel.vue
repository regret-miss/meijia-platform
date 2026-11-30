<script setup lang="ts">
// 团队成员轮播 —— 首页团队成员区块
// 版式对齐参考站"合作伙伴成功案例":一屏一张横向大卡,
// 左:成员照片 / 右:姓名·职位·标签·自我介绍
// 无缝循环:首尾各复制一张,用 transform 平移 + transition 动画,
  // 到达复制节点后瞬间归位,视觉上像圆圈一样首尾相接
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import LazyImage from '@/components/common/LazyImage.vue'
import type { TeamMemberItem } from '@/api/types'

interface Props {
  members: TeamMemberItem[]
}

const props = defineProps<Props>()
const track = ref<HTMLElement | null>(null)
// 当前在扩展数组中的索引(1 = 原始第一张)
const current = ref(1)
// 步长(卡片宽 + gap),挂载时计算一次,resize 时更新
const step = ref(0)

// 首尾各复制一份,形成 [末张, 原始1, 原始2, ..., 原始N, 首张]
// 用于在循环时实现无缝滑动
const extended = computed(() => {
  const list = props.members
  if (list.length < 2) return list
  return [list[list.length - 1], ...list, list[0]]
})

// 计算步长:卡片宽 + gap
// 直接从 track 的 clientWidth 和 computedStyle 推导,比 offsetLeft 更可靠
function calcStep() {
  const el = track.value
  if (!el) return 0
  const style = getComputedStyle(el)
  const paddingLeft = parseFloat(style.paddingLeft) || 0
  const paddingRight = parseFloat(style.paddingRight) || 0
  const gap = parseFloat(style.gap) || 0
  const cardWidth = el.clientWidth - paddingLeft - paddingRight
  step.value = cardWidth + gap
  return step.value
}

// 跳转到扩展数组的指定索引
// animate=false 时去掉 transition,用于到达复制节点后的瞬间归位
function goTo(index: number, animate = true) {
  const el = track.value
  if (!el) return
  // 若 step 尚未计算,当场计算一次,避免初始定位失败
  if (!step.value) calcStep()
  if (!step.value) return
  if (animate) {
    el.style.transition = 'transform var(--dur-mid) var(--ease-out)'
  } else {
    el.style.transition = 'none'
    // 强制回流,确保 transition:none 在修改 transform 前生效,避免归位时产生动画
    void el.offsetWidth
  }
  // 用 translate3d 保持 GPU 加速,同时覆盖 CSS 中的 translateZ(0)
  el.style.transform = `translate3d(-${index * step.value}px, 0, 0)`
  current.value = index
}

function paginate(dir: 1 | -1) {
  if (props.members.length < 2) return
  goTo(current.value + dir)
}

// 动画结束后,若停在复制节点上,瞬间跳回对应的真实节点
function onTransitionEnd(e: TransitionEvent) {
  // 只处理 track 自身的 transform 过渡结束,避免子元素(如 box-shadow)冒泡干扰
  if (e.target !== track.value || e.propertyName !== 'transform') return
  const count = props.members.length
  if (count < 2) return
  let target = -1
  // 扩展索引 0 = 复制的末张 → 跳回真实末张(扩展索引 count)
  if (current.value === 0) target = count
  // 扩展索引 count + 1 = 复制的首张 → 跳回真实首张(扩展索引 1)
  else if (current.value === count + 1) target = 1
  if (target >= 0) {
    // 同步归位,配合 goTo 中的强制回流,确保无闪烁
    goTo(target, false)
  }
}

function onResize() {
  calcStep()
  goTo(current.value, false)
}

onMounted(() => {
  // 等 DOM 完全渲染后再计算步长并定位
  nextTick(() => {
    calcStep()
    goTo(1, false)
  })
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
})
</script>

<template>
  <div class="team-carousel">
    <div class="team-carousel__viewport">
      <div
        ref="track"
        class="team-carousel__track"
        @transitionend="onTransitionEnd"
      >
        <article
          v-for="(member, i) in extended"
          :key="`${i}-${member.id}`"
          class="team-card"
        >
          <div class="team-card__media">
            <LazyImage :src="member.photo" :alt="member.name" :ratio="1" />
          </div>

          <div class="team-card__panel">
            <p class="team-card__name">{{ member.name }}</p>
            <p class="team-card__role">{{ member.role }}</p>
            <span v-if="member.tag" class="team-card__tag">{{ member.tag }}</span>
            <blockquote class="team-card__intro">{{ member.intro }}</blockquote>
          </div>
        </article>
      </div>
    </div>

    <button
      class="team-carousel__btn team-carousel__btn--prev"
      aria-label="上一位成员"
      @click="paginate(-1)"
    >
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 5l-7 7 7 7" /></svg>
    </button>
    <button
      class="team-carousel__btn team-carousel__btn--next"
      aria-label="下一位成员"
      @click="paginate(1)"
    >
      <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 5l7 7-7 7" /></svg>
    </button>
  </div>
</template>

<style scoped>
.team-carousel {
  position: relative;
  /* 左右各留 8% 作为相邻卡片的露出区 */
  --team-peek: 8%;
  /* 图片压在卡片上的宽度(错位叠压) */
  --team-overlap: 52px;
}

/* 视口:裁剪超出部分,只显示一张卡片 + 两侧 peek */
.team-carousel__viewport {
  overflow: hidden;
}

/* 轨道:flex 横向排列所有卡片(含首尾复制),用 transform 平移 */
.team-carousel__track {
  display: flex;
  gap: var(--sp-6);
  padding: var(--sp-2) var(--team-peek) var(--sp-4);
  will-change: transform;
  /* 强制创建合成层,开启 GPU 加速,避免移动时重绘 */
  transform: translate3d(0, 0, 0);
  backface-visibility: hidden;
}

/* 正方形图片 + 小卡片组合:卡片更小并与图片错位叠压 */
.team-card {
  flex: 0 0 100%;
  display: flex;
  align-items: center;
}

/* 正方形图片,层级高于卡片,压住卡片左缘一小部分 */
.team-card__media {
  position: relative;
  z-index: 1;
  flex: 0 0 30%;
}

.team-card__media :deep(.lazy-image) {
  box-shadow: var(--shadow-card);
}

/* 卡片:负外边距滑到图片下方,左侧内边距让开被压住的宽度 */
.team-card__panel {
  flex: 1 1 auto;
  min-width: 0;
  margin-left: calc(-1 * var(--team-overlap));
  padding: var(--sp-6) var(--sp-6) var(--sp-6) calc(var(--team-overlap) + var(--sp-6));
  background: var(--color-bg-page);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
  transition: box-shadow var(--dur-mid) var(--ease-out);
}

.team-card:hover .team-card__panel {
  box-shadow: var(--shadow-hover);
}

.team-card__name {
  font-size: var(--fs-h2);
  font-weight: var(--fw-bold);
  line-height: var(--lh-tight);
}

.team-card__role {
  margin-top: var(--sp-1);
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
}

.team-card__tag {
  display: inline-block;
  margin-top: var(--sp-3);
  padding: 6px 18px;
  border: 1px solid var(--color-primary);
  border-radius: var(--radius-sm);
  color: var(--color-primary);
  font-size: var(--fs-xs);
}

.team-card__intro {
  margin-top: var(--sp-4);
  color: var(--color-text-sub);
  font-size: var(--fs-sm);
  line-height: var(--lh-normal);
}

/* ---------- 左右切换按钮 ---------- */
.team-carousel__btn {
  position: absolute;
  top: 50%;
  transform: translateY(-50%);
  z-index: 2;
  display: grid;
  place-items: center;
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 1px solid var(--color-border);
  background: var(--color-bg-page);
  box-shadow: var(--shadow-card);
  color: var(--color-text-main);
  transition: all var(--dur-fast) var(--ease-out);
}

.team-carousel__btn svg {
  width: 20px;
  height: 20px;
  fill: none;
  stroke: currentColor;
  stroke-width: 2;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.team-carousel__btn:hover {
  background: var(--color-primary);
  border-color: var(--color-primary);
  color: var(--color-text-inverse);
}

.team-carousel__btn--prev {
  left: var(--sp-2);
}

.team-carousel__btn--next {
  right: var(--sp-2);
}

@media (max-width: 1023px) {
  .team-carousel {
    --team-peek: 0px;
  }
}

@media (max-width: 767px) {
  /* 窄屏取消叠压,改为上图下卡 */
  .team-card {
    flex-direction: column;
    align-items: stretch;
  }

  .team-card__media {
    flex: none;
    align-self: center;
    width: 240px;
    max-width: 100%;
  }

  .team-card__panel {
    margin-left: 0;
    padding: var(--sp-6);
  }
}
</style>
