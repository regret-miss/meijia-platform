<script setup lang="ts">
import type { FormInstance } from 'ant-design-vue';
import type { CultureIpInput } from '#/api/nail/culture';
import { reactive, ref } from 'vue';
import { Form, Input, Modal, Textarea, message } from 'ant-design-vue';
import { cultureApi } from '#/api/nail/culture';
import { runIdempotent } from '../_shared/request-ids';

const emit = defineEmits<{ saved: [] }>();
const open = defineModel<boolean>('open', { required: true });
const form = ref<FormInstance>();
const saving = ref(false);
const input = reactive<CultureIpInput>({ name: '', rightsHolder: '', description: '' });

async function save() {
  if (saving.value) return;
  try { await form.value?.validate(); } catch { return; }
  saving.value = true;
  try {
    const payload = { name: input.name.trim(), rightsHolder: input.rightsHolder.trim(), description: input.description.trim() };
    await runIdempotent(`culture:ip:${JSON.stringify(payload)}`, (id) => cultureApi.registerIp(payload, id));
    message.success('IP 已登记，可继续添加授权版本');
    open.value = false;
    Object.assign(input, { name: '', rightsHolder: '', description: '' });
    emit('saved');
  } catch { /* The shared request client displays the API error; retain input for retry. */ }
  finally { saving.value = false; }
}
</script>

<template>
  <Modal v-model:open="open" title="登记文化 IP" :confirm-loading="saving" :mask-closable="false" :closable="!saving" :cancel-button-props="{ disabled: saving }" @ok="save">
    <Form ref="form" :model="input" layout="vertical" class="mt-4" :disabled="saving">
      <Form.Item name="name" label="IP 名称" :rules="[{ required: true, whitespace: true, message: '请填写 IP 名称' }]">
        <Input v-model:value="input.name" :maxlength="120" />
      </Form.Item>
      <Form.Item name="rightsHolder" label="权利人" :rules="[{ required: true, whitespace: true, message: '请填写权利人' }]">
        <Input v-model:value="input.rightsHolder" :maxlength="160" />
      </Form.Item>
      <Form.Item name="description" label="文化说明" :rules="[{ required: true, whitespace: true, message: '请填写文化说明' }]">
        <Textarea v-model:value="input.description" :maxlength="2000" :rows="5" show-count />
      </Form.Item>
    </Form>
  </Modal>
</template>
