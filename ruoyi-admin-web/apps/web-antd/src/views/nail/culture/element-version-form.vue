<script setup lang="ts">
import type { FormInstance } from 'ant-design-vue';
import type {
  CultureAsset,
  CultureChannel,
  CultureElement,
  CultureLicense,
  CultureRevisionInput,
  CultureStoryInput,
} from '#/api/nail/culture';
import { computed, reactive, ref, watch } from 'vue';
import { Alert, Form, Input, Modal, Select, Textarea, message } from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { statusLabel } from '../_shared/format';
import { runIdempotent } from '../_shared/request-ids';
import { channelOptions } from './options';

interface VersionForm {
  name: string;
  description: string;
  craftNotes: string;
  licenseId?: string;
  assetId?: string;
  evidenceAssetId?: string;
  region: string;
  channel?: CultureChannel;
  story: CultureStoryInput;
}

const props = defineProps<{ element: CultureElement }>();
const emit = defineEmits<{ saved: [] }>();
const open = defineModel<boolean>('open', { required: true });
const form = ref<FormInstance>();
const saving = ref(false);
const optionsLoading = ref(false);
const optionsFailed = ref(false);
const licenses = ref<CultureLicense[]>([]);
const assets = ref<CultureAsset[]>([]);

function defaults(): VersionForm {
  return {
    name: '',
    description: '',
    craftNotes: '',
    licenseId: undefined,
    assetId: undefined,
    evidenceAssetId: undefined,
    region: 'CN',
    channel: undefined,
    story: { attribution: '', body: '', sourceReference: '', title: '' },
  };
}
const input = reactive<VersionForm>(defaults());

const region = computed({
  get: () => input.region,
  set: (value: string) => {
    input.region = value.trim().toUpperCase();
  },
});
const selectedLicense = computed(() =>
  licenses.value.find((row) => row.id === input.licenseId),
);
const licenseOptions = computed(() =>
  licenses.value.map((row) => ({
    value: row.id,
    label: `V${row.version} · ${row.terms.contractReference} · ${row.status === 'ACTIVE' ? '生效中' : '已撤销'}`,
  })),
);
const imageOptions = computed(() =>
  assets.value
    .filter((row) => row.kind === 'IMAGE')
    .map((row) => ({
      value: row.id,
      label: `${row.mimeType} · ${statusLabel(row.status)} · ${row.id}`,
    })),
);
const evidenceOptions = computed(() => {
  const sha256 = selectedLicense.value?.terms.evidenceSha256;
  if (!sha256) return [];
  return assets.value
    .filter((row) => row.kind === 'LICENSE_FILE' && row.sha256 === sha256)
    .map((row) => ({
      value: row.id,
      label: `${row.mimeType} · ${statusLabel(row.status)} · ${row.id}`,
    }));
});
const evidenceHint = computed(() => {
  const license = selectedLicense.value;
  if (!license || evidenceOptions.value.length > 0) return '';
  return `所选授权版本（V${license.version}）的授权证据文件尚未上传：请先在「素材库」上传与该版本条款 SHA-256 一致的 PDF 原件。`;
});

async function loadOptions() {
  if (optionsLoading.value) return;
  optionsLoading.value = true;
  optionsFailed.value = false;
  try {
    const [licenseRows, assetRows] = await Promise.all([
      cultureApi.licenses(props.element.ipId),
      cultureApi.assets(props.element.ipId),
    ]);
    licenses.value = licenseRows;
    assets.value = assetRows;
  } catch {
    licenses.value = [];
    assets.value = [];
    optionsFailed.value = true;
  } finally {
    optionsLoading.value = false;
  }
}

async function save() {
  if (saving.value) return;
  try {
    await form.value?.validate();
  } catch {
    return;
  }
  const licenseId = input.licenseId;
  const assetId = input.assetId;
  const evidenceAssetId = input.evidenceAssetId;
  const channel = input.channel;
  if (!licenseId || !assetId || !evidenceAssetId || !channel || !selectedLicense.value) {
    message.warning('请选择授权版本、图片素材与授权证据文件');
    return;
  }
  const payload: CultureRevisionInput = {
    name: input.name.trim(),
    description: input.description.trim(),
    craftNotes: input.craftNotes.trim(),
    licenseId,
    assetId,
    evidenceAssetId,
    region: region.value,
    channel,
    story: {
      title: input.story.title.trim(),
      body: input.story.body.trim(),
      sourceReference: input.story.sourceReference.trim(),
      attribution: input.story.attribution.trim(),
    },
  };
  saving.value = true;
  try {
    await runIdempotent(
      `culture:element-version:${props.element.id}:${JSON.stringify(payload)}`,
      (requestId) => cultureApi.createVersion(props.element.id, payload, requestId),
    );
    message.success('新版本已创建为草稿，请提交审核');
    open.value = false;
    emit('saved');
  } catch {
    /* 统一请求层已提示服务端错误，保留表单内容以便重试。 */
  } finally {
    saving.value = false;
  }
}

watch(open, (value) => {
  if (!value) return;
  Object.assign(input, defaults());
  void form.value?.clearValidate();
  void loadOptions();
});
watch(
  () => input.licenseId,
  () => {
    input.evidenceAssetId = undefined;
  },
);
</script>

<template>
  <Modal
    v-model:open="open"
    :title="`为元素 ${element.code} 新增版本`"
    :width="900"
    :confirm-loading="saving"
    :mask-closable="false"
    :closable="!saving"
    :cancel-button-props="{ disabled: saving }"
    @ok="save"
  >
    <Alert
      class="my-4"
      type="info"
      show-icon
      message="新版本以草稿创建，提交审核并由他人审核通过后才会发布。"
    />
    <Alert
      v-if="optionsFailed"
      class="mb-4"
      type="error"
      show-icon
      message="授权与素材读取失败，请重试。"
    />
    <Form ref="form" :model="input" layout="vertical" :disabled="saving">
      <Form.Item
        name="name"
        label="版本名称"
        :rules="[{ required: true, whitespace: true, message: '请填写版本名称' }]"
      >
        <Input v-model:value="input.name" :maxlength="120" show-count />
      </Form.Item>
      <Form.Item
        name="description"
        label="版本说明"
        :rules="[{ required: true, whitespace: true, message: '请填写版本说明' }]"
      >
        <Textarea v-model:value="input.description" :maxlength="2000" :rows="3" show-count />
      </Form.Item>
      <Form.Item
        name="craftNotes"
        label="工艺说明"
        :rules="[{ required: true, whitespace: true, message: '请填写工艺说明' }]"
      >
        <Textarea v-model:value="input.craftNotes" :maxlength="2000" :rows="3" show-count />
      </Form.Item>
      <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
        <Form.Item
          name="licenseId"
          label="授权版本"
          :rules="[{ required: true, message: '请选择授权版本' }]"
        >
          <Select
            v-model:value="input.licenseId"
            :options="licenseOptions"
            :loading="optionsLoading"
            :disabled="saving"
            placeholder="选择本 IP 的授权版本"
          />
        </Form.Item>
        <Form.Item
          name="region"
          label="地域编码"
          extra="形如 CN 或 CN-HN，仅大写字母与数字。"
          :rules="[
            {
              required: true,
              whitespace: true,
              pattern: /^[A-Z]{2}(-[A-Z0-9]{1,6})?$/,
              message: '地域编码需形如 CN 或 CN-HN',
            },
          ]"
        >
          <Input v-model:value="region" :maxlength="9" placeholder="CN" />
        </Form.Item>
        <Form.Item
          name="assetId"
          label="图片素材"
          extra="必须选择本 IP 下的 IMAGE 素材，发布时需已审核通过。"
          :rules="[{ required: true, message: '请选择图片素材' }]"
        >
          <Select
            v-model:value="input.assetId"
            :options="imageOptions"
            :loading="optionsLoading"
            :disabled="saving"
            :not-found-content="optionsLoading ? undefined : '该 IP 暂无图片素材，请先在素材库上传'"
            placeholder="选择 IMAGE 素材"
          />
        </Form.Item>
        <Form.Item
          name="evidenceAssetId"
          label="授权证据文件"
          extra="必须与所选授权版本的条款摘要 SHA-256 一致，且为本 IP 的 LICENSE_FILE 素材。"
          :rules="[{ required: true, message: '请选择授权证据文件' }]"
        >
          <Select
            v-model:value="input.evidenceAssetId"
            :options="evidenceOptions"
            :loading="optionsLoading"
            :disabled="saving || !selectedLicense"
            :not-found-content="optionsLoading ? undefined : '暂无可用的授权证据文件'"
            placeholder="选择 LICENSE_FILE 素材"
          />
        </Form.Item>
      </div>
      <Alert
        v-if="evidenceHint"
        class="mb-4"
        type="warning"
        show-icon
        :message="evidenceHint"
      />
      <Form.Item
        name="channel"
        label="投放渠道"
        :rules="[{ required: true, message: '请选择投放渠道' }]"
      >
        <Select
          v-model:value="input.channel"
          :options="channelOptions"
          :disabled="saving"
          placeholder="请选择渠道"
        />
      </Form.Item>
      <p class="mb-2 font-semibold">故事卡</p>
      <Form.Item
        name="['story', 'title']"
        label="故事标题"
        :rules="[{ required: true, whitespace: true, message: '请填写故事标题' }]"
      >
        <Input v-model:value="input.story.title" :maxlength="120" />
      </Form.Item>
      <Form.Item
        name="['story', 'body']"
        label="故事正文"
        :rules="[{ required: true, whitespace: true, message: '请填写故事正文' }]"
      >
        <Textarea v-model:value="input.story.body" :maxlength="10000" :rows="5" show-count />
      </Form.Item>
      <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
        <Form.Item
          name="['story', 'sourceReference']"
          label="资料来源"
          :rules="[{ required: true, whitespace: true, message: '请填写资料来源' }]"
        >
          <Input v-model:value="input.story.sourceReference" :maxlength="1000" />
        </Form.Item>
        <Form.Item
          name="['story', 'attribution']"
          label="署名方式"
          :rules="[{ required: true, whitespace: true, message: '请填写署名方式' }]"
        >
          <Input v-model:value="input.story.attribution" :maxlength="1000" />
        </Form.Item>
      </div>
    </Form>
  </Modal>
</template>