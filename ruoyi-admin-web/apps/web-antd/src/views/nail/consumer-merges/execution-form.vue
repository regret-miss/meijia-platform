<script setup lang="ts">
import type { ConsumerMergeAssessment, ConsumerMergeRequest, MergeRollbackReason } from '#/api/nail/consumer-merge';
import { ref, watch } from 'vue';
import { Alert, Checkbox, Descriptions, Modal, Select, message } from 'ant-design-vue';
import { consumerMergeApi } from '#/api/nail/consumer-merge';
import { runIdempotent } from '../_shared/request-ids';

const props = defineProps<{ request: ConsumerMergeRequest; assessment?: ConsumerMergeAssessment; mode: 'execute' | 'rollback' }>();
const open = defineModel<boolean>('open', { required: true });
const emit = defineEmits<{ saved: []; failed: [] }>();
const confirmed = ref(false);
const saving = ref(false);
const failed = ref(false);
const reason = ref<MergeRollbackReason>();
watch(open, value => { if (value) { confirmed.value = false; reason.value = undefined; failed.value = false; } });
const reasons = [{ value: 'INCORRECT_MATCH', label: '账号匹配有误' }, { value: 'USER_DISPUTE', label: '用户对合并提出异议' }];

async function save() {
  if (saving.value) return;
  if (!confirmed.value) { message.warning('请先核对账号并确认处理影响'); return; }
  const { id, version } = props.request;
  if (props.mode === 'rollback' && !reason.value) { message.warning('请选择回滚原因'); return; }
  const assessment = props.assessment;
  if (props.mode === 'execute' && (!assessment?.eligible || assessment.requestId !== id || assessment.requestVersion !== version)) {
    message.warning('请重新检查当前合并条件'); return;
  }
  saving.value = true; failed.value = false;
  try {
    if (props.mode === 'execute' && assessment) {
      await runIdempotent(`consumer-merge:execute:${id}:${version}:${assessment.digest}`, key => consumerMergeApi.execute(id, version, assessment.digest, key));
    } else if (reason.value) {
      const selected = reason.value;
      await runIdempotent(`consumer-merge:rollback:${id}:${version}:${selected}`, key => consumerMergeApi.rollback(id, version, selected, key));
    }
    message.success(props.mode === 'execute' ? '账号已合并，请用户重新登录' : '合并已回滚，请用户重新登录');
    open.value = false; emit('saved');
  } catch { failed.value = true; emit('failed'); }
  finally { saving.value = false; }
}
</script>

<template>
  <Modal v-model:open="open" :title="mode === 'execute' ? '执行身份合并' : '回滚身份合并'"
    :ok-text="mode === 'execute' ? '确认执行' : '确认回滚'" :confirm-loading="saving"
    :mask-closable="false" :closable="!saving" :keyboard="!saving" :cancel-button-props="{ disabled: saving }" @ok="save">
    <Alert class="my-4" type="warning" show-icon :message="mode === 'execute'
      ? '登录身份、地址和门店关系将并入保留账号，双方需要重新登录。合并后的新活动可能阻止自动回滚。'
      : '仅在账号与迁移数据没有后续变化时可自动回滚；存在变化则需要人工处理。回滚后双方需要重新登录。'" />
    <Descriptions :column="1" size="small" class="mb-4">
      <Descriptions.Item label="保留账号">{{ request.targetConsumerId }}</Descriptions.Item>
      <Descriptions.Item label="并入账号">{{ request.sourceConsumerId }}</Descriptions.Item>
    </Descriptions>
    <template v-if="mode === 'rollback'">
      <label for="merge-rollback-reason" class="mb-2 block">回滚原因</label>
      <Select id="merge-rollback-reason" v-model:value="reason" :options="reasons" :disabled="saving" placeholder="请选择原因" class="mb-4 w-full" />
    </template>
    <Checkbox v-model:checked="confirmed" :disabled="saving">已核对双方账号及用户请求，并确认上述影响</Checkbox>
    <Alert v-if="failed" class="mt-4" type="error" show-icon message="操作未完成。请查看错误提示；若数据已变化，请关闭窗口、刷新工单并重新检查。" />
  </Modal>
</template>
