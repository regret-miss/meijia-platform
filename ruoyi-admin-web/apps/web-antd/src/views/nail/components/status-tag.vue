<script setup lang="ts">
import { Tag as ATag } from 'ant-design-vue';

import { statusColor, statusLabel } from '../_shared/format';

defineProps<{ status?: null | string }>();
</script>

<template>
  <ATag :color="statusColor(status)">{{ statusLabel(status) }}</ATag>
</template>
