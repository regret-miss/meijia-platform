<script setup lang="ts">
// 顶部导航 —— 框架负责人维护
// 复刻参考站两层结构:
//   第一行:Logo + 搜索 + 关于我们 + 登录 + 简体中文
//   第二行:主菜单(品牌故事 / 非遗系列 / 智能定制 / 数字体验 / 企业方案 / 会员方案)+ 在线定制 / 联系我们
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { navItems } from '@/router/nav'
import { headerMenus, topLinks } from '@/mock/nav'
import { asset } from '@/utils/assets'

const route = useRoute()
const headerEl = ref<HTMLElement | null>(null)
const mobileOpen = ref(false)
const openMenu = ref<string | null>(null)
const logo = asset('common/brand/common-logo-mark.png')

/** 首屏整屏 Hero 的页面(首页):顶栏在页面顶部时透明叠在 Hero 上 */
const canOverlay = computed(() => route.meta.overlayHeader === true)

/** 是否已下滑离开页面顶部 */
const scrolled = ref(false)

/**
 * 顶栏两种形态:
 *   is-transparent —— 页面顶部,透明叠在 Hero 上(对齐参考站)
 *   is-scrolled    —— 下滑后,白底 + 悬浮阴影
 */
const headerState = computed(() => {
  if (!canOverlay.value) return ''
  return scrolled.value ? 'is-scrolled' : 'is-transparent'
})

function onScroll() {
  scrolled.value = window.scrollY > 8
}

/** 下拉面板展开后,5 秒内无任何操作则自动收起 */
const CLOSE_DELAY = 5000
let closeTimer: number | undefined

function clearCloseTimer() {
  if (closeTimer !== undefined) {
    window.clearTimeout(closeTimer)
    closeTimer = undefined
  }
}

function scheduleClose() {
  clearCloseTimer()
  closeTimer = window.setTimeout(() => {
    openMenu.value = null
    closeTimer = undefined
  }, CLOSE_DELAY)
}

function closeMenu() {
  openMenu.value = null
  clearCloseTimer()
}

function toggleMenu(label: string) {
  if (openMenu.value === label) {
    closeMenu()
    return
  }
  openMenu.value = label
  scheduleClose()
}

/** 头部范围内有鼠标移动,视为"仍在操作",重新计时 */
function onHeaderMouseMove() {
  if (openMenu.value) scheduleClose()
}

/** 点击头部以外的空白区域时收起 */
function onDocPointerDown(e: PointerEvent) {
  if (!openMenu.value) return
  if (headerEl.value && !headerEl.value.contains(e.target as Node)) closeMenu()
}

onMounted(() => {
  onScroll()
  window.addEventListener('scroll', onScroll, { passive: true })
  document.addEventListener('pointerdown', onDocPointerDown)
})

// 路由切换(含浏览器前进/后退)时,收起下拉面板与移动端菜单
watch(
  () => route.path,
  () => {
    closeMenu()
    mobileOpen.value = false
  },
)

onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
  document.removeEventListener('pointerdown', onDocPointerDown)
  clearCloseTimer()
})
</script>

<template>
  <header
    ref="headerEl"
    class="app-header"
    :class="headerState"
    @mousemove="onHeaderMouseMove"
  >
    <!-- 第一行:工具条 -->
    <div class="app-header__top">
      <div class="container app-header__top-inner">
        <RouterLink to="/home" class="app-header__logo" @click="mobileOpen = false">
          <img :src="logo" alt="指尖湘韵" />
          <span class="app-header__logo-text">
            <span class="app-header__logo-name">指尖湘韵</span>
            <span class="app-header__logo-en">Hunan Charm of Fingertips</span>
          </span>
        </RouterLink>

        <div class="app-header__top-right">
          <label class="app-header__search">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <circle cx="11" cy="11" r="7" />
              <line x1="16.5" y1="16.5" x2="21" y2="21" />
            </svg>
            <input type="text" name="search" :placeholder="topLinks.searchPlaceholder" />
          </label>

          <a
            v-if="topLinks.ir.external"
            class="app-header__top-link"
            :href="topLinks.ir.to"
            rel="noopener noreferrer"
            target="_blank"
            >{{ topLinks.ir.label }}</a
          >
          <RouterLink v-else class="app-header__top-link" :to="topLinks.ir.to">
            {{ topLinks.ir.label }}
          </RouterLink>
          <RouterLink class="app-header__top-link" :to="topLinks.signIn.to">
            {{ topLinks.signIn.label }}
          </RouterLink>
          <button type="button" class="app-header__lang">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <circle cx="12" cy="12" r="9" />
              <ellipse cx="12" cy="12" rx="4" ry="9" />
              <line x1="3" y1="12" x2="21" y2="12" />
            </svg>
            <span>{{ topLinks.language }}</span>
          </button>
        </div>
      </div>
    </div>

    <!-- 第二行:主菜单 -->
    <div class="app-header__bar">
      <div class="container app-header__bar-inner">
        <nav class="app-header__menu" :class="{ 'is-open': mobileOpen }">
          <div
            v-for="menu in headerMenus"
            :key="menu.label"
            class="app-header__menu-item"
            :class="{ 'is-open': openMenu === menu.label }"
          >
            <a
              v-if="menu.external"
              class="app-header__menu-btn"
              :href="menu.to"
              rel="noopener noreferrer"
              target="_blank"
            >
              {{ menu.label }}
            </a>
            <template v-else>
              <RouterLink
                class="app-header__menu-btn"
                :to="menu.to ?? '/home'"
                @click="menu.columns ? toggleMenu(menu.label) : (mobileOpen = false)"
              >
                {{ menu.label }}
                <svg v-if="menu.columns" class="app-header__caret" viewBox="0 0 10 6" aria-hidden="true">
                  <path d="M0 0l5 6 5-6z" />
                </svg>
              </RouterLink>

              <div v-if="menu.columns" class="app-header__dropdown">
                <div class="container app-header__dropdown-inner">
                  <div v-if="menu.desc" class="app-header__dropdown-intro">
                    <p class="app-header__dropdown-title">{{ menu.label }}</p>
                    <p class="app-header__dropdown-desc">{{ menu.desc }}</p>
                  </div>
                  <div
                    v-for="(col, ci) in menu.columns"
                    :key="ci"
                    class="app-header__dropdown-col"
                  >
                    <p v-if="col.title" class="app-header__dropdown-subtitle">{{ col.title }}</p>
                    <RouterLink
                      v-for="link in col.links"
                      :key="link.label"
                      class="app-header__dropdown-link"
                      :to="link.to"
                      @click="closeMenu"
                    >
                      {{ link.label }}
                    </RouterLink>
                  </div>
                </div>
              </div>
            </template>
          </div>

          <!-- 移动端:折叠进来的页面级导航 -->
          <RouterLink
            v-for="item in navItems"
            :key="item.path"
            class="app-header__menu-btn app-header__menu-btn--mobile"
            :to="item.path"
            :class="{ 'is-active': route.path === item.path }"
            @click="mobileOpen = false"
          >
            {{ item.label }}
          </RouterLink>
        </nav>

        <div class="app-header__actions">
          <RouterLink class="btn app-header__btn-record" to="/loading">在线定制</RouterLink>
          <RouterLink class="btn btn--outline app-header__btn-contact" to="/loading">
            联系我们
          </RouterLink>
        </div>

        <button
          class="app-header__burger"
          :class="{ 'is-open': mobileOpen }"
          aria-label="打开菜单"
          @click="mobileOpen = !mobileOpen"
        >
          <span></span><span></span><span></span>
        </button>
      </div>
    </div>
  </header>
</template>

<style scoped>
@use '@/styles/mixins.scss' as *;

.app-header {
  position: fixed;
  inset: 0 0 auto 0;
  z-index: 100;
  background: var(--color-bg-page);
  border-bottom: 1px solid var(--color-border);
  transition:
    background var(--dur-fast) var(--ease-out),
    box-shadow var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out);
}

/* ---------- 顶部透明态:叠在首屏 Hero 上,文案整体反白 ---------- */
.app-header.is-transparent {
  background: transparent;
  border-bottom-color: transparent;
  color: var(--color-text-inverse);
}

.app-header.is-transparent .app-header__bar {
  border-top-color: transparent;
}

.app-header.is-transparent .app-header__top-right,
.app-header.is-transparent .app-header__menu-btn {
  color: var(--color-text-inverse);
}

.app-header.is-transparent .app-header__menu-btn:hover,
.app-header.is-transparent .app-header__menu-btn.is-active {
  color: var(--color-primary-light);
}

.app-header.is-transparent .app-header__search {
  background: var(--color-fill-inverse-soft);
  color: var(--color-text-inverse-sub);
}

.app-header.is-transparent .app-header__search input {
  color: var(--color-text-inverse);
}

.app-header.is-transparent .app-header__search input::placeholder {
  color: var(--color-text-inverse-sub);
}

.app-header.is-transparent .app-header__btn-record {
  border-color: var(--color-border-inverse);
  background: transparent;
  color: var(--color-text-inverse);
}

.app-header.is-transparent .app-header__btn-record:hover {
  border-color: var(--color-text-inverse);
  color: var(--color-text-inverse);
}

.app-header.is-transparent .app-header__burger span {
  background: var(--color-text-inverse);
}

.app-header.is-transparent .app-header__logo-name {
  color: var(--color-text-inverse);
}

.app-header.is-transparent .app-header__logo-en {
  color: var(--color-text-inverse-sub);
}

/* ---------- 下滑态:白底 + 悬浮阴影,浮在内容之上 ---------- */
.app-header.is-scrolled {
  background: var(--color-bg-page);
  border-bottom-color: transparent;
  box-shadow: var(--shadow-card);
}

/* ---------- 第一行 ---------- */
.app-header__top-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: var(--header-top-h);
}

/* Logo 图形保持原样,品牌名与英文副标题排在图形右侧、上下两行 */
.app-header__logo {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
}

.app-header__logo img {
  display: block;
  width: 40px;
  height: 40px;
  object-fit: contain;
}

.app-header__logo-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.app-header__logo-name {
  font-size: var(--fs-h3);
  font-weight: var(--fw-bold);
  line-height: 1;
  color: var(--color-text-main);
}

.app-header__logo-en {
  font-size: var(--fs-xs);
  line-height: 1;
  color: var(--color-text-sub);
}

.app-header__top-right {
  display: flex;
  align-items: center;
  gap: var(--sp-6);
  font-size: var(--fs-sm);
  color: var(--color-text-main);
}

.app-header__search {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  padding: 4px 10px;
  border-radius: var(--radius-pill);
  background: var(--color-bg-gray);
  color: var(--color-text-sub);
}

.app-header__search svg {
  width: 16px;
  height: 16px;
  fill: none;
  stroke: currentColor;
  stroke-width: 2;
  stroke-linecap: round;
}

.app-header__search input {
  width: 120px;
  border: none;
  background: none;
  outline: none;
  font-size: var(--fs-sm);
}

.app-header__top-link:hover {
  color: var(--color-primary);
}

.app-header__lang {
  display: flex;
  align-items: center;
  gap: var(--sp-1);
}

.app-header__lang svg {
  width: 20px;
  height: 20px;
  fill: none;
  stroke: currentColor;
  stroke-width: 1.6;
}

/* ---------- 第二行 ---------- */
.app-header__bar {
  border-top: 1px solid var(--color-border);
}

.app-header__bar-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: var(--header-bar-h);
}

.app-header__menu {
  display: flex;
  align-items: center;
  gap: var(--sp-6);
}

.app-header__menu-item {
  position: relative;
}

.app-header__menu-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--fs-body);
  color: var(--color-text-main);
  transition: color var(--dur-fast) var(--ease-out);
}

.app-header__menu-btn:hover,
.app-header__menu-btn.is-active {
  color: var(--color-primary);
}

.app-header__menu-btn--mobile {
  display: none;
}

.app-header__caret {
  width: 10px;
  height: 6px;
  fill: currentColor;
}

/* 下拉面板 */
.app-header__dropdown {
  position: absolute;
  top: 100%;
  left: 0;
  z-index: 10;
  padding-top: var(--sp-4);
  visibility: hidden;
  opacity: 0;
  transition:
    opacity var(--dur-fast) var(--ease-out),
    visibility var(--dur-fast) var(--ease-out);
}

.app-header__menu-item:hover .app-header__dropdown,
.app-header__menu-item.is-open .app-header__dropdown {
  visibility: visible;
  opacity: 1;
}

.app-header__dropdown-inner {
  display: flex;
  gap: var(--sp-10);
  width: max-content;
  max-width: 80vw;
  padding: var(--sp-6) var(--sp-8);
  background: var(--color-bg-page);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-card);
  box-shadow: var(--shadow-card);
}

.app-header__dropdown-intro {
  flex-basis: 280px;
}

.app-header__dropdown-title {
  font-size: var(--fs-h3);
  font-weight: var(--fw-bold);
  margin-bottom: var(--sp-2);
}

.app-header__dropdown-desc {
  font-size: var(--fs-sm);
  color: var(--color-text-sub);
  line-height: var(--lh-normal);
}

.app-header__dropdown-col {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
}

.app-header__dropdown-subtitle {
  font-size: var(--fs-sm);
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
  margin-bottom: var(--sp-1);
}

.app-header__dropdown-link {
  font-size: var(--fs-sm);
  color: var(--color-text-sub);
  white-space: nowrap;
}

.app-header__dropdown-link:hover {
  color: var(--color-primary);
}

/* 右侧按钮 */
.app-header__actions {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
}

.app-header__btn-record,
.app-header__btn-contact {
  padding: 4px 14px;
  font-size: var(--fs-sm);
  border-radius: var(--radius-btn);
}

.app-header__btn-record {
  border: 1px solid var(--color-border);
  background: var(--color-bg-page);
  color: var(--color-text-main);
}

.app-header__btn-record:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
}

.app-header__burger {
  display: none;
  flex-direction: column;
  gap: 5px;
}

.app-header__burger span {
  width: 24px;
  height: 2px;
  background: var(--color-text-main);
  transition: transform var(--dur-fast) var(--ease-out);
}

/* ---------- 响应式 ---------- */
@include mq-down(lg) {
  .app-header__search,
  .app-header__dropdown {
    display: none;
  }
}

@include mq-down(md) {
  .app-header__top-right {
    gap: var(--sp-4);
  }

  .app-header__lang span,
  .app-header__top-link {
    display: none;
  }

  .app-header__burger {
    display: flex;
  }

  .app-header__actions {
    display: none;
  }

  .app-header__menu {
    position: fixed;
    top: var(--header-h);
    left: 0;
    right: 0;
    flex-direction: column;
    align-items: flex-start;
    gap: var(--sp-4);
    padding: var(--sp-6);
    background: var(--color-bg-page);
    border-bottom: 1px solid var(--color-border);
    transform: translateY(-120%);
    transition: transform var(--dur-mid) var(--ease-out);
  }

  .app-header__menu.is-open {
    transform: translateY(0);
  }

  .app-header__menu-btn--mobile {
    display: inline-flex;
  }

  /* 移动端展开的菜单面板是白底,文案固定深色 */
  .app-header.is-transparent .app-header__menu-btn,
  .app-header.is-transparent .app-header__menu-btn:hover {
    color: var(--color-text-main);
  }

  .app-header__menu-btn.is-active {
    color: var(--color-primary);
  }
}
</style>