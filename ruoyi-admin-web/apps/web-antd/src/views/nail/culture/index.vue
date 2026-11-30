<script setup lang="ts">
import type { TableColumnsType } from 'ant-design-vue';
import type { CultureIp, CultureLicense } from '#/api/nail/culture';
import { onMounted, ref } from 'vue';
import { Page } from '@vben/common-ui';
import { ReloadOutlined } from '@ant-design/icons-vue';
import { Alert, Button, Divider, Empty, FormItem as AFormItem, InputNumber, Table, Tabs, Tooltip } from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { useCursorList } from '../_shared/use-cursor-list';
import NailFilterBar from '../components/filter-bar.vue';
import HelpHint from '../components/help-hint.vue';
import NailPageHeader from '../components/page-header.vue';
import AssetPanel from './asset-panel.vue';
import ElementPanel from './element-panel.vue';
import IpForm from './ip-form.vue';
import LicenseDetails from './license-details.vue';
import LicensePanel from './license-panel.vue';
import LicenseTable from './license-table.vue';
import RevokeForm from './revoke-form.vue';
import UsagePanel from './usage-panel.vue';

const { rows, loading, failed, hasMore, reset, next } = useCursorList<CultureIp, string>(cultureApi.ips, '0', (ip) => ip.id);
const selectedIp = ref<CultureIp>();
const ipOpen = ref(false);
const selectedLicense = ref<CultureLicense>();
const detailOpen = ref(false);
const revokeOpen = ref(false);
const revision = ref(0);
const days = ref(30);
const warnings = ref<CultureLicense[]>([]);
const warningLoading = ref(false);
const warningFailed = ref(false);
const warningLoaded = ref(false);
const columns: TableColumnsType<CultureIp> = [
  { title: 'IP 名称', dataIndex: 'name', width: 180 },
  { title: '权利人', dataIndex: 'rightsHolder', width: 200 },
  { title: '文化说明', dataIndex: 'description', ellipsis: true },
  { title: '操作', key: 'actions', width: 130 },
];
function inspect(license: CultureLicense) { selectedLicense.value = license; detailOpen.value = true; }
function revoke(license: CultureLicense) { selectedLicense.value = license; revokeOpen.value = true; }
async function loadWarnings() {
  if (warningLoading.value) return;
  warningLoading.value = true; warningFailed.value = false; warningLoaded.value = true;
  try { warnings.value = await cultureApi.expiring(days.value || 30); }
  catch { warnings.value = []; warningFailed.value = true; }
  finally { warningLoading.value = false; }
}
/** 筛选条重置：回到默认未来天数并重读预警列表。 */
function resetWarningFilters() { days.value = 30; void loadWarnings(); }
function revoked(license: CultureLicense) {
  selectedLicense.value = license; revision.value++;
  if (warningLoaded.value) void loadWarnings();
}
function tabChanged(key: number | string) { if (key === 'expiring' && !warningLoaded.value) void loadWarnings(); }
onMounted(reset);
</script>

<template>
  <Page :auto-content-height="true">
    <div class="nail-list-page">
      <NailPageHeader title="文化 IP 与授权" description="登记权利来源，管理授权版本，追溯每次文化内容使用。">
        <template #actions>
          <Tooltip title="刷新">
            <Button :loading="loading" @click="reset"><template #icon><ReloadOutlined /></template></Button>
          </Tooltip>
          <Button v-access:code="['nail:culture:edit']" type="primary" @click="ipOpen = true">登记 IP</Button>
        </template>
      </NailPageHeader>
      <Tabs default-active-key="ips" @change="tabChanged">
        <Tabs.TabPane key="ips" tab="IP 与授权台账">
          <div class="nail-panel-stack">
            <Alert v-if="failed" type="error" show-icon message="IP 列表读取失败，请重试。" />
            <Table :columns="columns" :data-source="rows" :loading="loading" row-key="id" :pagination="false" :scroll="{ x: 760 }">
              <template #bodyCell="{ column, record }"><Button v-if="column.key === 'actions'" type="link" @click="selectedIp = record as CultureIp">查看授权</Button></template>
            </Table>
            <Button v-if="hasMore" :loading="loading" @click="next">{{ failed ? '重试加载' : '加载更多 IP' }}</Button>
            <Divider />
            <LicensePanel v-if="selectedIp" :key="selectedIp.id" :ip="selectedIp" :revision="revision" @inspect="inspect" @revoke="revoke" />
            <Empty v-else description="选择一个 IP 查看授权版本" />
          </div>
        </Tabs.TabPane>
        <Tabs.TabPane key="elements" tab="非遗元素">
          <div v-access:code="['nail:culture:list']"><ElementPanel :ip="selectedIp" /></div>
        </Tabs.TabPane>
        <Tabs.TabPane key="assets" tab="素材库">
          <div v-access:code="['nail:culture:list']"><AssetPanel :ip="selectedIp" /></div>
        </Tabs.TabPane>
        <Tabs.TabPane key="expiring" tab="到期预警">
          <div class="nail-panel-stack">
            <NailFilterBar :model="{ days }" @search="loadWarnings" @reset="resetWarningFilters">
              <AFormItem>
                <template #label>
                  未来天数
                  <HelpHint text="按到期时间展示最近 100 条未撤销授权。" />
                </template>
                <InputNumber v-model:value="days" :min="1" :max="90" :precision="0" :disabled="warningLoading" />
              </AFormItem>
            </NailFilterBar>
            <Alert v-if="warningFailed" type="error" show-icon message="到期预警读取失败，请重试。" />
            <LicenseTable :rows="warnings" :loading="warningLoading" @inspect="inspect" @revoke="revoke" />
          </div>
        </Tabs.TabPane>
        <Tabs.TabPane key="usage" tab="使用记录"><div v-access:code="['nail:culture:usage']"><UsagePanel /></div></Tabs.TabPane>
      </Tabs>
    </div>
    <IpForm v-model:open="ipOpen" @saved="reset" />
    <LicenseDetails v-model:open="detailOpen" :license="selectedLicense" />
    <RevokeForm v-model:open="revokeOpen" :license="selectedLicense" @saved="revoked" />
  </Page>
</template>