<script lang="ts" setup>
import type { EchartsUIType } from '@vben/plugins/echarts';

import { onMounted, ref } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

onMounted(() => {
  renderEcharts({
    legend: {
      bottom: 0,
      data: ['本月', '上月'],
    },
    radar: {
      indicator: [
        {
          name: '透润猫眼',
        },
        {
          name: '极简法式',
        },
        {
          name: '裸色单色',
        },
        {
          name: '手绘定制',
        },
        {
          name: '延长甲',
        },
        {
          name: '穿戴甲',
        },
      ],
      radius: '60%',
      splitNumber: 8,
    },
    series: [
      {
        areaStyle: {
          opacity: 1,
          shadowBlur: 0,
          shadowColor: 'rgba(0,0,0,.2)',
          shadowOffsetX: 0,
          shadowOffsetY: 10,
        },
        data: [
          {
            itemStyle: {
              color: '#c7a1ae',
            },
            name: '上月',
            value: [72, 58, 76, 42, 49, 36],
          },
          {
            itemStyle: {
              color: '#a24663',
            },
            name: '本月',
            value: [86, 71, 68, 64, 55, 48],
          },
        ],
        itemStyle: {
          // borderColor: '#fff',
          borderRadius: 10,
          borderWidth: 2,
        },
        symbolSize: 0,
        type: 'radar',
      },
    ],
    tooltip: {},
  });
});
</script>

<template>
  <EchartsUI ref="chartRef" />
</template>
