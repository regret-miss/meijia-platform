<script setup lang="ts">
/* eslint-disable vue/html-closing-bracket-newline */
import type { NailStyleAsset } from '#/api/nail';

import { reactive, ref, watch } from 'vue';

import { InboxOutlined, UploadOutlined } from '@ant-design/icons-vue';
import {
  Button as AButton,
  Checkbox as ACheckbox,
  Empty as AEmpty,
  Input as AInput,
  Modal as AModal,
  Select as ASelect,
  Spin as ASpin,
  message,
} from 'ant-design-vue';

import { nailApi } from '#/api/nail';

import { copyrightStatusOptions } from '../_shared/options';
import { runIdempotent } from '../_shared/request-ids';

const props = defineProps<{
  open: boolean;
  selectedId?: number;
}>();

const emit = defineEmits<{
  close: [];
  picked: [asset: NailStyleAsset];
}>();

const assets = ref<NailStyleAsset[]>([]);
const loading = ref(false);
const loaded = ref(false);
const uploading = ref(false);
const fileInput = ref<HTMLInputElement>();
const pendingFile = ref<File>();
const uploadForm = reactive({
  aiUsable: true,
  copyrightStatus: 'AUTHORIZED',
  name: '',
});

const usableAssets = () =>
  assets.value.filter((item) => item.aiUsable && item.status === 'ACTIVE');

async function loadAssets() {
  loading.value = true;
  try {
    const result = await nailApi.styleList({
      pageNum: 1,
      pageSize: 60,
      status: 'ACTIVE',
    });
    assets.value = result.rows;
    loaded.value = true;
  } finally {
    loading.value = false;
  }
}

function triggerUpload() {
  fileInput.value?.click();
}

function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  input.value = '';
  if (!file) return;
  if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
    message.warning('请选择 PNG、JPG 或 WebP 图片');
    return;
  }
  if (file.size > 10 * 1024 * 1024) {
    message.warning('图片大小不能超过 10MB');
    return;
  }
  pendingFile.value = file;
  uploadForm.name = file.name.replace(/\.[^.]+$/, '');
}

async function confirmUpload() {
  const file = pendingFile.value;
  if (!file) return;
  const name = uploadForm.name.trim();
  if (!name) {
    message.warning('请填写参考图名称');
    return;
  }
  uploading.value = true;
  try {
    const asset = await runIdempotent('creation:reference:upload', (rid) =>
      nailApi.styleUpload(
        file,
        {
          aiUsable: uploadForm.aiUsable,
          category: '',
          colorFamily: '',
          copyrightStatus: uploadForm.copyrightStatus,
          craft: '',
          nailShape: '',
          name,
          status: 'ACTIVE',
          style: '',
          tags: [],
        },
        rid,
      ),
    );
    message.success('参考图已上传，生成时将自动采用图生图');
    assets.value = [asset, ...assets.value];
    pendingFile.value = undefined;
    emit('picked', asset);
    emit('close');
  } finally {
    uploading.value = false;
  }
}

function pick(asset: NailStyleAsset) {
  emit('picked', asset);
  emit('close');
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      pendingFile.value = undefined;
      if (!loaded.value) loadAssets();
    }
  },
);
</script>

<template>
  <AModal
    :footer="null"
    :open="open"
    title="选择参考款式"
    width="min(860px, 96vw)"
    @cancel="emit('close')"
  >
    <div class="upload-strip">
      <div class="upload-copy">
        <InboxOutlined class="upload-icon" />
        <div>
          <b>直接上传参考图</b>
          <small
            >PNG / JPG / WebP，10MB 以内。上传即确认图片已获使用授权。</small
          >
        </div>
      </div>
      <div class="upload-fields">
        <AInput
          v-model:value="uploadForm.name"
          :disabled="!pendingFile"
          placeholder="参考图名称"
          style="width: 180px"
        />
        <ASelect
          v-model:value="uploadForm.copyrightStatus"
          :options="copyrightStatusOptions"
          style="width: 130px"
        />
        <ACheckbox v-model:checked="uploadForm.aiUsable">
          允许 AI 使用
        </ACheckbox>
        <AButton
          :disabled="!pendingFile"
          :loading="uploading"
          type="primary"
          @click="confirmUpload"
        >
          <template #icon><UploadOutlined /></template>
          上传
        </AButton>
      </div>
      <input
        ref="fileInput"
        accept="image/png,image/jpeg,image/webp"
        hidden
        type="file"
        @change="onFileChange"
      />
      <AButton class="upload-entry" @click="triggerUpload">
        <template #icon><UploadOutlined /></template>
        {{ pendingFile ? '重新选择图片' : '选择图片' }}
      </AButton>
    </div>

    <ASpin :spinning="loading">
      <div v-if="usableAssets().length > 0" class="asset-grid">
        <button
          v-for="asset in usableAssets()"
          :key="asset.id"
          class="asset-card"
          :class="[{ active: selectedId === asset.id }]"
          type="button"
          @click="pick(asset)"
        >
          <img
            :alt="asset.name"
            :src="asset.thumbnailUrl || asset.previewUrl"
            loading="lazy"
          />
          <span class="asset-meta">
            <b>{{ asset.name }}</b>
            <small>{{ asset.width }} × {{ asset.height }}</small>
          </span>
        </button>
      </div>
      <AEmpty
        v-else-if="!loading"
        description="还没有可用于 AI 创作的款式资产，请先上传参考图"
      />
    </ASpin>
  </AModal>
</template>

<style scoped>
.upload-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 14px;
  padding: 12px 14px;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: var(--studio-rose-soft);
}

.upload-copy {
  display: flex;
  align-items: center;
  gap: 10px;
}

.upload-icon {
  color: var(--studio-rose);
  font-size: 20px;
}

.upload-copy > div {
  display: grid;
  gap: 2px;
}

.upload-copy b {
  font-size: 13px;
}

.upload-copy small {
  color: hsl(var(--muted-foreground));
  font-size: 11px;
}

.upload-fields {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.upload-entry {
  order: -1;
}

.asset-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
  max-height: 480px;
  overflow-y: auto;
  padding: 4px;
  scrollbar-width: thin;
}

.asset-card {
  overflow: hidden;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--card));
  text-align: left;
  transition: border-color 0.18s ease;
}

.asset-card:hover {
  border-color: var(--studio-rose-border);
}

.asset-card.active {
  border-color: var(--studio-rose);
  box-shadow: inset 0 0 0 1px var(--studio-rose);
}

.asset-card img {
  display: block;
  width: 100%;
  aspect-ratio: 1;
  object-fit: cover;
  background: hsl(var(--muted));
}

.asset-meta {
  display: grid;
  gap: 2px;
  padding: 8px 10px;
}

.asset-meta b {
  overflow: hidden;
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.asset-meta small {
  color: hsl(var(--muted-foreground));
  font-size: 10.5px;
}

@media (max-width: 900px) {
  .asset-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (prefers-reduced-motion: reduce) {
  .asset-card {
    transition: none;
  }
}
</style>
