<script lang="ts" setup>
import type { EchartsUIType } from '@vben/plugins/echarts';

import { onMounted, ref } from 'vue';

import { EchartsUI, useEcharts } from '@vben/plugins/echarts';

const chartRef = ref<EchartsUIType>();
const { renderEcharts } = useEcharts(chartRef);

onMounted(() => {
  renderEcharts({
    series: [
      {
        animationDelay() {
          return Math.random() * 400;
        },
        animationEasing: 'exponentialInOut',
        animationType: 'scale',
        center: ['50%', '50%'],
        color: ['#a24663', '#bd7189', '#d4a7b5', '#847b82'],
        data: [
          { name: '透润猫眼', value: 126 },
          { name: '法式延长', value: 92 },
          { name: '单色护理', value: 78 },
          { name: '手绘定制', value: 46 },
        ].sort((a, b) => {
          return a.value - b.value;
        }),
        name: '热门服务',
        radius: '80%',
        roseType: 'radius',
        type: 'pie',
      },
    ],

    tooltip: {
      trigger: 'item',
    },
  });
});
</script>

<template>
  <EchartsUI ref="chartRef" />
</template>
