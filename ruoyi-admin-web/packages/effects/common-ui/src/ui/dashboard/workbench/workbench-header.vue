<script lang="ts" setup>
import { VbenAvatar } from '@vben-core/shadcn-ui';

interface Props {
  avatar?: string;
  stats?: Array<{
    label: string;
    value: number | string;
  }>;
}

defineOptions({
  name: 'WorkbenchHeader',
});

withDefaults(defineProps<Props>(), {
  avatar: '',
  stats: () => [],
});
</script>
<template>
  <div class="card-box p-4 py-6 lg:flex">
    <VbenAvatar :src="avatar" class="size-20" />
    <div
      v-if="$slots.title || $slots.description"
      class="flex flex-col justify-center md:ml-6 md:mt-0"
    >
      <h1 v-if="$slots.title" class="text-md font-semibold md:text-xl">
        <slot name="title"></slot>
      </h1>
      <span v-if="$slots.description" class="text-foreground/80 mt-1">
        <slot name="description"></slot>
      </span>
    </div>
    <div
      v-if="stats.length > 0"
      class="mt-4 flex flex-1 justify-end gap-8 md:mt-0 md:gap-14"
    >
      <div
        v-for="stat in stats"
        :key="stat.label"
        class="flex min-w-16 flex-col justify-center text-right"
      >
        <span class="text-foreground/80">{{ stat.label }}</span>
        <span class="mt-1 text-2xl font-semibold">{{ stat.value }}</span>
      </div>
    </div>
  </div>
</template>
