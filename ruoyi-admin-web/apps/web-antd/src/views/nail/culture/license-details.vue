<script setup lang="ts">
import type { CultureLicense } from '#/api/nail/culture';
import { Descriptions, Drawer, Tag } from 'ant-design-vue';
import { channelLabels, formatCultureTime } from './options';

defineProps<{ license?: CultureLicense }>();
const open = defineModel<boolean>('open', { required: true });
</script>

<template>
  <Drawer v-model:open="open" title="授权条款与证据" :width="640">
    <Descriptions v-if="license" bordered :column="1" size="small">
      <Descriptions.Item label="授权 ID">{{ license.id }}</Descriptions.Item>
      <Descriptions.Item label="版本">V{{ license.version }}</Descriptions.Item>
      <Descriptions.Item label="登记状态"><Tag :color="license.status === 'ACTIVE' ? 'blue' : 'red'">{{ license.status === 'ACTIVE' ? '未撤销（使用时仍校验期限）' : '已撤销' }}</Tag></Descriptions.Item>
      <Descriptions.Item label="合同引用">{{ license.terms.contractReference }}</Descriptions.Item>
      <Descriptions.Item label="生效 / 失效">{{ formatCultureTime(license.terms.validFrom) }} — {{ formatCultureTime(license.terms.validUntil) }}</Descriptions.Item>
      <Descriptions.Item label="地域">{{ license.terms.regions.join('、') }}</Descriptions.Item>
      <Descriptions.Item label="渠道">{{ license.terms.channels.map(value => channelLabels[value]).join('、') }}</Descriptions.Item>
      <Descriptions.Item label="销售">{{ license.terms.allowSale ? '允许' : '禁止' }}</Descriptions.Item>
      <Descriptions.Item label="AI 改编">{{ license.terms.allowAiAdaptation ? '允许' : '禁止' }}</Descriptions.Item>
      <Descriptions.Item label="模型训练">{{ license.terms.allowTraining ? '允许' : '禁止' }}</Descriptions.Item>
      <Descriptions.Item label="跨境授权">{{ license.terms.allowCrossBorder ? '允许' : '禁止' }}</Descriptions.Item>
      <Descriptions.Item label="署名规则"><span class="whitespace-pre-wrap">{{ license.terms.attributionRule }}</span></Descriptions.Item>
      <Descriptions.Item label="分成">{{ (license.terms.royaltyBasisPoints / 100).toFixed(2) }}%</Descriptions.Item>
      <Descriptions.Item label="授权文件摘要"><code class="break-all">{{ license.terms.evidenceSha256 }}</code></Descriptions.Item>
      <Descriptions.Item label="条款摘要"><code class="break-all">{{ license.termsHash }}</code></Descriptions.Item>
    </Descriptions>
  </Drawer>
</template>
