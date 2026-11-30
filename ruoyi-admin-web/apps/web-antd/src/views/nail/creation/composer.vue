<script setup lang="ts">
/* eslint-disable vue/html-closing-bracket-newline */
import type {
  CreationTask,
  CreationTaskInput,
  NailStyleAsset,
} from '#/api/nail';

import { computed, reactive, ref } from 'vue';

import {
  FolderOpenOutlined,
  PlusOutlined,
  RightOutlined,
  SettingOutlined,
} from '@ant-design/icons-vue';
import {
  Button as AButton,
  Drawer as ADrawer,
  Input as AInput,
  InputNumber as AInputNumber,
  RadioButton as ARadioButton,
  RadioGroup as ARadioGroup,
  Select as ASelect,
  Textarea as ATextarea,
  message,
} from 'ant-design-vue';

import { nailApi } from '#/api/nail';

import {
  creativeModeOptions,
  designStyleOptions,
  finishOptions,
  layoutStyleOptions,
  nailOptionLabel,
  nailShapeOptions,
  referenceStrategyOptions,
} from '../_shared/options';
import { runIdempotent } from '../_shared/request-ids';
import ReferencePicker from './reference-picker.vue';
import { aspectRatioOptions, nailTrends, resolutionOptions } from './trends';

const emit = defineEmits<{
  created: [task: CreationTask];
}>();

const submitting = ref(false);
const settingsOpen = ref(false);
const pickerOpen = ref(false);
const reference = ref<NailStyleAsset>();

function defaults(): CreationTaskInput {
  return {
    aspectRatio: '1:1',
    colorPalette: '',
    creativeMode: 'DESIGN_BOARD',
    designStyle: 'QUIET_LUXURY',
    finish: 'VELVET_CAT_EYE',
    layoutStyle: 'TWO_ACCENTS',
    nailShape: 'SHORT_ALMOND',
    outputCount: 2,
    prompt: '',
    referenceStrategy: 'REINTERPRET',
    resolution: '2K',
    taskType: 'TEXT_TO_IMAGE',
    title: '',
    trendPreset: 'CUSTOM',
  };
}

const form = reactive<CreationTaskInput>(defaults());

const canSubmit = computed(() => form.prompt.trim().length >= 2);

const paramSummary = computed(
  () =>
    `${nailOptionLabel(form.nailShape)} · ${nailOptionLabel(form.finish)} · ${form.aspectRatio}`,
);

function ratioStyle(ratio: string) {
  const [width = 1, height = 1] = ratio.split(':').map(Number);
  const max = Math.max(width, height);
  return {
    height: `${Math.max(9, Math.round((height / max) * 20))}px`,
    width: `${Math.max(9, Math.round((width / max) * 20))}px`,
  };
}

function applyTrend(value: string) {
  form.trendPreset = value;
  if (value === 'CUSTOM') {
    form.colorPalette = '';
    return;
  }
  const trend = nailTrends.find((item) => item.value === value);
  if (trend) {
    form.colorPalette = trend.palette;
    form.finish = trend.finish;
  }
}

function pickReference(asset: NailStyleAsset) {
  reference.value = asset;
  form.referenceAssetId = asset.id;
  form.taskType = 'IMAGE_TO_IMAGE';
}

function removeReference() {
  reference.value = undefined;
  form.referenceAssetId = undefined;
  form.taskType = 'TEXT_TO_IMAGE';
}

function resetComposer() {
  Object.assign(form, defaults());
  reference.value = undefined;
}

defineExpose({ resetComposer });

async function submit() {
  const prompt = form.prompt.trim();
  if (prompt.length < 2) {
    message.warning('请先描述这次想做的美甲设计');
    return;
  }
  if (form.taskType === 'IMAGE_TO_IMAGE' && !form.referenceAssetId) {
    message.warning('参考图改款需要先选择一张参考款式');
    return;
  }
  submitting.value = true;
  try {
    const title = (form.title ?? '').trim() || prompt.slice(0, 20);
    const payload: CreationTaskInput = {
      ...form,
      colorPalette: form.colorPalette.trim(),
      prompt,
      referenceAssetId:
        form.taskType === 'IMAGE_TO_IMAGE' ? form.referenceAssetId : undefined,
      title,
    };
    const key = `creation:studio:${title}:${prompt}:${form.seed ?? ''}`;
    const task = await runIdempotent(key, (rid) =>
      nailApi.creationCreate(payload, rid),
    );
    message.success('设计任务已创建，正在排队生成');
    resetComposer();
    emit('created', task);
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <main class="creation-canvas">
    <section class="canvas-intro">
      <div class="intro-copy">
        <h2>新建创作任务</h2>
      </div>
      <p class="intro-note">
        每次创作都会形成可追踪的设计档案，生成后可直接采纳进款式资产库。
      </p>
    </section>

    <section class="mode-row" aria-label="作品呈现方式">
      <button
        v-for="mode in creativeModeOptions"
        :key="mode.value"
        :class="{ active: form.creativeMode === mode.value }"
        type="button"
        @click="form.creativeMode = mode.value"
      >
        <b>{{ mode.label }}</b>
        <small>
          {{
            {
              SINGLE_NAIL: '聚焦单枚甲片的三维质感',
              DESIGN_BOARD: '完整展示十枚甲片与工艺细节',
              ON_HAND: '强调手型、肤色与真实佩戴质感',
            }[mode.value] ?? ''
          }}
        </small>
      </button>
    </section>

    <section class="brief-card">
      <div class="brief-label">
        <span>DESIGN BRIEF</span>
        <small>{{ form.prompt.length }} / 1000</small>
      </div>
      <ATextarea
        v-model:value="form.prompt"
        :maxlength="1000"
        :rows="3"
        :bordered="false"
        placeholder="描述场景、气质和想保留的细节。例如：适合初秋约会的克制高级款，烟粉猫眼为主，重点甲加入极细金边，不要堆钻。"
        @keydown.ctrl.enter="submit"
      />

      <button
        v-if="!reference"
        class="reference-entry"
        type="button"
        @click="pickerOpen = true"
      >
        <span class="entry-icon"><PlusOutlined /></span>
        <span class="entry-copy">
          <b>加入参考款式</b>
          <small>用于保留配色、材质或构图语言，自动进入图生图</small>
        </span>
        <RightOutlined class="entry-arrow" />
      </button>
      <div v-else class="reference-picked">
        <img
          :alt="reference.name"
          :src="reference.thumbnailUrl || reference.previewUrl"
        />
        <span class="picked-copy">
          <b>{{ reference.name }}</b>
          <small
            >已授权参考 · {{ reference.width }} × {{ reference.height }}</small
          >
        </span>
        <AButton size="small" @click="pickerOpen = true">更换</AButton>
        <AButton danger size="small" type="text" @click="removeReference">
          移除
        </AButton>
      </div>
    </section>

    <section class="trend-section">
      <div class="section-heading">
        <div>
          <h3>当季设计方向</h3>
        </div>
        <small>选择后仍可继续调整细节</small>
      </div>
      <div class="trend-grid">
        <button
          :class="{ active: form.trendPreset === 'CUSTOM' }"
          type="button"
          @click="applyTrend('CUSTOM')"
        >
          <span class="swatches">
            <i style="background: hsl(var(--muted))"></i>
            <i style="background: hsl(var(--border))"></i>
            <i style="background: hsl(var(--accent))"></i>
          </span>
          <b>自由发挥</b>
          <small>不选趋势，自由描述</small>
        </button>
        <button
          v-for="trend in nailTrends"
          :key="trend.value"
          :class="{ active: form.trendPreset === trend.value }"
          type="button"
          @click="applyTrend(trend.value)"
        >
          <span class="swatches">
            <i
              v-for="color in trend.colors"
              :key="color"
              :style="{ background: color }"
            ></i>
          </span>
          <b>{{ trend.label }}</b>
          <small>{{ trend.note }}</small>
        </button>
      </div>
    </section>

    <footer class="composer-actions">
      <AButton class="settings-button" block @click="settingsOpen = true">
        <SettingOutlined class="settings-icon" />
        <span class="settings-copy">
          <b>专业参数</b>
          <small>{{ paramSummary }}</small>
        </span>
      </AButton>
      <AButton
        :disabled="!canSubmit"
        :loading="submitting"
        class="generate-button"
        v-access:code="['nail:creation:create']"
        @click="submit"
      >
        <span class="generate-copy">
          <small>{{ form.outputCount }} 张 · {{ form.resolution }}</small>
          <b>{{ submitting ? '正在建立设计档案' : '生成设计提案' }}</b>
        </span>
        <RightOutlined />
      </AButton>
    </footer>

    <ADrawer
      v-model:open="settingsOpen"
      :body-style="{ padding: '20px 22px' }"
      title="专业设计参数"
      width="min(560px, 96vw)"
    >
      <div class="settings-sheet">
        <section class="settings-group">
          <label>任务标题</label>
          <AInput
            v-model:value="form.title"
            :maxlength="160"
            placeholder="留空则取创作描述前 20 字"
            allow-clear
          />
        </section>

        <section class="settings-group">
          <label>甲型</label>
          <ARadioGroup v-model:value="form.nailShape" class="chip-group">
            <ARadioButton
              v-for="item in nailShapeOptions"
              :key="item.value"
              :value="item.value"
            >
              {{ item.label }}
            </ARadioButton>
          </ARadioGroup>
        </section>

        <section class="settings-group">
          <label>材质与工艺</label>
          <ARadioGroup v-model:value="form.finish" class="chip-group">
            <ARadioButton
              v-for="item in finishOptions"
              :key="item.value"
              :value="item.value"
            >
              {{ item.label }}
            </ARadioButton>
          </ARadioGroup>
        </section>

        <div class="settings-grid">
          <section class="settings-group">
            <label>设计气质</label>
            <ASelect
              v-model:value="form.designStyle"
              :options="designStyleOptions"
            />
          </section>
          <section class="settings-group">
            <label>甲面布局</label>
            <ASelect
              v-model:value="form.layoutStyle"
              :options="layoutStyleOptions"
            />
          </section>
        </div>

        <section class="settings-group">
          <label>配色描述</label>
          <AInput
            v-model:value="form.colorPalette"
            :maxlength="120"
            placeholder="例如：烟粉、冷银、奶白"
            allow-clear
          />
        </section>

        <section v-if="reference" class="settings-group">
          <label>参考图使用方式</label>
          <ASelect
            v-model:value="form.referenceStrategy"
            :options="referenceStrategyOptions"
          />
        </section>

        <section class="settings-group">
          <label>画面比例</label>
          <ARadioGroup v-model:value="form.aspectRatio" class="ratio-group">
            <ARadioButton
              v-for="ratio in aspectRatioOptions"
              :key="ratio.value"
              :value="ratio.value"
            >
              <i :style="ratioStyle(ratio.value)"></i>
              <span>{{ ratio.label }}</span>
            </ARadioButton>
          </ARadioGroup>
        </section>

        <div class="settings-grid three">
          <section class="settings-group">
            <label>清晰度</label>
            <ASelect
              v-model:value="form.resolution"
              :options="resolutionOptions"
            />
          </section>
          <section class="settings-group">
            <label>方案数量</label>
            <ARadioGroup v-model:value="form.outputCount" class="count-group">
              <ARadioButton :value="1">1 张</ARadioButton>
              <ARadioButton :value="2">2 张</ARadioButton>
            </ARadioGroup>
          </section>
          <section class="settings-group">
            <label>随机种子</label>
            <AInputNumber
              v-model:value="form.seed"
              :min="1"
              placeholder="复现用"
              style="width: 100%"
            />
          </section>
        </div>

        <p class="settings-footnote">
          <FolderOpenOutlined />
          随机种子用于复现同一构图；试点阶段单次最多生成 2 张。
        </p>
      </div>
    </ADrawer>

    <ReferencePicker
      :open="pickerOpen"
      :selected-id="reference?.id"
      @close="pickerOpen = false"
      @picked="pickReference"
    />
  </main>
</template>

<style scoped>
.creation-canvas {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  min-width: 0;
  overflow: hidden;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--card));
  align-content: start;
}

.canvas-intro {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px 24px;
  padding: 22px 26px;
  border-bottom: 1px solid hsl(var(--border));
  background: hsl(var(--muted) / 45%);
}

.intro-copy h2 {
  margin: 5px 0 0;
  font-size: 20px;
  font-weight: 640;
  letter-spacing: -0.03em;
}

.intro-note {
  max-width: 320px;
  margin: 0;
  color: hsl(var(--muted-foreground));
  font-size: 11.5px;
  line-height: 1.6;
}

.mode-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  border-bottom: 1px solid hsl(var(--border));
}

.mode-row button {
  display: grid;
  gap: 4px;
  padding: 15px 20px;
  border: 0;
  border-right: 1px solid hsl(var(--border));
  background: transparent;
  color: hsl(var(--muted-foreground));
  text-align: left;
  transition: background-color 0.18s ease;
}

.mode-row button:last-child {
  border-right: 0;
}

.mode-row button:hover {
  background: hsl(var(--accent) / 35%);
}

.mode-row button.active {
  box-shadow: inset 0 -2px var(--studio-rose);
  color: hsl(var(--foreground));
}

.mode-row b {
  font-size: 13px;
  font-weight: 600;
}

.mode-row small {
  font-size: 10.5px;
}

.brief-card {
  padding: 16px 26px 18px;
  border-bottom: 1px solid hsl(var(--border));
}

.brief-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 4px;
}

.brief-label span {
  color: var(--studio-rose);
  font-family: Georgia, 'Times New Roman', serif;
  font-size: 10px;
  letter-spacing: 0.14em;
}

.brief-label small {
  color: hsl(var(--muted-foreground) / 70%);
  font-size: 10px;
}

.brief-card :deep(.ant-input) {
  padding: 0;
  color: hsl(var(--foreground));
  font-size: 14px;
  line-height: 1.8;
}

.reference-entry {
  display: grid;
  grid-template-columns: 34px minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
  width: 100%;
  margin-top: 12px;
  padding: 11px 12px;
  border: 1px dashed hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--muted) / 35%);
  color: hsl(var(--muted-foreground));
  text-align: left;
  transition: border-color 0.18s ease;
}

.reference-entry:hover {
  border-color: var(--studio-rose-border);
}

.entry-icon {
  display: grid;
  width: 34px;
  height: 34px;
  place-items: center;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--card));
  color: var(--studio-rose);
}

.entry-copy {
  display: grid;
  gap: 2px;
}

.entry-copy b {
  color: hsl(var(--foreground));
  font-size: 12.5px;
}

.entry-copy small {
  font-size: 10.5px;
}

.entry-arrow {
  color: hsl(var(--muted-foreground) / 60%);
}

.reference-picked {
  display: grid;
  grid-template-columns: 50px minmax(0, 1fr) auto auto;
  align-items: center;
  gap: 10px;
  margin-top: 12px;
  padding: 8px 10px;
  border: 1px solid var(--studio-rose-border);
  border-radius: 6px;
  background: var(--studio-rose-soft);
}

.reference-picked img {
  width: 50px;
  height: 50px;
  border-radius: 5px;
  object-fit: cover;
}

.picked-copy {
  display: grid;
  min-width: 0;
  gap: 2px;
}

.picked-copy b {
  overflow: hidden;
  font-size: 12.5px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.picked-copy small {
  color: hsl(var(--muted-foreground));
  font-size: 10.5px;
}

.trend-section {
  padding: 18px 26px 20px;
}

.section-heading {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.section-heading h3 {
  margin: 3px 0 0;
  font-size: 15px;
  font-weight: 640;
}

.section-heading small {
  color: hsl(var(--muted-foreground));
  font-size: 10.5px;
}

.trend-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 8px;
}

.trend-grid button {
  min-width: 0;
  padding: 10px;
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
  background: hsl(var(--card));
  text-align: left;
  transition: border-color 0.18s ease;
}

.trend-grid button:hover {
  border-color: var(--studio-rose-border);
}

.trend-grid button.active {
  border-color: var(--studio-rose);
  box-shadow: inset 0 0 0 1px var(--studio-rose);
  background: var(--studio-rose-soft);
}

.swatches {
  display: flex;
  height: 7px;
  margin-bottom: 9px;
  overflow: hidden;
  border-radius: 3px;
}

.swatches i {
  flex: 1;
}

.trend-grid b,
.trend-grid small {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.trend-grid b {
  font-size: 11.5px;
  font-weight: 570;
}

.trend-grid small {
  margin-top: 3px;
  color: hsl(var(--muted-foreground));
  font-size: 9.5px;
}

.composer-actions {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 250px;
  gap: 10px;
  padding: 14px 16px;
  border-top: 1px solid hsl(var(--border));
  background: hsl(var(--muted) / 45%);
}

.settings-button {
  display: flex;
  align-items: center;
  gap: 10px;
  height: auto;
  justify-content: flex-start;
  padding: 9px 14px;
  text-align: left;
}

.settings-icon {
  color: var(--studio-rose);
  font-size: 16px;
}

.settings-copy {
  display: grid;
  gap: 1px;
  text-align: left;
}

.settings-copy b {
  font-size: 12px;
  font-weight: 600;
}

.settings-copy small {
  color: hsl(var(--muted-foreground));
  font-size: 10.5px;
}

.generate-button {
  display: flex;
  align-items: center;
  height: auto;
  justify-content: space-between;
  gap: 12px;
  border-color: hsl(var(--foreground));
  background: hsl(var(--foreground));
  color: hsl(var(--background));
  padding: 9px 16px;
}

.generate-button:disabled {
  color: hsl(var(--background) / 60%);
  cursor: not-allowed;
  opacity: 0.5;
}

.generate-copy {
  display: grid;
  gap: 1px;
  text-align: left;
}

.generate-copy small {
  font-size: 9.5px;
  opacity: 0.75;
}

.generate-copy b {
  font-size: 13px;
  font-weight: 620;
}

.settings-sheet {
  display: grid;
  gap: 18px;
}

.settings-group {
  display: grid;
  gap: 8px;
}

.settings-group > label {
  color: hsl(var(--foreground) / 80%);
  font-size: 11.5px;
  font-weight: 620;
}

.chip-group,
.ratio-group {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.chip-group :deep(.ant-radio-button-wrapper),
.ratio-group :deep(.ant-radio-button-wrapper) {
  border: 1px solid hsl(var(--border));
  border-radius: 6px;
}

.chip-group :deep(.ant-radio-button-wrapper:not(:first-child))::before,
.ratio-group :deep(.ant-radio-button-wrapper:not(:first-child))::before {
  display: none;
}

.ratio-group :deep(.ant-radio-button-wrapper) {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.ratio-group i {
  display: block;
  border: 1.5px solid currentcolor;
  border-radius: 2px;
}

.ratio-group span {
  font-size: 10.5px;
}

.settings-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.settings-grid.three {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.settings-footnote {
  display: flex;
  align-items: center;
  gap: 7px;
  margin: 0;
  color: hsl(var(--muted-foreground));
  font-size: 11px;
}

@media (max-width: 1100px) {
  .trend-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 760px) {
  .canvas-intro {
    padding: 18px;
  }

  .mode-row {
    grid-template-columns: 1fr;
  }

  .mode-row button {
    border-right: 0;
    border-bottom: 1px solid hsl(var(--border));
  }

  .brief-card,
  .trend-section {
    padding: 18px;
  }

  .trend-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .composer-actions {
    grid-template-columns: 1fr;
  }

  .settings-grid,
  .settings-grid.three {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .mode-row button,
  .reference-entry,
  .trend-grid button {
    transition: none;
  }
}
</style>
