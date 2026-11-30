<script setup lang="ts">
import { Space as ASpace } from 'ant-design-vue';

defineProps<{
  /** 与左侧导航菜单标签保持一致，避免同一功能出现两个名字。 */
  description?: string;
  title: string;
}>();
</script>

<template>
  <header>
    <div>
      <h1>{{ title }}</h1>
      <p v-if="description">{{ description }}</p>
    </div>
    <ASpace v-if="$slots.actions" wrap>
      <slot name="actions"></slot>
    </ASpace>
  </header>
</template>