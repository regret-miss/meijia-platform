<script setup lang="ts">
import type { Dayjs } from 'dayjs';

import type { DashboardOverview, DashboardTradeMetrics } from '#/api/nail';

import { computed, onMounted, ref } from 'vue';

import { Page } from '@vben/common-ui';

import {
  CalendarOutlined,
  CheckCircleOutlined,
  ClockCircleOutlined,
  ReloadOutlined,
  ShoppingOutlined,
  TeamOutlined,
} from '@ant-design/icons-vue';
import {
  Alert as AAlert,
  Button as AButton,
  Card as ACard,
  Empty as AEmpty,
  Progress as AProgress,
  RangePicker as ARangePicker,
  Skeleton as ASkeleton,
  Statistic as AStatistic,
  Tooltip as ATooltip,
} from 'ant-design-vue';
import dayjs from 'dayjs';

import { nailApi } from '#/api/nail';

import { formatCent, formatRate } from '../_shared/format';
import { useLatestRequest } from '../_shared/use-latest-request';
import NailPageHeader from '../components/page-header.vue';

// 与 nail-studio.css 的 --nail-accent 亮色值保持一致；antd Progress 的 strokeColor
// 走 SVG 属性，无法解析 CSS 变量，故在此收敛为单一常量。
const NAIL_ACCENT = '#a24663';

const loading = ref(false);
const loadError = ref('');
const overview = ref<DashboardOverview>();
const dateRange = ref<[Dayjs, Dayjs]>([dayjs().subtract(29, 'day'), dayjs()]);

const todoTotal = computed(() =>
  todoItems.value.reduce((sum, item) => sum + item.value, 0),
);

const lastUpdated = computed(() => {
  if (!overview.value?.generatedAt) return '尚未同步';
  return dayjs(overview.value.generatedAt).format('MM-DD HH:mm');
});

const pageDescription = computed(() =>
  overview.value
    ? `${overview.value.startDate} 至 ${overview.value.endDate}，数据更新于 ${lastUpdated.value}`
    : '掌握接待、预约、消费与客户召回的关键进展。',
);

const todoItems = computed(() => {
  const todo = overview.value?.todo;
  return [
    { label: '人工接管', value: todo?.openHandoffCount ?? 0, tone: 'warning' },
    {
      label: '接待积压',
      value: todo?.receptionBacklogCount ?? 0,
      tone: 'warning',
    },
    {
      label: '逾期未发货',
      value: todo?.overdueUnshippedCount ?? 0,
      tone: 'danger',
    },
    {
      label: '触达失败',
      value: todo?.failedTouchTaskCount ?? 0,
      tone: 'danger',
    },
    {
      label: '创作失败',
      value: todo?.failedCreationTaskCount ?? 0,
      tone: 'danger',
    },
    {
      label: '知识索引失败',
      value: todo?.failedKnowledgeIndexCount ?? 0,
      tone: 'danger',
    },
  ];
});

const beginRequest = useLatestRequest();
async function load() {
  const isCurrent = beginRequest();
  loading.value = true;
  loadError.value = '';
  try {
    const result = await nailApi.dashboard({
      startDate: dateRange.value[0].format('YYYY-MM-DD'),
      endDate: dateRange.value[1].format('YYYY-MM-DD'),
    });
    if (isCurrent()) overview.value = result;
  } catch {
    if (isCurrent())
      loadError.value = '经营数据暂时无法加载，请检查网络后重试。';
  } finally {
    if (isCurrent()) loading.value = false;
  }
}

// ---------- 交易域指标 ----------
// 单独一个请求：老接口失败不应连带把交易指标也清空，反之亦然。
const tradeLoading = ref(false);
const tradeError = ref('');
const trade = ref<DashboardTradeMetrics>();

const tradeItems = computed(() => {
  const metrics = trade.value;
  if (!metrics) return [];
  return [
    {
      key: 'designGeneration',
      label: '设计生成成功率',
      rate: metrics.designGeneration.successRate,
      detail: `${metrics.designGeneration.succeededCount} / ${metrics.designGeneration.invocationCount} 次生成`,
    },
    {
      key: 'designConfirmation',
      label: '设计确认率',
      rate: metrics.designConfirmation.rate,
      detail: `${metrics.designConfirmation.numerator} / ${metrics.designConfirmation.denominator} 个版本`,
    },
    {
      key: 'paymentConversion',
      label: '支付转化率',
      rate: metrics.paymentConversion.rate,
      detail: `${metrics.paymentConversion.numerator} / ${metrics.paymentConversion.denominator} 个订单`,
    },
    {
      key: 'qualityFirstPass',
      label: '质检一次通过',
      rate: metrics.qualityFirstPass.rate,
      detail: `${metrics.qualityFirstPass.numerator} / ${metrics.qualityFirstPass.denominator} 个任务`,
    },
    {
      key: 'afterSale',
      label: '售后率',
      rate: metrics.afterSale.rate,
      detail: `${metrics.afterSale.numerator} / ${metrics.afterSale.denominator} 个已收款订单`,
    },
    {
      key: 'onTimeShipment',
      label: '准时发货率',
      rate: metrics.onTimeShipment.onTimeRate,
      detail: `${metrics.onTimeShipment.onTimeOrderCount} / ${metrics.onTimeShipment.coveredOrderCount} 个有承诺的已发货订单`,
    },
    {
      key: 'refund',
      label: '退款率',
      rate: metrics.refunds.refundRate,
      detail: `${formatCent(metrics.refunds.attributedRefundAmountCent)} / ${formatCent(
        metrics.refunds.paidAmountCent,
      )} 本期实收中已退`,
    },
  ];
});

function formatSeconds(value?: number) {
  if (value === undefined || value === null) return '-';
  if (value < 60) return `${value} 秒`;
  if (value < 3600) return `${(value / 60).toFixed(1)} 分钟`;
  return `${(value / 3600).toFixed(1)} 小时`;
}

async function loadTrade() {
  tradeLoading.value = true;
  tradeError.value = '';
  try {
    trade.value = await nailApi.dashboardTradeMetrics({
      startDate: dateRange.value[0].format('YYYY-MM-DD'),
      endDate: dateRange.value[1].format('YYYY-MM-DD'),
    });
  } catch {
    tradeError.value = '交易指标暂时无法加载，请稍后重试。';
    trade.value = undefined;
  } finally {
    tradeLoading.value = false;
  }
}

function reloadAll() {
  void load();
  void loadTrade();
}

onMounted(reloadAll);
</script>

<template>
  <Page>
    <div class="nail-list-page dashboard-shell">
      <NailPageHeader title="经营工作台" :description="pageDescription">
        <template #actions>
          <ARangePicker
            v-model:value="dateRange"
            :allow-clear="false"
            :disabled-date="(date: Dayjs) => date.isAfter(dayjs(), 'day')"
            @change="reloadAll"
          />
          <ATooltip title="刷新指标">
            <AButton :loading="loading || tradeLoading" @click="reloadAll">
              <template #icon><ReloadOutlined /></template>
            </AButton>
          </ATooltip>
        </template>
      </NailPageHeader>

      <AAlert
        v-if="loadError"
        :message="loadError"
        show-icon
        type="error"
        closable
        @close="loadError = ''"
      >
        <template #action>
          <AButton size="small" @click="load">重新加载</AButton>
        </template>
      </AAlert>

      <ASkeleton :loading="loading && !overview" active>
        <template v-if="overview">
          <section class="metric-grid">
            <ACard class="metric-card metric-card-feature" size="small">
              <div class="metric-card-topline">
                <span class="metric-icon"><ShoppingOutlined /></span>
                <span>经营收入</span>
              </div>
              <AStatistic :value="formatCent(overview.spending.amountCent)" />
              <div class="feature-breakdown">
                <div>
                  <strong>{{ overview.spending.transactionCount }}</strong>
                  <span>成交笔数</span>
                </div>
                <div>
                  <strong>{{
                    formatCent(overview.spending.averageCustomerSpendCent)
                  }}</strong>
                  <span>平均客单</span>
                </div>
                <div>
                  <strong>{{ overview.spending.customerCount }}</strong>
                  <span>消费客户</span>
                </div>
              </div>
            </ACard>
            <ACard class="metric-card" size="small">
              <div class="metric-card-topline">
                <span class="metric-icon"><TeamOutlined /></span>
                <span>咨询会话</span>
              </div>
              <AStatistic :value="overview.consultationCount" />
              <p>{{ overview.respondedConversationCount }} 个会话已响应</p>
            </ACard>
            <ACard class="metric-card" size="small">
              <div class="metric-card-topline">
                <span class="metric-icon"><ClockCircleOutlined /></span>
                <span>首次响应</span>
              </div>
              <AStatistic
                :precision="1"
                :value="overview.averageResponseSeconds"
                suffix="秒"
              />
              <p>从客户消息到首次有效回复</p>
            </ACard>
            <ACard class="metric-card" size="small">
              <div class="metric-card-topline">
                <span class="metric-icon"><CheckCircleOutlined /></span>
                <span>30 秒内 AI 响应</span>
              </div>
              <AStatistic
                :value="formatRate(overview.aiResponseWithin30Seconds.rate)"
              />
              <AProgress
                :percent="overview.aiResponseWithin30Seconds.rate * 100"
                :show-info="false"
                size="small"
                :stroke-color="NAIL_ACCENT"
              />
              <p>
                {{ overview.aiResponseWithin30Seconds.numerator }} /
                {{ overview.aiResponseWithin30Seconds.denominator }} 个会话
              </p>
            </ACard>
            <ACard class="metric-card" size="small">
              <div class="metric-card-topline">
                <span class="metric-icon"><CalendarOutlined /></span>
                <span>咨询转预约</span>
              </div>
              <AStatistic
                :value="formatRate(overview.consultationToAppointment.rate)"
              />
              <AProgress
                :percent="overview.consultationToAppointment.rate * 100"
                :show-info="false"
                size="small"
                :stroke-color="NAIL_ACCENT"
              />
              <p>
                {{ overview.consultationToAppointment.numerator }} /
                {{ overview.consultationToAppointment.denominator }}
                位咨询客户
              </p>
            </ACard>
            <ACard class="metric-card" size="small">
              <div class="metric-card-topline">
                <span class="metric-icon"><TeamOutlined /></span>
                <span>新客企微沉淀</span>
              </div>
              <AStatistic
                :value="formatRate(overview.customerRetention.rate)"
              />
              <AProgress
                :percent="overview.customerRetention.rate * 100"
                :show-info="false"
                size="small"
                :stroke-color="NAIL_ACCENT"
              />
              <p>
                {{ overview.customerRetention.numerator }} /
                {{ overview.customerRetention.denominator }} 位到店新客
              </p>
            </ACard>
          </section>

          <section class="dashboard-band">
            <div class="section-heading">
              <h2>预约履约</h2>
              <span>{{ overview.appointments.appointmentCount }} 个预约</span>
            </div>
            <div class="appointment-grid">
              <div>
                <strong>{{
                  overview.appointments.pendingOrBookedCount
                }}</strong>
                <span>待确认 / 已确认</span>
              </div>
              <div>
                <strong>{{ overview.appointments.checkedInCount }}</strong>
                <span>已到店</span>
              </div>
              <div>
                <strong>{{ overview.appointments.noShowCount }}</strong>
                <span>爽约</span>
              </div>
              <div>
                <strong>{{ overview.appointments.cancelledCount }}</strong>
                <span>取消</span>
              </div>
            </div>
          </section>

          <section class="dashboard-band split-band">
            <div>
              <div class="section-heading">
                <h2>创作采纳</h2>
                <span>{{ formatRate(overview.creationAdoption.rate) }}</span>
              </div>
              <AProgress
                :percent="overview.creationAdoption.rate * 100"
                :stroke-color="NAIL_ACCENT"
              />
              <p class="band-note">
                {{ overview.creationAdoption.numerator }} 个已采纳，
                {{ overview.creationAdoption.denominator }} 个可审阅结果
              </p>
            </div>
            <div>
              <div class="section-heading">
                <h2>当前待办</h2>
                <span>{{ todoTotal }} 项</span>
              </div>
              <div class="todo-list">
                <div v-for="item in todoItems" :key="item.label">
                  <span>{{ item.label }}</span>
                  <strong :class="item.tone">{{ item.value }}</strong>
                </div>
              </div>
              <p class="band-note">
                逾期未发货：已支付未发货、且承诺发货日已过；订单管理里可用同口径筛选到具体订单。
              </p>
            </div>
          </section>
        </template>
        <AEmpty v-else-if="!loading" description="所选时间段暂无经营数据" />
      </ASkeleton>

      <section class="dashboard-band">
        <div class="section-heading">
          <h2>交易与履约</h2>
          <span v-if="trade">
            {{ trade.startDate }} 至 {{ trade.endDate }}
          </span>
        </div>
        <AAlert
          v-if="tradeError"
          :message="tradeError"
          show-icon
          type="error"
          closable
          @close="tradeError = ''"
        >
          <template #action>
            <AButton size="small" @click="loadTrade">重新加载</AButton>
          </template>
        </AAlert>
        <ASkeleton v-if="tradeLoading && !trade" active />
        <template v-else-if="trade">
          <div class="trade-grid">
            <div v-for="item in tradeItems" :key="item.key">
              <div class="trade-item-topline">
                <span>{{ item.label }}</span>
                <strong>{{ formatRate(item.rate) }}</strong>
              </div>
              <AProgress
                :percent="item.rate * 100"
                :show-info="false"
                size="small"
                :stroke-color="NAIL_ACCENT"
              />
              <p class="band-note">{{ item.detail }}</p>
            </div>
          </div>
          <div class="trade-durations">
            <div>
              <span>派单接单平均时长</span>
              <strong>{{
                formatSeconds(trade.assignmentAcceptance.averageSeconds)
              }}</strong>
              <em>{{ trade.assignmentAcceptance.sampleCount }} 次接单</em>
            </div>
            <div>
              <span>制作周期（支付到发货）</span>
              <strong>{{
                formatSeconds(trade.productionCycle.averageSeconds)
              }}</strong>
              <em>{{ trade.productionCycle.sampleCount }} 单发货</em>
            </div>
            <div>
              <span>设计生成平均耗时</span>
              <strong>{{
                formatSeconds(trade.designGeneration.averageDurationMs / 1000)
              }}</strong>
              <em>{{ trade.designGeneration.invocationCount }} 次生成</em>
            </div>
            <div>
              <span>设计生成估算成本</span>
              <strong>{{
                formatCent(trade.designGeneration.estimatedCostCent)
              }}</strong>
              <em>按模型调用估算</em>
            </div>
          </div>
          <p class="band-note">
            退款率按归属口径：分子只统计"对应收款发生在区间内"的已结算退款，衡量本期收到的钱退掉多少，因此不会超过
            100%（本期渠道实际结算
            {{
              formatCent(trade.refunds.settledRefundAmountCent)
            }}，其中可能含往期订单的退款，单独列出、不参与比率）。
            售后率按当期发生口径：分子是本期发起的售后单数，分母是本期已收款订单数，不等同于同一批订单的售后比例。
            周期与时长只统计已完成态样本。准时发货率的分母只含"有承诺发货时间的已发货订单"：本期还有
            {{ trade.onTimeShipment.uncoveredOrderCount }}
            单已发货但无承诺时间，它们既不算准时也不算超时，不计入分母。
          </p>
        </template>
        <AEmpty v-else description="所选时间段暂无交易数据" />
      </section>
    </div>
  </Page>
</template>

<style scoped>
h2,
p {
  margin: 0;
}

h2 {
  font-size: 16px;
  font-weight: 650;
}

.metric-grid p,
.band-note {
  margin-top: 6px;
  color: hsl(var(--muted-foreground));
  font-size: 13px;
}

.metric-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--nail-space-3);
}

/* 指标卡取消固定高度与装饰渐变：控制台的 KPI 卡高度由内容决定，不靠色块抢注意力。 */
.metric-card {
  border-color: var(--nail-border);
  background: var(--nail-surface-raised);
  box-shadow: none;
}

.metric-card-feature {
  grid-column: span 2;
}

.metric-card-topline {
  display: flex;
  align-items: center;
  gap: var(--nail-space-2);
  margin-bottom: var(--nail-space-3);
  color: var(--nail-text-muted);
  font-size: var(--nail-font-sm);
  font-weight: var(--nail-weight-medium);
}

.metric-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: var(--nail-radius-sm);
  background: var(--nail-accent-soft);
  color: var(--nail-accent);
  font-size: var(--nail-font-base);
}

/* 数值收敛到 22px：看板同时铺 4~6 个指标，42px 会把整屏读成一张海报。 */
.metric-grid :deep(.ant-statistic-content) {
  color: var(--nail-text);
  font-size: 22px;
  font-variant-numeric: tabular-nums;
  font-weight: var(--nail-weight-strong);
  letter-spacing: 0;
}

.metric-card-feature :deep(.ant-statistic-content) {
  font-size: 26px;
}

.feature-breakdown {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--nail-space-3);
  margin-top: var(--nail-space-4);
  padding-top: var(--nail-space-3);
  border-top: 1px solid var(--nail-split);
}

.feature-breakdown > div {
  display: grid;
  gap: 2px;
}

.feature-breakdown strong {
  font-size: var(--nail-font-md);
  font-variant-numeric: tabular-nums;
}

.feature-breakdown span {
  color: var(--nail-text-muted);
  font-size: var(--nail-font-micro);
}

.dashboard-band {
  padding: var(--nail-space-4);
  border: 1px solid var(--nail-border);
  border-radius: var(--nail-radius-md);
  background: var(--nail-surface-raised);
}

.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--nail-space-3);
}

.section-heading span {
  color: var(--nail-text-muted);
  font-size: var(--nail-font-sm);
}

.appointment-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 1px;
  overflow: hidden;
  border: 1px solid var(--nail-border);
  border-radius: var(--nail-radius-md);
  background: var(--nail-split);
}

.appointment-grid > div {
  display: flex;
  min-height: 88px;
  flex-direction: column;
  justify-content: center;
  padding: 14px;
  background: var(--nail-surface-raised);
}

.appointment-grid strong {
  font-variant-numeric: tabular-nums;
  font-size: 24px;
}

.appointment-grid span {
  margin-top: 4px;
  color: hsl(var(--muted-foreground));
  font-size: 13px;
}

.split-band {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(320px, 0.72fr);
  gap: 32px;
}

.trade-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 18px;
}

.trade-item-topline {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 8px;
}

.trade-item-topline span {
  color: var(--nail-text-muted);
  font-size: 13px;
}

.trade-item-topline strong {
  font-variant-numeric: tabular-nums;
  font-size: 18px;
}

.trade-durations {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 1px;
  overflow: hidden;
  margin-top: 20px;
  border: 1px solid var(--nail-border);
  border-radius: 8px;
  background: var(--nail-border);
}

.trade-durations > div {
  display: grid;
  gap: 4px;
  padding: 14px;
  background: var(--nail-surface-raised);
}

.trade-durations span {
  color: var(--nail-text-muted);
  font-size: 12px;
}

.trade-durations strong {
  font-variant-numeric: tabular-nums;
  font-size: 18px;
}

.trade-durations em {
  color: hsl(var(--muted-foreground));
  font-size: 12px;
  font-style: normal;
}

.todo-list {
  display: grid;
  gap: 8px;
}

.todo-list > div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 32px;
  border-bottom: 1px solid var(--nail-border);
}

.todo-list > div:last-child {
  border-bottom: 0;
}

.todo-list strong {
  font-variant-numeric: tabular-nums;
}

.todo-list .danger {
  color: var(--nail-danger);
}

.todo-list .warning {
  color: var(--nail-warn);
}

@media (max-width: 900px) {
  .metric-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .split-band {
    grid-template-columns: 1fr;
  }

  .trade-grid,
  .trade-durations {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .metric-grid,
  .appointment-grid,
  .trade-grid,
  .trade-durations {
    grid-template-columns: 1fr;
  }

  .metric-card-feature {
    grid-column: auto;
  }

  .feature-breakdown {
    grid-template-columns: 1fr;
  }

  .dashboard-band {
    padding: 16px;
  }
}
</style>
