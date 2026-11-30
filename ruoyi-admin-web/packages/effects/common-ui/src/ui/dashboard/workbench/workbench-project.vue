<script setup lang="ts">
import type { WorkbenchProjectItem } from '../typing';

import {
  Card,
  CardContent,
  CardHeader,
  CardTitle,
  VbenIcon,
} from '@vben-core/shadcn-ui';

interface Props {
  items?: WorkbenchProjectItem[];
  title: string;
}

defineOptions({
  name: 'WorkbenchProject',
});

withDefaults(defineProps<Props>(), {
  items: () => [],
});

defineEmits(['click']);
</script>

<template>
  <Card class="overflow-hidden">
    <CardHeader class="py-4">
      <CardTitle class="text-sm font-medium">{{ title }}</CardTitle>
    </CardHeader>
    <CardContent class="p-0">
      <!--
        分隔线交给瓦片自身的 border-l / border-t：条目数与列数变化都不需要重算边框，
        末行不足一列时剩下的空位与卡片同色。
        容器 -mt-px -ml-px 把首行首列多出来的那条线藏进 Card 边框下（配合 overflow-hidden 裁掉）。
        旧写法按 index 硬编码 border-b-0 / rounded-bl-xl，条目数一变就露出残缺边角。
      -->
      <div class="bg-card -ml-px -mt-px grid sm:grid-cols-2 lg:grid-cols-3">
        <button
          v-for="item in items"
          :key="item.title"
          type="button"
          class="border-border bg-card hover:bg-accent active:bg-accent-hover focus-visible:ring-ring focus-visible:ring-offset-background group flex flex-col items-start gap-2 border-l border-t p-4 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-offset-2"
          @click="$emit('click', item)"
        >
          <span class="flex w-full items-center gap-3">
            <VbenIcon
              :color="item.color"
              :icon="item.icon"
              class="size-7 shrink-0"
            />
            <span
              class="text-foreground group-hover:text-primary text-sm font-medium transition-colors"
            >
              {{ item.title }}
            </span>
            <!-- 箭头只在 hover / 键盘聚焦时出现，静态时保持整洁，交互时才提示「可进入」 -->
            <svg
              class="text-muted-foreground ml-auto size-4 shrink-0 -translate-x-1 opacity-0 transition-all group-hover:translate-x-0 group-hover:opacity-100 group-focus-visible:translate-x-0 group-focus-visible:opacity-100"
              viewBox="0 0 16 16"
              fill="none"
              stroke="currentColor"
              stroke-width="1.5"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
            >
              <path d="M6 3.5 10.5 8 6 12.5" />
            </svg>
          </span>
          <span class="text-muted-foreground text-xs leading-relaxed">
            {{ item.content }}
          </span>
          <!-- 空的分组/日期行不再占位：旧写法固定渲染一行空 flex，凭空多出 20px 死高度 -->
          <span
            v-if="item.group || item.date"
            class="text-muted-foreground flex w-full justify-between text-xs"
          >
            <span>{{ item.group }}</span>
            <span>{{ item.date }}</span>
          </span>
        </button>
      </div>
    </CardContent>
  </Card>
</template>
