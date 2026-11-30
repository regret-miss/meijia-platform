<script setup lang="ts">
import type { CultureLicense, RevocationReason } from '#/api/nail/culture';
import { ref, watch } from 'vue';
import { Alert, Modal, Select, message } from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { runIdempotent } from '../_shared/request-ids';
import { reasonOptions } from './options';

const props = defineProps<{ license?: CultureLicense }>();
const open = defineModel<boolean>('open', { required: true });
const emit = defineEmits<{ saved: [license: CultureLicense] }>();
const reason = ref<RevocationReason>();
const saving = ref(false);
watch(open, (value) => { if (value) reason.value = undefined; });
async function save() {
  if (!props.license || saving.value) return;
  const selectedReason = reason.value;
  if (!selectedReason) { message.warning('请选择撤销原因'); return; }
  saving.value = true;
  try {
    const id = props.license.id;
    const result = await runIdempotent(`culture:revoke:${id}:${selectedReason}`, (requestId) => cultureApi.revoke(id, selectedReason, requestId));
    message.success('授权已撤销'); open.value = false; emit('saved', result);
  } catch { /* Shared API error handling retains the form for retry. */ }
  finally { saving.value = false; }
}
</script>

<template>
  <Modal v-model:open="open" title="撤销授权" ok-text="确认撤销" :ok-button-props="{ danger: true }" :confirm-loading="saving" :mask-closable="false" :closable="!saving" :cancel-button-props="{ disabled: saving }" @ok="save">
    <Alert class="my-4" type="warning" show-icon :message="`撤销 V${license?.version ?? ''} 后无法恢复；新使用将被阻止，历史使用证据保留。`" />
    <label class="mb-2 block" for="culture-revoke-reason">撤销原因</label>
    <Select id="culture-revoke-reason" v-model:value="reason" :options="reasonOptions" :disabled="saving" placeholder="请选择原因" class="w-full" />
  </Modal>
</template>
