<script setup lang="ts">
import { ref } from 'vue';

import { Page } from '@vben/common-ui';

import { Tabs } from 'ant-design-vue';

import NailPageHeader from '../components/page-header.vue';
import EvalPanel from './eval-panel.vue';
import FeedbackPanel from './feedback-panel.vue';
import ModePanel from './mode-panel.vue';
import PrivacyPanel from './privacy-panel.vue';
import QualityPanel from './quality-panel.vue';

/**
 * 记录人工修正会让租户累计质量失败次数，可能自动降级为规则模式。
 * 因此修正成功后递增版本号，驱动模式面板重新读取当前状态。
 */
const modeRevision = ref(0);

function onFeedbackRecorded() {
  modeRevision.value += 1;
}
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader
        title="接待治理"
        description="接待运行质量、人工修正、回归评测、模式降级与隐私留存的统一治理入口。"
      />
      <Tabs default-active-key="quality">
        <Tabs.TabPane key="quality" tab="运行质量">
          <QualityPanel />
        </Tabs.TabPane>
        <Tabs.TabPane key="feedback" tab="人工修正">
          <FeedbackPanel @recorded="onFeedbackRecorded" />
        </Tabs.TabPane>
        <Tabs.TabPane key="eval" tab="回归评测">
          <EvalPanel />
        </Tabs.TabPane>
        <Tabs.TabPane key="mode" tab="接待模式">
          <ModePanel :revision="modeRevision" />
        </Tabs.TabPane>
        <Tabs.TabPane key="privacy" tab="隐私与留存">
          <PrivacyPanel />
        </Tabs.TabPane>
      </Tabs>
    </div>
  </Page>
</template>