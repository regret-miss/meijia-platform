<script lang="ts" setup>
import type { EchartsUIType } from '@vben/plugins/echarts';

import { onMounted, ref } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

onMounted(() => {
  renderEcharts({
    grid: {
      bottom: 0,
      containLabel: true,
      left: '1%',
      right: '1%',
      top: '2 %',
    },
    series: [
      {
        barMaxWidth: 48,
        data: [
          52_680, 58_320, 61_450, 57_890, 69_240, 73_680, 78_520, 76_940,
          81_360, 84_710, 89_260, 86_420,
        ],
        itemStyle: {
          borderRadius: [6, 6, 0, 0],
          color: '#a24663',
        },
        name: '营业收入（元）',
        type: 'bar',
      },
    ],
    tooltip: {
      axisPointer: {
        lineStyle: { color: '#a24663', width: 1 },
      },
      trigger: 'axis',
    },
    xAxis: {
      data: Array.from({ length: 12 }).map((_item, index) => `${index + 1}月`),
      type: 'category',
    },
    yAxis: {
      max: 100_000,
      splitNumber: 4,
      type: 'value',
    },
  });
});
</script>

<template>
  <EchartsUI ref="chartRef" />
</template>
