<script setup lang="ts">
import type { CreationTask, NailId } from '#/api/nail';

import { ReloadOutlined, ThunderboltOutlined } from '@ant-design/icons-vue';
import { Button as AButton, Tooltip as ATooltip } from 'ant-design-vue';

import { creationTaskLabel } from './presentation';

defineProps<{
  activeId?: NailId;
  loading: boolean;
  tasks: CreationTask[];
}>();

const emit = defineEmits<{
  create: [];
  refresh: [];
  select: [task: CreationTask];
}>();

function statusTone(status: string) {
  if (status === 'SUCCEEDED') return 'done';
  if (status === 'FAILED') return 'failed';
  if (status === 'PARTIAL_SUCCEEDED') return 'partial';
  return 'working';
}
</script>

<template>
  <aside class="task-rail">
    <header class="rail-header">
      <div class="rail-heading">
        <strong>设计档案</strong>
        <ATooltip title="刷新设计档案">
          <AButton :loading="loading" size="small" @click="emit('refresh')">
            <template #icon><ReloadOutlined /></template>
          </AButton>
        </ATooltip>
      </div>

      <AButton block class="new-design" type="primary" @click="emit('create')">
        <template #icon><ThunderboltOutlined /></template>
        开始新设计
      </AButton>
    </header>

    <div class="rail-list" :class="{ loading }">
      <button
        v-for="task in tasks"
        :key="task.id"
        class="rail-task"
        :class="[{ active: activeId === task.id }]"
        type="button"
        @click="emit('select', task)"
      >
        <span class="task-cover">
          <img
            v-if="task.results?.[0]?.previewUrl"
            :src="task.results[0].previewUrl"
            :alt="`${task.title} 封面`"
            loading="lazy"
          />
          <span v-else class="cover-fallback">✦</span>
        </span>
        <span class="task-copy">
          <b>{{ task.title }}</b>
          <small>
            {{ creationTaskLabel(task.status) }} · {{ task.createTime }}
          </small>
        </span>
        <i class="status-dot" :class="[statusTone(task.status)]"></i>
      </button>

      <div v-if="!loading && tasks.length === 0" class="rail-empty">
        <span class="empty-glyph">✦</span>
        <p>还没有设计档案</p>
        <small>完成第一张作品后会自动归档</small>
      </div>
      <p v-if="!loading && tasks.length > 0" class="rail-footnote">
        仅展示最近 50 条记录
      </p>
    </div>
  </aside>
</template>

<style scoped>
.task-rail {
  display: flex;
  flex-direction: column;
  min-width: 0;
  overflow: hidden;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--card));
}

.rail-header {
  display: grid;
  gap: 12px;
  padding: 14px;
  border-bottom: 1px solid hsl(var(--border));
}

.rail-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.rail-heading strong {
  font-size: 15px;
  font-weight: 650;
  letter-spacing: -0.02em;
}

.new-design {
  margin: 0;
}

.rail-list {
  flex: 1;
  min-height: 120px;
  overflow-y: auto;
  padding: 8px;
  scrollbar-width: thin;
}

.rail-task {
  display: grid;
  grid-template-columns: 44px minmax(0, 1fr) 8px;
  align-items: center;
  gap: 10px;
  width: 100%;
  margin-bottom: 2px;
  padding: 8px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  text-align: left;
  transition:
    background-color 0.18s ease,
    border-color 0.18s ease;
}

.rail-task:hover {
  border-color: hsl(var(--border));
  background: hsl(var(--accent) / 40%);
}

.rail-task.active {
  border-color: var(--studio-rose-border);
  background: var(--studio-rose-soft);
}

.task-cover {
  position: relative;
  display: grid;
  width: 44px;
  height: 44px;
  flex: none;
  place-items: center;
  overflow: hidden;
  border: 1px solid hsl(var(--border));
  border-radius: 5px;
  background: hsl(var(--muted));
}

.task-cover img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cover-fallback {
  color: var(--studio-rose);
  font-size: 15px;
}

.task-copy {
  display: grid;
  min-width: 0;
  gap: 3px;
}

.task-copy b {
  overflow: hidden;
  font-size: 12.5px;
  font-weight: 570;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-copy small {
  overflow: hidden;
  color: hsl(var(--muted-foreground));
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: hsl(var(--muted-foreground) / 55%);
}

.status-dot.done {
  background: #4c9c72;
}

.status-dot.partial,
.status-dot.working {
  background: #c9963f;
}

.status-dot.failed {
  background: #c95d63;
}

.rail-empty {
  padding: 42px 10px;
  color: hsl(var(--muted-foreground));
  text-align: center;
}

.empty-glyph {
  color: var(--studio-rose);
  font-size: 22px;
}

.rail-empty p {
  margin: 10px 0 3px;
  color: hsl(var(--foreground));
  font-size: 13px;
}

.rail-empty small {
  font-size: 11px;
}

.rail-footnote {
  margin: 6px 0 0;
  color: hsl(var(--muted-foreground) / 70%);
  font-size: 10.5px;
  text-align: center;
}

@media (prefers-reduced-motion: reduce) {
  .rail-task {
    transition: none;
  }
}
</style>
