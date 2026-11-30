<script setup lang="ts">
import { useAccess } from '@vben/access';

import { Result } from 'ant-design-vue';

import NailDashboard from '#/views/nail/dashboard/index.vue';

const { hasAccessByCodes } = useAccess();
</script>

<template>
  <NailDashboard v-if="hasAccessByCodes(['nail:dashboard:overview'])" />
  <Result
    v-else
    status="403"
    title="暂无经营数据查看权限"
    sub-title="请通过左侧菜单进入已授权的业务模块。"
  />
</template>
