<script setup lang="ts">
import type { CreationTask, NailId } from '#/api/nail';

import { onBeforeUnmount, onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import { nailApi } from '#/api/nail';

import NailPageHeader from '../components/page-header.vue';
import Composer from './composer.vue';
import TaskDetail from './task-detail.vue';
import TaskRail from './task-rail.vue';

const tasks = ref<CreationTask[]>([]);
const railLoading = ref(false);
const activeTaskId = ref<NailId>();

async function loadTasks() {
  railLoading.value = true;
  try {
    const result = await nailApi.creationList({ pageNum: 1, pageSize: 50 });
    tasks.value = result.rows;
    if (
      activeTaskId.value &&
      !result.rows.some((item) => item.id === activeTaskId.value)
    ) {
      // 当前档案已被清理时回到创作台
      activeTaskId.value = undefined;
    }
  } finally {
    railLoading.value = false;
  }
}

function selectTask(task: CreationTask) {
  activeTaskId.value = task.id;
}

function showComposer() {
  activeTaskId.value = undefined;
}

function onCreated(task: CreationTask) {
  activeTaskId.value = task.id;
  loadTasks();
}

let railTimer: number | undefined;
onMounted(() => {
  loadTasks();
  railTimer = window.setInterval(() => {
    if (
      document.visibilityState === 'visible' &&
      tasks.value.some((item) => ['PENDING', 'RUNNING'].includes(item.status))
    ) {
      loadTasks();
    }
  }, 8000);
});

onBeforeUnmount(() => {
  if (railTimer) window.clearInterval(railTimer);
});
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page studio-page">
      <NailPageHeader
        title="AI创作"
        description="围绕甲型、材质与配色生成设计方案，每次创作都会保留可追踪的设计档案。"
      />

      <div class="studio-shell">
        <TaskRail
          :active-id="activeTaskId"
          :loading="railLoading"
          :tasks="tasks"
          @create="showComposer"
          @refresh="loadTasks"
          @select="selectTask"
        />

        <Transition name="studio-fade" mode="out-in">
          <Composer v-if="!activeTaskId" key="composer" @created="onCreated" />
          <div v-else :key="`detail-${activeTaskId}`" class="min-w-0">
            <TaskDetail
              :task-id="activeTaskId"
              @back="showComposer"
              @changed="loadTasks"
              @created-iteration="onCreated"
            />
          </div>
        </Transition>
      </div>
    </div>
  </Page>
</template>

<style scoped>
.studio-page {
  --studio-rose: #a66d78;
  --studio-rose-border: #d8bcc2;
  --studio-rose-soft: #faf4f5;
  --studio-rose-fill: #d4a5af;
}

.dark .studio-page {
  --studio-rose: #c9929d;
  --studio-rose-border: #6d4a52;
  --studio-rose-soft: #39292d;
  --studio-rose-fill: #7d5560;
}

.studio-shell {
  display: grid;
  grid-template-columns: 260px minmax(0, 1fr);
  align-items: start;
  gap: 12px;
}

.studio-fade-enter-active,
.studio-fade-leave-active {
  transition:
    opacity 0.18s ease,
    transform 0.18s ease;
}

.studio-fade-enter-from,
.studio-fade-leave-to {
  opacity: 0;
  transform: translateY(6px);
}

@media (max-width: 1100px) {
  .studio-shell {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .studio-fade-enter-active,
  .studio-fade-leave-active {
    transition: none;
  }
}
</style>
