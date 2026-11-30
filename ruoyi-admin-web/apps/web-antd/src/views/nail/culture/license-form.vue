<script setup lang="ts">
import type { FormInstance } from 'ant-design-vue';
import type { CultureIp, CultureLicenseTerms } from '#/api/nail/culture';
import { reactive, ref } from 'vue';
import { Alert, Checkbox, DatePicker, Form, Input, InputNumber, Modal, Select, Textarea, message } from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { runIdempotent } from '../_shared/request-ids';
import { channelOptions } from './options';

const props = defineProps<{ ip: CultureIp }>();
const emit = defineEmits<{ saved: [] }>();
const open = defineModel<boolean>('open', { required: true });
const form = ref<FormInstance>();
const saving = ref(false);
const regionText = ref('CN');
function defaults(): CultureLicenseTerms {
  return {
    contractReference: '', evidenceSha256: '', validFrom: '', validUntil: '',
    allowSale: false, allowAiAdaptation: false, allowTraining: false, allowCrossBorder: false,
    attributionRule: '', royaltyBasisPoints: 0, regions: ['CN'], channels: [],
  };
}
const terms = reactive(defaults());

async function save() {
  if (saving.value) return;
  try { await form.value?.validate(); } catch { return; }
  const from = new Date(terms.validFrom);
  const until = new Date(terms.validUntil);
  if (!Number.isFinite(from.getTime()) || !Number.isFinite(until.getTime()) || until <= from) {
    message.warning('授权结束时间必须晚于开始时间'); return;
  }
  const regions = [...new Set(regionText.value.trim().toUpperCase().split(/[\s,，]+/))].sort();
  if (regions.length > 100 || regions.some((value) => !/^[A-Z]{2}(-[A-Z0-9]{1,6})?$/.test(value))) {
    message.warning('请填写有效地域编码，例如 CN 或 CN-HN，多个编码用逗号分隔'); return;
  }
  if (!Number.isInteger(terms.royaltyBasisPoints) || terms.royaltyBasisPoints < 0 || terms.royaltyBasisPoints > 10_000) {
    message.warning('分成基点必须是 0 到 10000 的整数'); return;
  }
  saving.value = true;
  try {
    const payload: CultureLicenseTerms = {
      ...terms, contractReference: terms.contractReference.trim(), attributionRule: terms.attributionRule.trim(),
      evidenceSha256: terms.evidenceSha256.trim().toLowerCase(), validFrom: from.toISOString(), validUntil: until.toISOString(),
      regions, channels: [...terms.channels].sort(),
    };
    await runIdempotent(`culture:license:${props.ip.id}:${JSON.stringify(payload)}`, (id) => cultureApi.registerLicense(props.ip.id, payload, id));
    message.success('已追加授权版本');
    open.value = false;
    Object.assign(terms, defaults()); regionText.value = 'CN';
    emit('saved');
  } catch { /* Keep form and idempotency key on a failed response. */ }
  finally { saving.value = false; }
}
</script>

<template>
  <Modal v-model:open="open" :title="`为 ${ip.name} 追加授权版本`" :width="760" :confirm-loading="saving" :mask-closable="false" :closable="!saving" :cancel-button-props="{ disabled: saving }" @ok="save">
    <Alert class="my-4" type="info" show-icon message="发布后条款不可修改。续签或变更请追加版本；撤销会阻止后续使用。" />
    <Form ref="form" :model="terms" layout="vertical" :disabled="saving">
      <Form.Item name="contractReference" label="合同编号 / 档案引用" :rules="[{ required: true, whitespace: true, message: '请填写合同引用' }]">
        <Input v-model:value="terms.contractReference" :maxlength="160" />
      </Form.Item>
      <Form.Item name="evidenceSha256" label="授权文件 SHA-256" extra="填写归档原件的 64 位摘要，用于核验条款来源。" :rules="[{ required: true, pattern: /^[a-fA-F0-9]{64}$/, message: '请填写完整的 64 位十六进制摘要' }]">
        <Input v-model:value="terms.evidenceSha256" :maxlength="64" />
      </Form.Item>
      <div class="grid grid-cols-1 gap-x-4 sm:grid-cols-2">
        <Form.Item name="validFrom" label="开始时间（本地时间）" :rules="[{ required: true, message: '请选择开始时间' }]">
          <DatePicker v-model:value="terms.validFrom" show-time value-format="YYYY-MM-DDTHH:mm:ssZ" class="w-full" />
        </Form.Item>
        <Form.Item name="validUntil" label="结束时间（到点即失效）" :rules="[{ required: true, message: '请选择结束时间' }]">
          <DatePicker v-model:value="terms.validUntil" show-time value-format="YYYY-MM-DDTHH:mm:ssZ" class="w-full" />
        </Form.Item>
      </div>
      <Form.Item label="授权地域" required extra="CN 涵盖中国境内子区域；CN-HN 仅限湖南。">
        <Input v-model:value="regionText" placeholder="CN 或 CN-HN" :maxlength="3300" />
      </Form.Item>
      <Form.Item name="channels" label="授权渠道" :rules="[{ required: true, type: 'array', min: 1, message: '至少选择一个渠道' }]">
        <Select v-model:value="terms.channels" mode="multiple" :options="channelOptions" />
      </Form.Item>
      <Form.Item label="允许用途" extra="请按合同分别勾选。未勾选的用途一律禁止。">
        <div class="flex flex-wrap gap-3">
          <Checkbox v-model:checked="terms.allowSale">销售</Checkbox>
          <Checkbox v-model:checked="terms.allowAiAdaptation">AI 改编</Checkbox>
          <Checkbox v-model:checked="terms.allowTraining">模型训练</Checkbox>
          <Checkbox v-model:checked="terms.allowCrossBorder">跨境授权</Checkbox>
        </div>
      </Form.Item>
      <Form.Item name="attributionRule" label="署名规则" :rules="[{ required: true, whitespace: true, message: '请填写合同约定的署名规则' }]">
        <Textarea v-model:value="terms.attributionRule" :maxlength="1000" :rows="3" />
      </Form.Item>
      <Form.Item name="royaltyBasisPoints" label="分成基点" extra="100 基点 = 1%；500 基点 = 5%。" :rules="[{ required: true, message: '请填写分成基点' }]">
        <InputNumber v-model:value="terms.royaltyBasisPoints" :min="0" :max="10000" :precision="0" />
      </Form.Item>
    </Form>
  </Modal>
</template>
