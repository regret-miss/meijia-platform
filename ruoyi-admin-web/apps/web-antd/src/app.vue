<script lang="ts" setup>
import { computed } from 'vue';

import { useAntdDesignTokens } from '@vben/hooks';
import { preferences, usePreferences } from '@vben/preferences';

import { App, ConfigProvider, theme } from 'ant-design-vue';

import { antdLocale } from '#/locales';

defineOptions({ name: 'App' });

const { isDark } = usePreferences();
const { tokens } = useAntdDesignTokens();

const tokenTheme = computed(() => {
  const algorithm = isDark.value
    ? [theme.darkAlgorithm]
    : [theme.defaultAlgorithm];

  // antd 紧凑模式算法
  if (preferences.app.compact) {
    algorithm.push(theme.compactAlgorithm);
  }

  return {
    algorithm,
    components: {
      Button: {
        borderRadius: 8,
        controlHeight: 36,
        fontWeight: 600,
      },
      Card: {
        borderRadiusLG: 8,
      },
      Drawer: {
        paddingLG: 24,
      },
      Input: {
        activeShadow: '0 0 0 3px rgba(162, 70, 99, 0.12)',
      },
      Modal: {
        borderRadiusLG: 8,
        titleFontSize: 18,
      },
      Table: {
        borderColor: isDark.value ? '#343136' : '#ebe7ea',
        headerBg: isDark.value ? '#242126' : '#f7f5f6',
        headerColor: isDark.value ? '#e8e4e7' : '#5f5860',
        rowHoverBg: isDark.value ? '#282428' : '#fbf5f7',
      },
    },
    token: {
      ...tokens,
      borderRadius: 8,
      controlHeight: 36,
      fontFamily:
        '"Segoe UI Variable Text", "PingFang SC", "Microsoft YaHei", sans-serif',
      fontSize: 14,
      wireframe: false,
    },
  };
});
</script>

<template>
  <ConfigProvider :locale="antdLocale" :theme="tokenTheme">
    <App>
      <RouterView />
    </App>
  </ConfigProvider>
</template>

<style lang="scss">
body {
  /**
   * 全局启用 抗锯齿字体
   * @see https://developer.mozilla.org/zh-CN/docs/Web/CSS/font-smooth
   */
  @apply antialiased;
}
</style>
