<script setup lang="ts">
import {
  Button as AButton,
  Form as AForm,
  FormItem as AFormItem,
  Space as ASpace,
} from 'ant-design-vue';

defineProps<{ model?: Record<string, any> }>();

const emit = defineEmits<{ reset: []; search: [] }>();

function submit() {
  emit('search');
}
</script>

<template>
  <AForm
    class="filter-form nail-filter-bar"
    layout="inline"
    :model="model"
    @finish="submit"
  >
    <slot></slot>
    <AFormItem>
      <ASpace>
        <AButton type="primary" html-type="submit">查询</AButton>
        <AButton @click="emit('reset')">重置</AButton>
      </ASpace>
    </AFormItem>
  </AForm>
</template>