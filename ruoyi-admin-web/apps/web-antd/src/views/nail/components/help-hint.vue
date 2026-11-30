<script setup lang="ts">
import { QuestionCircleOutlined } from '@ant-design/icons-vue';
import { Tooltip as ATooltip } from 'ant-design-vue';

defineProps<{ text: string }>();
</script>

<template>
  <ATooltip :title="text">
    <QuestionCircleOutlined class="nail-help-hint" />
  </ATooltip>
</template>