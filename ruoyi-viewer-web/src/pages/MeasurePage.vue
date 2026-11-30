<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue';

import type { Finger, HandSize, ProfileView, Side, VersionView } from '../api/handProfile';
import type { MeasureResult, MeasureTaskView } from '../api/measure';
import type { Point } from '../measure/calibration';

import {
  confirmProfileVersion,
  createProfile,
  currentProfile,
  deleteHandPhoto,
  FINGERS,
  fetchHandPhoto,
  getProfileVersion,
  submitMeasurement,
  submitProfile,
  uploadHandPhoto,
} from '../api/handProfile';
import {
  confirmMeasureTask,
  createMeasureTask,
  parseResult,
  waitForMeasure,
} from '../api/measure';
import { track, useWebviewBridge } from '../bridge';
import { calibrationWarnings, REFERENCE_PRESETS } from '../measure/calibration';
import { requireNumericId } from '../measure/ids';
import MeasureCanvas from '../measure/MeasureCanvas.vue';
import MeasureRuler from '../measure/MeasureRuler.vue';
import { coverageHint, suggestSizes, type Suggestion } from '../measure/nails';
import { MAX_UPLOAD_BYTES, prepareHandPhoto } from '../measure/photo';
import {
  formatMillimeters,
  LENGTH_MAX_MM,
  STEP_MM,
  toMillimeters,
  WIDTH_MAX_MM,
} from '../measure/sizes';
import { query } from '../query';

interface MeasureRow {
  finger: Finger;
  label: string;
  widthMm: string;
  lengthMm: string;
}

/** 可编辑状态集，与后端 HandProfileQueries.editable 一致。 */
const EDITABLE = ['DRAFT', 'RETAKE_PHOTO', 'REMEASURE', 'CONFIRMED'];
const STATUS_TEXT: Record<string, string> = {
  DRAFT: '草稿：可继续补照片与测量',
  SUBMITTED: '已提交：等待门店复核',
  AWAITING_CONFIRMATION: '有候选版本待你确认',
  RETAKE_PHOTO: '复核判定：请重拍照片',
  REMEASURE: '复核判定：请重新测量',
  CONFIRMED: '已确认：可用于下单',
};
/** 后端 HandPhotoImage 的抽样结论只给方向性提示，真正的把关在复核。 */
const QUALITY_HINTS: Record<string, string> = {
  LOW_LIGHT: '光线偏暗，建议自然光下重拍',
  HIGH_LIGHT: '画面过曝，避开直射强光与反光',
  CHECK_ALL_FIVE_FINGERS: '请确认五指全部入镜且无遮挡',
};
const SIDE_LABELS: Record<Side, string> = { LEFT: '左手', RIGHT: '右手' };
const SIDES: Side[] = ['LEFT', 'RIGHT'];
/** 拍摄要点：真机上"照片不合格"九成是这几件事，先讲清再让用户拍，比事后提示有用。 */
const SHOOTING_TIPS = [
  '自然光下拍，别开闪光灯，避免影子压在指甲上',
  '五指并拢平摊、指尖朝画面里侧，整只手掌入镜且周围留一点边',
  '手机与手背尽量平行（别斜着俯拍），手占画面一半以上',
  '要量毫米时，照片里放上银行卡/硬币作参照物，和手在同一平面',
];
/** 后端消费者端点只接受 KIT（门店测量只能由技师端认定），所以这里不给选择项。 */
const SOURCE = 'KIT' as const;

const profile = ref<ProfileView | null>(null);
const version = ref<VersionView | null>(null);
const loading = ref(true);
/** 进行中的动作名；非空时所有按钮禁用，避免并发写导致版本冲突。 */
const busy = ref('');
const notice = ref('');
const failed = ref('');
/** 读档案失败（网络/会话）要与"确实还没建档"区分开，否则会误导用户去重复建档。 */
const loadError = ref(false);
/** photoId → object URL（私有对象，必须带会话头取）。 */
const photoUrls = reactive<Record<string, string>>({});
/** side → 拍摄提示（长边不足/偏模糊），仅提示不阻断。 */
const photoWarnings = reactive<Record<string, string>>({});
/** side → 这张照片的自检结论：OK 可用 / CHECK 建议重拍（还没上传时为空）。 */
const photoVerdict = reactive<Record<string, 'OK' | 'CHECK' | ''>>({});
/** side → 上传进度 0~1（只在上传中显示）。 */
const photoProgress = reactive<Record<string, number>>({});
const rows = ref<MeasureRow[]>(FINGERS.map((def) => ({ ...def, widthMm: '', lengthMm: '' })));
/** 小程序 web-view 里的桥：有它才出"去下单"（浏览器直达没有原生页可跳）。 */
const { bridge, goOrder } = useWebviewBridge();

// ── AI 测量（§5.4"用户永远不从零开始量"）────────────────────────────────
/** 正在测哪只手。 */
const aiSide = ref<Side>('LEFT');
const presetIndex = ref(0);
const customMm = ref('');
/** 画布吐上来的标定线（原图像素坐标）。 */
const calibrationLine = ref<{ from: Point; to: Point } | null>(null);
const canvasRef = ref<InstanceType<typeof MeasureCanvas>>();
const measureBusy = ref(false);
const measureTask = ref<MeasureTaskView | null>(null);
/**
 * 两侧各自的 AI 结果都留着。原先只存"最近一次"的结果，切到另一只手再测就把它冲掉了，
 * 于是"按 AI 建议填入十指"永远只能填一只手，另一手必须重跑一次——这一步纯属白花时间。
 */
const resultsBySide = reactive<Record<Side, MeasureResult | null>>({ LEFT: null, RIGHT: null });
/** 当前选中手的结果（画布叠加、建议表、质量提示都跟着它走）。 */
const measureResult = computed(() => resultsBySide[aiSide.value]);
/** 十指表里展开的那一行（一次只展开一指，避免 20 把尺子同时铺开）。 */
const openFinger = ref<Finger | null>(null);
/** 填入前的快照，用于撤销（AI 建议会覆盖手工值，没有撤销就只能重敲）。 */
const rowsBeforeFill = ref<MeasureRow[] | null>(null);
/** 五指朝向是否反转（照片方向因人而异，给一个显式开关而不是猜）。 */
const reversedOrder = ref(false);

const knownMm = computed(() => {
  const custom = Number(customMm.value);
  if (customMm.value.trim() && custom >= 1 && custom <= 300) return custom;
  return REFERENCE_PRESETS[presetIndex.value]!.knownMm;
});

const aiSidePhotoUrl = computed(() => {
  const photo = photoOf(aiSide.value);
  return photo ? photoUrls[photo.id] : '';
});
/** 只要有一侧照片就能开始测；两侧齐了才能提交复核（那是后端 completePhotos 的口径）。 */
const anyPhotoReady = computed(() => !!photoOf('LEFT') || !!photoOf('RIGHT'));
const sideHasPhoto = (side: Side) => !!photoOf(side);
/** 缺标定线不再是阻断项：先出形状（HIGH_PRECISION），画线后再测一次出毫米（§5.2 的 MANUAL 流程）。 */
const calibrationIssues = computed(() => {
  const line = calibrationLine.value;
  if (!line) return [];
  return calibrationWarnings(line.from, line.to, knownMm.value);
});
const willSubmitCalibration = computed(
  () => !!calibrationLine.value && calibrationIssues.value.length === 0,
);

/** 某一侧的 AI 建议（结果只在该侧测过之后才有）。 */
function suggestionsFor(side: Side): Suggestion[] {
  const result = resultsBySide[side];
  return result ? suggestSizes(result.nails, side, reversedOrder.value) : [];
}
const suggestions = computed(() => suggestionsFor(aiSide.value));
/** 两侧建议按手指合并：十指表的刻度尺据此标"AI 建议"记号。 */
const suggestionByFinger = computed(() => {
  const map = new Map<Finger, Suggestion>();
  for (const side of SIDES) {
    for (const item of suggestionsFor(side)) map.set(item.finger, item);
  }
  return map;
});
/** 还有哪一侧没测过（"填入十指"要提醒用户，否则会以为 AI 没给那一侧）。 */
const unmeasuredSides = computed(() => SIDES.filter((side) => !resultsBySide[side]));
const suggestionHint = computed(() =>
  measureResult.value ? coverageHint(measureResult.value.nails) : '',
);
const measureQualityNote = computed(() => {
  const result = measureResult.value;
  if (!result) return '';
  if (result.needsCalibration) return '这次没有标定，只给形状不给毫米——请画标定线后重测。';
  const outOfRange = suggestions.value.filter((item) => !item.plausible).length;
  if (outOfRange) return `有 ${outOfRange} 枚超出常见甲宽（8~20mm），请核对参照物是否在画面内且与手同平面。`;
  return '';
});

const busyAny = computed(() => busy.value !== '');
const tokenMissing = computed(() => !query('token'));
const editable = computed(() => !!profile.value && EDITABLE.includes(profile.value.status));
const sizes = computed<HandSize[]>(() =>
  rows.value.map((row) => ({
    finger: row.finger,
    widthMm: toMillimeters(row.widthMm, WIDTH_MAX_MM) ?? Number.NaN,
    lengthMm: toMillimeters(row.lengthMm, LENGTH_MAX_MM) ?? Number.NaN,
  })),
);
const rowErrors = computed(() =>
  rows.value.map((row) => ({
    length: toMillimeters(row.lengthMm, LENGTH_MAX_MM) === null,
    width: toMillimeters(row.widthMm, WIDTH_MAX_MM) === null,
  })),
);
const measureValid = computed(() => rowErrors.value.every((error) => !error.width && !error.length));
const savedSizes = computed(() => profile.value?.sizes.length === 10);

function errorText(error: unknown) {
  return error instanceof Error ? error.message : String(error);
}

function photoOf(side: Side) {
  return profile.value?.photos.find((photo) => photo.side === side);
}

/** 提交前置条件与后端 HandProfileQueries.completePhotos + submit 一致。 */
const missingForSubmit = computed(() => {
  const list: string[] = [];
  if (!photoOf('LEFT')) list.push('左手照片');
  if (!photoOf('RIGHT')) list.push('右手照片');
  if (!savedSizes.value) list.push('十指测量（先保存）');
  return list;
});

function loadRows(sizes: HandSize[]) {
  if (sizes.length !== 10) return;
  const byFinger = new Map(sizes.map((size) => [size.finger, size]));
  rows.value = FINGERS.map((def) => {
    const size = byFinger.get(def.finger);
    return {
      ...def,
      widthMm: size ? formatMillimeters(size.widthMm) : '',
      lengthMm: size ? formatMillimeters(size.lengthMm) : '',
    };
  });
}

/** 档案照片只在内存里存活：换照片/卸载时回收 object URL，避免整页照片泄漏。 */
async function syncPhotos(current: ProfileView) {
  const keep = new Set(current.photos.map((photo) => photo.id));
  for (const id of Object.keys(photoUrls)) {
    if (!keep.has(id)) {
      URL.revokeObjectURL(photoUrls[id]);
      delete photoUrls[id];
    }
  }
  for (const photo of current.photos) {
    if (photoUrls[photo.id]) continue;
    try {
      photoUrls[photo.id] = await fetchHandPhoto(photo.id);
    } catch (error) {
      failed.value = errorText(error);
    }
  }
}

async function loadVersion(versionId: string) {
  try {
    version.value = await getProfileVersion(versionId);
  } catch (error) {
    failed.value = errorText(error);
  }
}

function applyProfile(next: ProfileView) {
  profile.value = next;
  void syncPhotos(next);
  if (next.candidateVersionId) void loadVersion(next.candidateVersionId);
  else version.value = null;
}

async function refresh() {
  busy.value = 'refresh';
  failed.value = '';
  try {
    const next = await currentProfile();
    if (!next) {
      profile.value = null;
      version.value = null;
      return;
    }
    applyProfile(next);
  } catch (error) {
    failed.value = errorText(error);
  } finally {
    busy.value = '';
  }
}

async function ensureProfile() {
  profile.value = null;
  version.value = null;
  busy.value = 'boot';
  failed.value = '';
  loadError.value = false;
  try {
    const existing = await currentProfile();
    if (existing) {
      applyProfile(existing);
      loadRows(existing.sizes);
      return;
    }
    const created = await createProfile();
    applyProfile(created);
  } catch (error) {
    failed.value = errorText(error);
    loadError.value = true;
  } finally {
    loading.value = false;
    busy.value = '';
  }
}

async function pickPhoto(side: Side, event: Event) {
  const input = event.target as HTMLInputElement;
  const file = input.files?.[0];
  // 清空 value，否则"重选同一张"不会再触发 change
  input.value = '';
  const current = profile.value;
  if (!file || !current) return;
  busy.value = `photo-${side}`;
  failed.value = '';
  notice.value = '';
  photoProgress[side] = 0;
  try {
    const prepared = await prepareHandPhoto(file);
    photoWarnings[side] = prepared.warnings.join('；');
    photoVerdict[side] = prepared.verdict;
    if (prepared.blob.size > MAX_UPLOAD_BYTES) {
      failed.value = `压缩后仍有 ${(prepared.blob.size / 1024 / 1024).toFixed(1)}MB，超过后端 10MB 上限，请降低分辨率后重拍`;
      return;
    }
    // 后端会重编码剥 EXIF；进度条给的是"这张照片传上去还要多久"
    applyProfile(
      await uploadHandPhoto(current.id, side, current.version, prepared.blob, undefined, (fraction) => {
        photoProgress[side] = fraction;
      }),
    );
    notice.value =
      `${SIDE_LABELS[side]}照片已上传（${prepared.width}×${prepared.height}` +
      `${prepared.scaled ? '，长边已压到 2400px' : ''}）` +
      `${prepared.verdict === 'CHECK' ? '，自检提示见下方' : ''}`;
  } catch (error) {
    failed.value = errorText(error);
  } finally {
    photoProgress[side] = 0;
    busy.value = '';
  }
}

async function removePhoto(side: Side) {
  const current = profile.value;
  if (!current) return;
  busy.value = `delete-${side}`;
  failed.value = '';
  notice.value = '';
  try {
    applyProfile(await deleteHandPhoto(current.id, side, current.version));
    photoWarnings[side] = '';
    photoVerdict[side] = '';
    notice.value = `${SIDE_LABELS[side]}照片已删除`;
  } catch (error) {
    failed.value = errorText(error);
  } finally {
    busy.value = '';
  }
}

async function saveMeasurement() {
  const current = profile.value;
  if (!current || !measureValid.value) return;
  busy.value = 'measure';
  failed.value = '';
  notice.value = '';
  try {
    applyProfile(
      await submitMeasurement(current.id, {
        sizes: sizes.value,
        source: SOURCE,
        version: current.version,
      }),
    );
    // 后端会把小数归一化到两位，回读一次展示值
    loadRows(profile.value?.sizes ?? []);
    notice.value = '测量已保存';
    void track('measure.saved');
  } catch (error) {
    failed.value = errorText(error);
  } finally {
    busy.value = '';
  }
}

async function doSubmit() {
  const current = profile.value;
  if (!current) return;
  busy.value = 'submit';
  failed.value = '';
  notice.value = '';
  try {
    applyProfile(await submitProfile(current.id, current.version));
    notice.value = '已提交：复核通过后会生成待确认版本';
    void track('measure.submitted');
  } catch (error) {
    failed.value = errorText(error);
  } finally {
    busy.value = '';
  }
}

async function doConfirm() {
  const current = profile.value;
  const candidate = current?.candidateVersionId;
  if (!current || !candidate) return;
  busy.value = 'confirm';
  failed.value = '';
  notice.value = '';
  try {
    version.value = await confirmProfileVersion(candidate, current.version);
    await refresh();
    notice.value = '档案版本已确认，可回小程序下单';
    void track('measure.confirmed');
  } catch (error) {
    failed.value = errorText(error);
  } finally {
    busy.value = '';
  }
}

/** "重来"只清当前这一侧的 AI 结果，保留标定线——线是用户手工对的，重测时不该让他再对一遍。 */
function resetAiResult() {
  measureTask.value = null;
  resultsBySide[aiSide.value] = null;
}

/** 清除标定线（画歪了/换参照物要重画）。画布 reset 会同时把 calibrationLine 置空。 */
function clearCalibration() {
  calibrationLine.value = null;
  canvasRef.value?.reset();
}

/**
 * 跑一次 AI 测量：有合法标定线走 MANUAL（后端出毫米），没有就走 HIGH_PRECISION
 * （后端只回形状并要求补标定）。这样"先看看指甲在哪、再决定量哪条线"也能用。
 */
async function runMeasure() {
  const photo = photoOf(aiSide.value);
  if (!photo) {
    failed.value = `请先上传${SIDE_LABELS[aiSide.value]}照片`;
    return;
  }
  // photo.id 是 19 位雪花 ID，只能当字符串转发：Number() 会把末几位取整成另一个 id
  let photoId: string;
  try {
    photoId = requireNumericId(photo.id, '照片');
  } catch (error) {
    failed.value = errorText(error);
    return;
  }
  measureBusy.value = true;
  failed.value = '';
  notice.value = '';
  try {
    const line = willSubmitCalibration.value ? calibrationLine.value : null;
    const created = await createMeasureTask(
      photoId,
      line ? 'MANUAL' : 'HIGH_PRECISION',
      line
        ? {
            x1: line.from.x,
            y1: line.from.y,
            x2: line.to.x,
            y2: line.to.y,
            knownMm: knownMm.value,
          }
        : null,
    );
    measureTask.value = created;
    const finished = await waitForMeasure(created.taskId);
    measureTask.value = finished;
    const result = parseResult(finished);
    resultsBySide[aiSide.value] = result;
    if (finished.status !== 'DONE') {
      failed.value = finished.message;
      return;
    }
    const nails = result?.nails.length ?? 0;
    notice.value = result?.needsCalibration
      ? `AI 找到 ${nails} 枚指甲（还没标定，只有形状）；沿参照物拖一条线再点一次就能出毫米`
      : `AI 测量完成：${nails} 枚检出`;
    void track('measure.ai.done', {
      side: aiSide.value,
      nails,
      calibrated: !result?.needsCalibration,
    });
  } catch (error) {
    failed.value = errorText(error);
  } finally {
    measureBusy.value = false;
  }
}

/**
 * 把 AI 建议填进十指表：两侧的建议合并着填（只填有毫米的项，用户随后用尺子微调）。
 * 覆盖前先留一份快照，用户可以撤销——AI 建议可能不如手工值准，不该"一填就没法回头"。
 */
function applySuggestions() {
  const before = rows.value.map((row) => ({ ...row }));
  let filled = 0;
  const next = rows.value.map((row) => {
    const item = suggestionByFinger.value.get(row.finger);
    if (!item?.widthMm || !item.lengthMm) return row;
    filled += 1;
    return {
      ...row,
      widthMm: formatMillimeters(Math.min(item.widthMm, WIDTH_MAX_MM)),
      lengthMm: formatMillimeters(Math.min(item.lengthMm, LENGTH_MAX_MM)),
    };
  });
  if (!filled) {
    notice.value = 'AI 还没有给出毫米（可能缺标定或还没测这一侧），请手动录入';
    return;
  }
  rowsBeforeFill.value = before;
  rows.value = next;
  const pending = unmeasuredSides.value.map((side) => SIDE_LABELS[side]).join('、');
  notice.value =
    `已按 AI 建议填入 ${filled} 指（可撤销）` +
    (pending ? `；${pending}还没测过，那几指需要手测或先跑一次 AI` : '；请逐指用尺子核对后再保存');
}

/** 撤销上一次"按 AI 建议填入"。 */
function undoFill() {
  if (!rowsBeforeFill.value) return;
  rows.value = rowsBeforeFill.value;
  rowsBeforeFill.value = null;
  notice.value = '已撤销 AI 填入，恢复到你原来的数值';
}

/** 建议表里逐指采纳（比整表覆盖更细，AI 有几枚不可信时可以只挑好的）。 */
function adoptSuggestion(item: Suggestion) {
  if (!item.widthMm || !item.lengthMm) return;
  const index = rows.value.findIndex((row) => row.finger === item.finger);
  if (index < 0) return;
  const row = rows.value[index]!;
  rows.value[index] = {
    ...row,
    widthMm: formatMillimeters(Math.min(item.widthMm, WIDTH_MAX_MM)),
    lengthMm: formatMillimeters(Math.min(item.lengthMm, LENGTH_MAX_MM)),
  };
  openFinger.value = item.finger;
  notice.value = `${item.label}已采纳 AI 建议，可用尺子微调`;
}

/**
 * 后端明确给了 canRetry（瞬时故障已退避重试过，仍失败但可再试），前端原先完全没用它——
 * 用户看到"测量失败"只能自己想办法，而重试入口其实一直都在数据里。
 */
const canRetryMeasure = computed(
  () => measureTask.value?.status === 'FAILED_FINAL' && measureTask.value.canRetry,
);

/** 重试：清掉这一侧的旧结果与任务，重跑一次（createMeasureTask 每次生成新的 X-Request-Id）。 */
async function retryMeasure() {
  if (measureBusy.value) return;
  const side = aiSide.value;
  resultsBySide[side] = null;
  measureTask.value = null;
  failed.value = '';
  await runMeasure();
}

/** 展开/收起某一指的刻度尺（一次只开一行）。 */
function toggleFinger(finger: Finger) {
  openFinger.value = openFinger.value === finger ? null : finger;
}

/** 单指校验文案：原先只有红边框，用户不知道错在哪。 */
function rowErrorText(index: number): string {
  const error = rowErrors.value[index];
  if (!error) return '';
  const row = rows.value[index];
  if (!row) return '';
  const parts: string[] = [];
  if (error.width) parts.push(`宽需在 1~${WIDTH_MAX_MM}mm（最多两位小数）`);
  if (error.length) parts.push(`长需在 1~${LENGTH_MAX_MM}mm（最多两位小数）`);
  return `${row.label}：${parts.join('；')}`;
}

/** 不可编辑的原因（状态机在把关，得说清楚而不是让按钮莫名点不动）。 */
const editableHint = computed(() => {
  const status = profile.value?.status;
  if (!status || editable.value) return '';
  return `${STATUS_TEXT[status] || status}——这个状态下不能改照片与尺寸；需要重测请先让门店复核打回，或用新的消费者档案。`;
});

/** 确认 AI 结果：advisory → 用户确认态（§5.3）。只提交当前表里有效的那几指。 */
async function confirmAiResult() {
  const task = measureTask.value;
  if (!task) return;
  const sizes = rows.value
    .map((row) => {
      const width = toMillimeters(row.widthMm, WIDTH_MAX_MM);
      const length = toMillimeters(row.lengthMm, LENGTH_MAX_MM);
      return width && length ? { finger: row.finger, widthMm: width, lengthMm: length } : null;
    })
    .filter((item): item is { finger: Finger; widthMm: number; lengthMm: number } => item !== null)
    .slice(0, 10);
  if (!sizes.length) {
    failed.value = '请先填入至少一指的尺寸再确认';
    return;
  }
  busy.value = 'confirm-ai';
  failed.value = '';
  notice.value = '';
  try {
    measureTask.value = await confirmMeasureTask(task.taskId, sizes);
    notice.value = 'AI 测量结果已确认，可作为本次录入的依据';
    void track('measure.ai.confirmed', { sizes: sizes.length });
  } catch (error) {
    failed.value = errorText(error);
  } finally {
    busy.value = '';
  }
}

onMounted(() => {
  void ensureProfile();
});
onBeforeUnmount(() => {
  for (const id of Object.keys(photoUrls)) URL.revokeObjectURL(photoUrls[id]);
});
</script>
<template>
  <div class="page">
    <header>
      <h1>手部尺寸测量</h1>
      <p class="hint">
        先上传左右手照片，再用 AI 测量自动量出十指尺寸（你只需在照片上沿银行卡/硬币拖一条标定线），
        然后 ±0.1mm 逐指微调、保存并提交复核。AI 结果仅供参考，最终尺寸以你确认为准。
      </p>
    </header>

    <p v-if="tokenMissing" class="failed">
      缺少会话 token：请从小程序进入本页（浏览器调试可带 ?token=…）。
    </p>
    <p v-if="failed" class="failed">{{ failed }}</p>
    <p v-if="notice" class="notice">{{ notice }}</p>

    <p v-if="loading" class="hint">正在读取档案…</p>

    <template v-else>
      <section v-if="loadError" class="card">
        <h2>档案读取失败</h2>
        <p class="hint">没有读到你的手部档案，请确认网络与登录状态后重试。</p>
        <button type="button" class="chip primary" :disabled="busyAny" @click="ensureProfile">
          重试
        </button>
      </section>

      <section v-else-if="!profile" class="card">
        <h2>还没有手部档案</h2>
        <p class="hint">建档后上传左右手照片、录入十指尺寸，提交复核。</p>
        <button type="button" class="chip primary" :disabled="busyAny" @click="ensureProfile">
          建立手部档案
        </button>
      </section>

      <template v-else>
        <section class="card">
          <div class="row">
            <h2>档案状态</h2>
            <span class="tag">{{ STATUS_TEXT[profile.status] || profile.status }}</span>
            <span class="tag">版本 {{ profile.version }}</span>
          </div>
          <div class="row">
            <button type="button" class="chip" :disabled="busyAny" @click="refresh">
              刷新状态
            </button>
            <span v-if="savedSizes" class="hint">已保存十指测量，可继续微调</span>
          </div>
        </section>

        <section class="card">
          <h2>手部照片</h2>
          <ul class="tips">
            <li v-for="tip in SHOOTING_TIPS" :key="tip">{{ tip }}</li>
          </ul>
          <p class="hint">照片仅用于建档复核，可随时删除。</p>
          <div v-for="side in SIDES" :key="side" class="photo">
            <div class="photo-head">
              <strong>{{ SIDE_LABELS[side] }}</strong>
              <span v-if="photoOf(side)" class="hint">
                {{ photoOf(side)?.width }}×{{ photoOf(side)?.height }} ·
                {{ ((photoOf(side)?.bytes ?? 0) / 1024).toFixed(0) }}KB
              </span>
              <span v-else class="hint">未上传</span>
            </div>
            <img
              v-if="photoOf(side) && photoUrls[photoOf(side)!.id]"
              class="preview"
              :src="photoUrls[photoOf(side)!.id]"
              :alt="`${SIDE_LABELS[side]}照片`"
            />
            <p v-if="photoOf(side)" class="hint">
              {{ QUALITY_HINTS[photoOf(side)!.qualityHint] || photoOf(side)!.qualityHint }}
            </p>
            <!-- 上传进度：手机照片是这条链上最大的一次请求，没有进度用户会以为卡死 -->
            <div v-if="busy === `photo-${side}`" class="progress" role="progressbar" :aria-label="`${SIDE_LABELS[side]}照片上传进度`">
              <span class="progress-bar" :style="{ width: `${Math.round(photoProgress[side] * 100)}%` }"></span>
            </div>
            <p v-if="photoWarnings[side]" :class="photoVerdict[side] === 'OK' ? 'hint' : 'warn'">
              {{ photoVerdict[side] === 'OK' ? '自动压缩：' : '建议重拍：' }}{{ photoWarnings[side] }}
            </p>
            <div class="row">
              <label class="chip file">
                {{ photoOf(side) ? '重拍' : '拍照' }}
                <input
                  type="file"
                  accept="image/*"
                  capture="environment"
                  :disabled="busyAny || !editable"
                  @change="pickPhoto(side, $event)"
                />
              </label>
              <label class="chip file">
                从相册选
                <input
                  type="file"
                  accept="image/*"
                  :disabled="busyAny || !editable"
                  @change="pickPhoto(side, $event)"
                />
              </label>
              <button
                v-if="photoOf(side)"
                type="button"
                class="chip"
                :disabled="busyAny"
                @click="removePhoto(side)"
              >
                删除
              </button>
            </div>
          </div>
        </section>

        <section class="card">
          <div class="row">
            <h2>AI 测量</h2>
            <span class="hint">先用参照物标定，再让 AI 量——结果可直接填入十指表</span>
          </div>

          <template v-if="anyPhotoReady">
            <div class="row" role="group" aria-label="选择要测量的手">
              <button
                v-for="side in SIDES"
                :key="side"
                type="button"
                class="chip"
                :class="{ active: aiSide === side }"
                :aria-pressed="aiSide === side"
                :disabled="measureBusy || !sideHasPhoto(side)"
                @click="aiSide = side; resetAiResult()"
              >
                {{ SIDE_LABELS[side] }}{{ sideHasPhoto(side) ? '' : '（未上传）' }}
              </button>
            </div>

            <div class="row">
              <label class="field-label" for="ref-preset">参照物</label>
              <select
                id="ref-preset"
                v-model.number="presetIndex"
                class="select"
                :disabled="measureBusy"
                @change="customMm = ''; resetAiResult()"
              >
                <option v-for="(preset, index) in REFERENCE_PRESETS" :key="preset.key" :value="index">
                  {{ preset.label }}
                </option>
              </select>
              <span class="hint">或自定义</span>
              <input
                v-model="customMm"
                class="input"
                inputmode="decimal"
                placeholder="mm"
                :disabled="measureBusy"
                aria-label="自定义参照物长度（毫米）"
              />
            </div>

            <MeasureCanvas
              v-if="aiSidePhotoUrl"
              ref="canvasRef"
              :source="aiSidePhotoUrl"
              :result="measureResult"
              :known-mm="knownMm"
              @update:calibration="calibrationLine = $event"
            />
            <p v-else class="hint">这一侧还没有照片，请先上传。</p>

            <p v-for="issue in calibrationIssues" :key="issue" class="warn">{{ issue }}</p>
            <p v-if="measureQualityNote" class="warn">{{ measureQualityNote }}</p>

            <div class="row">
              <button
                type="button"
                class="chip primary"
                :disabled="measureBusy || !aiSidePhotoUrl || calibrationIssues.length > 0"
                @click="runMeasure"
              >
                {{ measureBusy ? '正在测量…' : willSubmitCalibration ? '开始 AI 测量（带标定）' : '开始 AI 测量（先看形状）' }}
              </button>
              <button
                v-if="measureResult"
                type="button"
                class="chip"
                :disabled="measureBusy"
                @click="resetAiResult"
              >
                重来
              </button>
              <!-- 后端给了 canRetry 却一直没人用：失败后用户只能干瞪眼 -->
              <button
                v-if="canRetryMeasure"
                type="button"
                class="chip primary"
                :disabled="measureBusy"
                @click="retryMeasure"
              >
                {{ measureBusy ? '正在重试…' : '重试这次测量' }}
              </button>
              <button
                v-if="calibrationLine"
                type="button"
                class="chip"
                :disabled="measureBusy"
                @click="clearCalibration"
              >
                清除标定线
              </button>
            </div>
            <p v-if="canRetryMeasure" class="hint">
              上次失败：{{ measureTask?.message }}（属于可重试的瞬时故障）
            </p>

            <template v-if="measureResult">
              <p class="hint">
                {{ suggestionHint }} · 原图 {{ measureResult.imageWidth }}×{{ measureResult.imageHeight }}px ·
                标定 {{ measureResult.pixelsPerMm ? measureResult.pixelsPerMm.toFixed(2) + ' px/mm' : '缺失' }}
              </p>
              <div class="row">
                <button
                  type="button"
                  class="chip"
                  :class="{ active: reversedOrder }"
                  :aria-pressed="reversedOrder"
                  @click="reversedOrder = !reversedOrder"
                >
                  左右顺序反转
                </button>
                <button
                  type="button"
                  class="chip primary"
                  :disabled="busyAny || !editable"
                  @click="applySuggestions"
                >
                  按 AI 建议填入十指
                </button>
                <button
                  v-if="rowsBeforeFill"
                  type="button"
                  class="chip"
                  :disabled="busyAny || !editable"
                  @click="undoFill"
                >
                  撤销填入
                </button>
                <button
                  type="button"
                  class="chip"
                  :disabled="busyAny || !!measureTask?.confirmedAt"
                  @click="confirmAiResult"
                >
                  {{ measureTask?.confirmedAt ? 'AI 结果已确认' : '确认 AI 结果' }}
                </button>
              </div>
              <p v-if="unmeasuredSides.length" class="hint">
                {{ unmeasuredSides.map((side) => SIDE_LABELS[side]).join('、') }}还没跑过 AI，
                切到那一侧测一次就能一起填入。
              </p>

              <table class="suggest">
                <thead>
                  <tr>
                    <th>手指</th>
                    <th>AI 建议宽</th>
                    <th>AI 建议长</th>
                    <th>置信度</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="item in suggestions" :key="item.finger" :class="{ caution: !item.plausible }">
                    <td>{{ item.label }}</td>
                    <td>{{ item.widthMm === null ? '—' : item.widthMm + ' mm' }}</td>
                    <td>{{ item.lengthMm === null ? '—' : item.lengthMm + ' mm' }}</td>
                    <td>{{ (item.nail.score * 100).toFixed(0) }}%</td>
                    <td>
                      <!-- 逐指采纳：AI 有几枚不可信时可以只挑好的，不必整表覆盖 -->
                      <button
                        v-if="item.widthMm !== null && item.lengthMm !== null"
                        type="button"
                        class="adopt"
                        :disabled="busyAny || !editable"
                        :aria-label="`采纳 ${item.label} 的 AI 建议`"
                        @click="adoptSuggestion(item)"
                      >
                        采纳
                      </button>
                    </td>
                  </tr>
                </tbody>
              </table>
              <p class="hint">
                检出的甲按默认朝向对应五指（左手拇指在画面右侧、右手在左侧）；不对就点"左右顺序反转"，
                或直接在下面十指表里改。
              </p>
            </template>
          </template>
          <p v-else class="hint">上传任一侧照片后即可开始 AI 测量。</p>
        </section>

        <section class="card">
          <div class="row">
            <h2>十指尺寸</h2>
            <span class="hint">点开某一指用刻度尺拖 / 步进微调</span>
          </div>
          <p v-if="editableHint" class="warn">{{ editableHint }}</p>
          <!-- 现代刻度尺口径：列表只给读数概览，点开那一指才铺开尺子（20 把尺子同时铺开没法看） -->
          <div v-for="(row, index) in rows" :key="row.finger" class="finger-row">
            <button
              type="button"
              class="finger-head"
              :class="{ invalid: rowErrors[index]?.width || rowErrors[index]?.length }"
              :aria-expanded="openFinger === row.finger"
              @click="toggleFinger(row.finger)"
            >
              <span class="finger">{{ row.label }}</span>
              <span class="pair">
                <span class="pair-item">
                  <i>宽</i>{{ row.widthMm || '—' }}<em>mm</em>
                </span>
                <span class="pair-item">
                  <i>长</i>{{ row.lengthMm || '—' }}<em>mm</em>
                </span>
              </span>
              <span
                v-if="suggestionByFinger.get(row.finger)?.widthMm"
                class="ai-tag"
                title="AI 建议已给出，可用尺子上的「跳到 AI 建议」对齐"
              >
                AI
              </span>
              <span class="chev">{{ openFinger === row.finger ? '⌃' : '⌄' }}</span>
            </button>
            <div v-if="openFinger === row.finger" class="finger-body">
              <MeasureRuler
                v-model="row.widthMm"
                label="宽"
                :min="1"
                :max="WIDTH_MAX_MM"
                :step="STEP_MM"
                :ai-value="suggestionByFinger.get(row.finger)?.widthMm ?? null"
                :disabled="busyAny || !editable"
              />
              <MeasureRuler
                v-model="row.lengthMm"
                label="长"
                :min="1"
                :max="LENGTH_MAX_MM"
                :step="STEP_MM"
                :ai-value="suggestionByFinger.get(row.finger)?.lengthMm ?? null"
                :disabled="busyAny || !editable"
              />
            </div>
            <p v-if="rowErrorText(index)" class="warn">{{ rowErrorText(index) }}</p>
          </div>
          <div class="row">
            <button
              type="button"
              class="chip primary"
              :disabled="busyAny || !measureValid || !editable"
              @click="saveMeasurement"
            >
              保存测量（{{ SOURCE === 'KIT' ? '自测套件' : SOURCE }}）
            </button>
            <button
              v-if="savedSizes"
              type="button"
              class="chip"
              :disabled="busyAny"
              @click="loadRows(profile.sizes)"
            >
              载入已保存测量
            </button>
          </div>
          <p v-if="!measureValid" class="hint">
            还有 {{ rowErrors.filter((error) => error.width || error.length).length }} 指的数值不合法，改好才能保存。
          </p>
        </section>

        <section class="card">
          <h2>提交复核</h2>
          <p v-if="missingForSubmit.length" class="hint">
            还缺：{{ missingForSubmit.join('、') }}
          </p>
          <p v-else class="hint">照片与十指测量已齐备，提交后由门店复核。</p>
          <button
            type="button"
            class="chip primary"
            :disabled="busyAny || missingForSubmit.length > 0 || !editable"
            @click="doSubmit"
          >
            提交复核
          </button>
        </section>

        <section v-if="profile.candidateVersionId" class="card">
          <h2>确认档案版本</h2>
          <template v-if="version">
            <p class="hint">
              快照哈希 {{ version.snapshotHash.slice(0, 12) }}… · 照片 {{ version.snapshot.photoIds.length }} 张 ·
              来源 {{ version.snapshot.source }}
            </p>
            <ul class="snapshot">
              <li v-for="size in version.snapshot.sizes" :key="size.finger">
                {{ FINGERS.find((def) => def.finger === size.finger)?.label }}
                {{ formatMillimeters(size.widthMm) }} × {{ formatMillimeters(size.lengthMm) }} mm
              </li>
            </ul>
          </template>
          <p v-else class="hint">正在读取待确认版本…</p>
          <button
            type="button"
            class="chip primary"
            :disabled="busyAny || !version || version.confirmed"
            @click="doConfirm"
          >
            {{ version?.confirmed ? '已确认' : '确认并生成下单用档案' }}
          </button>
        </section>

        <section v-else-if="profile.confirmedVersionId" class="card">
          <h2>档案已确认</h2>
          <p class="hint">
            确认版本 {{ profile.confirmedVersionId }}；订单与支付在原生页完成。
          </p>
          <button v-if="bridge" type="button" class="chip primary" @click="goOrder">去下单</button>
          <p v-else class="hint">当前不在小程序内，请回到小程序完成下单。</p>
        </section>
      </template>
    </template>
  </div>
</template>
<style scoped>
.page {
  box-sizing: border-box;
  min-height: 100vh;
  padding: 16px;
  color: #e8e8e8;
  background: #14161a;
  font-family: system-ui, sans-serif;
}
h1 {
  margin: 0 0 4px;
  font-size: 18px;
}
h2 {
  margin: 0;
  font-size: 15px;
}
.hint {
  margin: 0 0 8px;
  color: #9aa0a6;
  font-size: 12px;
}
.notice {
  margin: 0 0 8px;
  color: #7fd4a8;
  font-size: 13px;
}
.failed {
  margin: 0 0 8px;
  color: #ffb4a2;
  font-size: 13px;
}
.warn {
  margin: 0 0 8px;
  color: #ffd479;
  font-size: 12px;
}
/* 拍摄要点：先讲清再拍，比事后提示"偏模糊"省钱省时间 */
.tips {
  margin: 0 0 8px;
  padding-left: 18px;
  color: #c8ccd2;
  font-size: 12px;
  line-height: 1.7;
}
/* 上传进度条（fetch 没有上传进度事件，业务层走 XHR；见 api/handProfile.upload） */
.progress {
  height: 4px;
  margin: 0 0 8px;
  overflow: hidden;
  background: rgb(255 255 255 / 10%);
  border-radius: 999px;
}
.progress-bar {
  display: block;
  height: 100%;
  background: #d7c4a3;
  transition: width 0.15s linear;
}
.card {
  margin-bottom: 12px;
  padding: 12px;
  background: rgb(255 255 255 / 6%);
  border: 1px solid rgb(255 255 255 / 10%);
  border-radius: 12px;
}
.row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-bottom: 8px;
}
.tag {
  padding: 2px 8px;
  color: #d7c4a3;
  font-size: 12px;
  background: rgb(215 196 163 / 12%);
  border-radius: 999px;
}
.photo {
  padding-bottom: 8px;
  border-bottom: 1px solid rgb(255 255 255 / 8%);
}
.photo:last-of-type {
  border-bottom: none;
}
.photo-head {
  display: flex;
  gap: 8px;
  align-items: baseline;
  margin-bottom: 6px;
}
.preview {
  display: block;
  max-width: 100%;
  max-height: 220px;
  margin-bottom: 6px;
  border-radius: 8px;
}
/* 十指表：折叠行 + 展开的刻度尺。概览只给读数，精度交给尺子 */
.finger-row {
  border-bottom: 1px solid rgb(255 255 255 / 6%);
}
.finger-head {
  display: flex;
  gap: 8px;
  align-items: center;
  width: 100%;
  padding: 8px 2px;
  color: inherit;
  font: inherit;
  text-align: left;
  background: none;
  border: none;
  cursor: pointer;
}
.finger-head:hover {
  background: rgb(255 255 255 / 4%);
}
.finger-head.invalid .pair {
  color: #ff8a80;
}
.finger {
  width: 64px;
  font-size: 13px;
}
.pair {
  display: flex;
  gap: 12px;
  font-variant-numeric: tabular-nums;
}
.pair-item {
  color: #e8e8e8;
  font-size: 14px;
}
.pair-item i {
  margin-right: 3px;
  color: #9aa0a6;
  font-size: 11px;
  font-style: normal;
}
.pair-item em {
  margin-left: 2px;
  color: #9aa0a6;
  font-size: 10px;
  font-style: normal;
}
.ai-tag {
  padding: 1px 6px;
  color: #9fe6c4;
  font-size: 10px;
  border: 1px solid rgb(127 212 168 / 40%);
  border-radius: 999px;
}
.chev {
  margin-left: auto;
  color: #9aa0a6;
  font-size: 12px;
}
.finger-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 0 0 10px;
}
/* 建议表里的逐指采纳 */
.adopt {
  padding: 3px 10px;
  color: #9fe6c4;
  font-size: 12px;
  background: none;
  border: 1px solid rgb(127 212 168 / 40%);
  border-radius: 999px;
  cursor: pointer;
}
.adopt:hover:not(:disabled) {
  background: rgb(127 212 168 / 12%);
}
.adopt:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
.chip {
  padding: 6px 14px;
  color: #e8e8e8;
  font-size: 13px;
  background: rgb(255 255 255 / 8%);
  border: 1px solid rgb(255 255 255 / 14%);
  border-radius: 999px;
  cursor: pointer;
}
.chip:hover:not(:disabled) {
  background: rgb(255 255 255 / 16%);
}
.chip.primary {
  color: #14161a;
  background: #d7c4a3;
  border-color: #d7c4a3;
}
.chip:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.file {
  display: inline-flex;
  align-items: center;
}
.file input {
  display: none;
}
.snapshot {
  margin: 0 0 8px;
  padding-left: 18px;
  color: #cfcfcf;
  font-size: 12px;
}
.field-label {
  color: #9aa0a6;
  font-size: 12px;
}
.select {
  padding: 4px 8px;
  color: #e8e8e8;
  font-size: 13px;
  background: rgb(255 255 255 / 8%);
  border: 1px solid rgb(255 255 255 / 14%);
  border-radius: 6px;
}
.suggest {
  width: 100%;
  margin: 8px 0;
  font-size: 13px;
  border-collapse: collapse;
}
.suggest th,
.suggest td {
  padding: 6px 8px;
  text-align: left;
  border-bottom: 1px solid rgb(255 255 255 / 8%);
}
.suggest th {
  color: #9aa0a6;
  font-weight: 400;
  font-size: 12px;
}
.suggest tr.caution td {
  color: #ffd479;
}
</style>