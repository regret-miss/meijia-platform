<script setup lang="ts">
import type {
  FinishPreset,
  ViewerManifest,
  XrMode,
} from '@nail/experience-viewer';

import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';

import {
  deviceQuality,
  DISCLAIMER,
  FINISH_LABELS,
  FINISH_PRESETS,
  NailViewer,
  OrientationController,
} from '@nail/experience-viewer';
import { Alert, Button, message, Segmented, Space } from 'ant-design-vue';

import { downloadByData } from '#/utils/file/download';

import { useLatestRequest } from '../_shared/use-latest-request';

const props = defineProps<{ manifest: ViewerManifest }>();
const XR_MODES: XrMode[] = ['immersive-vr', 'immersive-ar'];
const beginLoad = useLatestRequest();
const host = ref<HTMLElement>();
const failed = ref('');
const loading = ref(false);
const modelReady = ref(false);
const reliefAvailable = ref(false);
const auto = ref(false);
const finish = ref<FinishPreset>('GLOSS');
const canGyro = OrientationController.supported();
const gyro = ref(false);
const xrModes = ref<XrMode[]>([]);
const canPickFinish = computed(
  () => modelReady.value && !loading.value && !failed.value,
);
const finishOptions = computed(() =>
  (Object.keys(FINISH_PRESETS) as FinishPreset[]).map((value) => ({
    disabled: value === 'RELIEF' && !reliefAvailable.value,
    label: FINISH_LABELS[value],
    value,
  })),
);
let viewer: NailViewer | undefined;
function pickFinish(value: number | string) {
  const option = finishOptions.value.find((item) => item.value === value);
  if (!viewer || !canPickFinish.value || !option || option.disabled) return;
  finish.value = option.value;
  viewer.setFinishPreset(finish.value);
}
function toggleAuto() {
  auto.value = !auto.value;
  viewer?.setAutoRotate(auto.value);
}
async function toggleGyro() {
  if (!viewer) return;
  if (gyro.value) {
    viewer.stopGyro();
    gyro.value = false;
    return;
  }
  try {
    await viewer.startGyro();
    gyro.value = true;
  } catch (error) {
    gyro.value = false;
    message.warning(errorText(error));
  }
}
async function enterXr(mode: XrMode) {
  try {
    await viewer?.enterXR(mode);
  } catch (error) {
    message.warning(errorText(error));
  }
}
async function capture() {
  if (!viewer) return;
  try {
    downloadByData(
      await viewer.screenshot(),
      `${props.manifest.assetId}.png`,
      'image/png',
    );
  } catch (error) {
    message.warning(errorText(error));
  }
}
function errorText(error: unknown) {
  return error instanceof Error ? error.message : String(error);
}
async function load() {
  const instance = viewer;
  if (!instance) return;
  const isCurrent = beginLoad();
  failed.value = '';
  loading.value = true;
  modelReady.value = false;
  reliefAvailable.value = false;
  try {
    const loaded = await instance.load(props.manifest, deviceQuality());
    if (!isCurrent() || !loaded || failed.value) return;
    reliefAvailable.value = instance.hasReliefDetail();
    // 新资产没有起伏数据时，不能沿用上一资产的浮雕选择。
    if (finish.value === 'RELIEF' && !reliefAvailable.value) {
      finish.value = 'GLOSS';
      instance.setFinishPreset('GLOSS');
    }
    modelReady.value = true;
  } catch (error) {
    if (isCurrent()) {
      const reason = errorText(error);
      failed.value = `模型加载失败，请重新获取资产或查看设计原图（${reason}）`;
    }
  } finally {
    if (isCurrent()) loading.value = false;
  }
}
onMounted(() => {
  if (!host.value) return;
  try {
    viewer = new NailViewer(host.value, {
      basisPath: `${import.meta.env.BASE_URL}basis/`,
      onContextLost: () => {
        modelReady.value = false;
        reliefAvailable.value = false;
        failed.value = '3D 显示已暂停，请重新打开预览';
      },
      onGyroStopped: (reason) => {
        gyro.value = false;
        message.info(reason);
      },
    });
    const instance = viewer;
    void (async () => {
      if (!props.manifest.modes.webxr) return;
      const modes: XrMode[] = [];
      for (const mode of XR_MODES) {
        if (await instance.supportsXR(mode)) modes.push(mode);
      }
      xrModes.value = modes;
    })();
    void load();
  } catch (error) {
    failed.value = `浏览器无法启动 3D 显示（${errorText(error)}）`;
  }
});
watch(() => props.manifest, load);
onBeforeUnmount(() => viewer?.dispose());
</script>
<template>
  <div>
    <div
      ref="host"
      class="asset-viewer"
      :aria-busy="loading"
      aria-label="3D 资产审核预览"
    ></div>
    <Alert v-if="failed" type="error" :message="failed" />
    <div class="mt-3">
      <Segmented
        :disabled="!canPickFinish"
        :options="finishOptions"
        :value="finish"
        @change="pickFinish"
      />
      <p
        v-if="canPickFinish && !reliefAvailable"
        class="relief-hint"
        role="status"
      >
        该设计未附带起伏贴图，暂不支持浮雕预览。
      </p>
    </div>
    <Space class="mt-3" :wrap="true">
      <Button @click="viewer?.reset()">复位</Button>
      <Button @click="toggleAuto">{{ auto ? '停止旋转' : '自动旋转' }}</Button>
      <Button v-if="manifest.modes.gyro && canGyro" @click="toggleGyro">
        {{ gyro ? '关闭体感' : '体感旋转' }}
      </Button>
      <Button
        v-if="xrModes.includes('immersive-vr')"
        @click="enterXr('immersive-vr')"
      >
        进入 VR
      </Button>
      <Button
        v-if="xrModes.includes('immersive-ar')"
        @click="enterXr('immersive-ar')"
      >
        手机 AR 取景
      </Button>
      <Button @click="capture">截图</Button>
      <a :href="manifest.posterUrl" target="_blank" rel="noopener">
        查看设计原图
      </a>
    </Space>
    <p class="disclaimer">{{ DISCLAIMER }}</p>
  </div>
</template>
<style scoped>
.asset-viewer {
  height: clamp(240px, calc(100vh - 400px), 380px);
  background: var(--nail-accent-soft);
  border-radius: 8px;
  overflow: hidden;
}
.asset-viewer :deep(canvas) {
  display: block;
  width: 100%;
  height: 100%;
}
.disclaimer {
  margin: 12px 0;
  color: var(--nail-text-muted);
  font-size: 12px;
}
.relief-hint {
  margin: 8px 0;
  color: var(--nail-text-muted);
  font-size: 12px;
}
</style>
