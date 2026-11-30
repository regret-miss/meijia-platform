<script setup lang="ts">
import type { ConsumerMergeRequest, MergeRejection } from '#/api/nail/consumer-merge';
import { ref, watch } from 'vue';
import { Alert, Descriptions, Modal, Select, message } from 'ant-design-vue';
import { consumerMergeApi } from '#/api/nail/consumer-merge';
import { runIdempotent } from '../_shared/request-ids';
import { rejectionOptions } from './options';

const props = defineProps<{ request?: ConsumerMergeRequest }>();
const open = defineModel<boolean>('open', { required: true });
const emit = defineEmits<{ saved: [] }>();
const reason = ref<MergeRejection>();
const saving = ref(false);
watch(open, value => { if (value) reason.value = undefined; });

async function save() {
  if (saving.value || !props.request) return;
  const selectedReason = reason.value;
  if (!selectedReason) { message.warning('请选择驳回原因'); return; }
  saving.value = true;
  const { id, version } = props.request;
  try {
    await runIdempotent(`consumer-merge:reject:${id}:${version}:${selectedReason}`, requestId => consumerMergeApi.reject(id, version, selectedReason, requestId));
    message.success('申请已驳回'); open.value = false; emit('saved');
  } catch { /* Preserve the selection and request ID after a failed response. */ }
  finally { saving.value = false; }
}
</script>

<template>
  <Modal v-model:open="open" title="驳回身份合并申请" ok-text="确认驳回" :ok-button-props="{ danger: true }" :confirm-loading="saving" :mask-closable="false" :closable="!saving" :cancel-button-props="{ disabled: saving }" @ok="save">
    <Alert type="warning" show-icon message="驳回后本次申请关闭。用户需要重新验证两个身份才能再次申请。" class="my-4" />
    <Descriptions v-if="request" :column="1" size="small" class="mb-4">
      <Descriptions.Item label="申请 ID">{{ request.id }}</Descriptions.Item>
      <Descriptions.Item label="拟保留账号">{{ request.targetConsumerId }}</Descriptions.Item>
      <Descriptions.Item label="拟并入账号">{{ request.sourceConsumerId }}</Descriptions.Item>
    </Descriptions>
    <label class="mb-2 block" for="consumer-merge-rejection">驳回原因</label>
    <Select id="consumer-merge-rejection" v-model:value="reason" :options="rejectionOptions" :disabled="saving" placeholder="请选择原因" class="w-full" />
  </Modal>
</template>
