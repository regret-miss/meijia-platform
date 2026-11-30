<script setup lang="ts">
import type { ConsumerMergeAssessment, MergeBlocker } from '#/api/nail/consumer-merge';
import { onBeforeUnmount, ref, watch } from 'vue';
import { Alert, Button, Descriptions } from 'ant-design-vue';
import { consumerMergeApi } from '#/api/nail/consumer-merge';

const props = defineProps<{ requestId: string }>();
const emit = defineEmits<{ assessed: [value: ConsumerMergeAssessment | undefined] }>();
const result = ref<ConsumerMergeAssessment>();
const loading = ref(false);
const failed = ref(false);
let generation = 0;
const blockerLabels: Record<MergeBlocker, string> = {
  REQUEST_NOT_PENDING: '申请已结束，请查看最新处理状态。',
  VERIFICATION_EXPIRED: '双身份验证已过期，需要用户重新验证并提交申请。',
  ACCOUNT_UNAVAILABLE: '至少一个账号当前不可用，请先核实账号状态。',
  SESSION_GENERATION_CHANGED: '账号验证状态已变化，需要用户重新验证。',
  VERIFIED_IDENTITY_CHANGED: '登录身份归属已变化，需要重新核实双方身份。',
  PRIVACY_REQUEST_UNRESOLVED: '账号存在未完成的数据导出或删除申请，请先处理该申请。',
  ADDRESS_CAPACITY_EXCEEDED: '两个账号的有效地址合计超过 20 条，请用户先整理地址。',
  BUSINESS_DATA_REVIEW_REQUIRED: '账号存在需要单独核查归属的业务数据，请先完成业务处理。',
};
watch(() => props.requestId, () => { generation++; result.value = undefined; emit('assessed', undefined); failed.value = false; loading.value = false; });
onBeforeUnmount(() => { generation++; });

async function check() {
  if (loading.value) return;
  const current = ++generation;
  loading.value = true; failed.value = false; result.value = undefined;
  emit('assessed', undefined);
  try {
    const value = await consumerMergeApi.assess(props.requestId);
    if (generation === current) { result.value = value; emit('assessed', value); }
  } catch { if (generation === current) failed.value = true; }
  finally { if (generation === current) loading.value = false; }
}
</script>

<template>
  <section class="mt-6" aria-labelledby="merge-assessment-title">
    <h3 id="merge-assessment-title" class="mb-2 font-medium">合并条件检查</h3>
    <p class="text-muted-foreground mb-3">核验身份是否仍有效、隐私申请是否已处理，以及合并后的地址数量。</p>
    <Button :loading="loading" @click="check">{{ result ? '重新检查' : '检查当前条件' }}</Button>
    <Alert v-if="failed" type="error" show-icon message="检查失败，请重试。" class="mt-3" />
    <template v-if="result">
      <Alert class="mt-3" :type="result.eligible ? 'success' : 'warning'" show-icon
        :message="result.eligible ? '本次检查未发现阻断项' : '存在待处理事项'" />
      <ul v-if="result.blockers.length" class="my-3 list-disc space-y-2 pl-5">
        <li v-for="blocker in result.blockers" :key="blocker">{{ blockerLabels[blocker] ?? '存在新的核验要求，请刷新后重试。' }}</li>
      </ul>
      <p v-if="result.domainBlockers?.includes('EXPERIENCE_OWNERSHIP_REVIEW')" class="my-3">存在 3D 体验或设计访问授权，需要人工核对归属，本次不会自动迁移。</p>
      <Descriptions :column="1" bordered size="small" class="mt-3">
        <Descriptions.Item label="拟保留账号">{{ result.target.identities }} 个登录身份 · {{ result.target.addresses }} 条地址 · {{ result.target.memberships }} 个门店关系</Descriptions.Item>
        <Descriptions.Item label="拟并入账号">{{ result.source.identities }} 个登录身份 · {{ result.source.addresses }} 条地址 · {{ result.source.memberships }} 个门店关系</Descriptions.Item>
      </Descriptions>
    </template>
  </section>
</template>
