<script setup lang="ts">
// 页脚 —— 框架负责人维护
// 复刻参考站:六大栏链接 + 语言/版权/公司地址/备案号
// 栏目链接仅作展示,不提供跳转
import { footerColumns, footerCompany, topLinks } from '@/mock/nav'
</script>

<template>
  <footer class="app-footer">
    <div class="container">
      <nav class="app-footer__cols">
        <div v-for="col in footerColumns" :key="col.title" class="app-footer__col">
          <p class="app-footer__col-title">{{ col.title }}</p>
          <span
            v-for="link in col.links"
            :key="link.label"
            class="app-footer__link"
          >
            {{ link.label }}
          </span>
        </div>
      </nav>

      <div class="app-footer__bottom">
        <button type="button" class="app-footer__lang">
          <span>{{ topLinks.language }}</span>
          <svg viewBox="0 0 10 6" aria-hidden="true"><path d="M0 0l5 6 5-6z" /></svg>
        </button>

        <div class="app-footer__legal">
          <p>{{ footerCompany.copyright }}</p>
          <p>{{ footerCompany.company }}</p>
          <p>{{ footerCompany.address }}</p>
          <p>{{ footerCompany.zip }} {{ footerCompany.phone }}</p>
          <p>{{ footerCompany.icp }}</p>
        </div>
      </div>
    </div>
  </footer>
</template>

<style scoped>
@use '@/styles/mixins.scss' as *;

.app-footer {
  background: var(--color-bg-page);
  border-top: 1px solid var(--color-border);
  padding: var(--sp-10) 0 var(--sp-6);
  font-size: var(--fs-sm);
}

.app-footer__cols {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: var(--sp-6);
  padding-bottom: var(--sp-8);
}

.app-footer__col {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
}

.app-footer__col-title {
  font-weight: var(--fw-bold);
  color: var(--color-text-main);
  margin-bottom: var(--sp-1);
}

.app-footer__link {
  color: var(--color-text-sub);
  line-height: 1.5;
  cursor: default;
}

.app-footer__bottom {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--sp-8);
  padding-top: var(--sp-6);
  border-top: 1px solid var(--color-border);
}

.app-footer__lang {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-2);
  color: var(--color-text-sub);
}

.app-footer__lang svg {
  width: 10px;
  height: 6px;
  fill: currentColor;
}

.app-footer__legal {
  text-align: right;
  color: var(--color-text-sub);
  line-height: 1.6;
}

@include mq-down(lg) {
  .app-footer__cols {
    grid-template-columns: repeat(3, 1fr);
  }
}

@include mq-down(md) {
  .app-footer__cols {
    grid-template-columns: repeat(2, 1fr);
  }

  .app-footer__bottom {
    flex-direction: column;
  }

  .app-footer__legal {
    text-align: left;
  }
}
</style>