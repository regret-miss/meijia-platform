import { mount } from '@vue/test-utils';

import { describe, expect, it } from 'vitest';

import SourceRegionEditor from './source-region-editor.vue';

async function ready() {
  const wrapper = mount(SourceRegionEditor, { props: { src: '/source.png' } });
  const image = wrapper.get('img');
  Object.defineProperties(image.element, {
    naturalWidth: { value: 1000 },
    naturalHeight: { value: 800 },
  });
  await image.trigger('load');
  const stage = wrapper.get('.region-editor__stage');
  stage.element.getBoundingClientRect = () =>
    ({ left: 100, top: 50, width: 1000, height: 800 }) as DOMRect;
  return { wrapper, stage };
}

describe('单甲选区人工确认', () => {
  it('必须点击确认才能发送选区；微调后撤销确认', async () => {
    const { wrapper, stage } = await ready();
    try {
      for (const [clientX, clientY] of [
        [200, 170],
        [500, 170],
        [500, 730],
        [200, 730],
      ])
        await stage.trigger('click', { clientX, clientY });
      const confirm = wrapper.get('.region-editor__result button');
      expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([undefined]);
      expect(confirm.attributes('disabled')).toBeUndefined();
      await confirm.trigger('click');
      expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([
        {
          confirmed: true,
          points: [
            [0.1, 0.15],
            [0.4, 0.15],
            [0.4, 0.85],
            [0.1, 0.85],
          ],
        },
      ]);
      await wrapper
        .get('.region-editor__point')
        .trigger('keydown', { key: 'ArrowRight' });
      expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([undefined]);
      expect(wrapper.text()).toContain('确认使用此甲片');
    } finally {
      wrapper.unmount();
    }
  });
  it('换图清空选区，加载失败撤销确认并显示可执行提示', async () => {
    const { wrapper, stage } = await ready();
    try {
      await stage.trigger('click', { clientX: 200, clientY: 170 });
      await wrapper.setProps({ src: '/other.png' });
      expect(wrapper.findAll('.region-editor__point')).toHaveLength(0);
      await wrapper.get('img').trigger('error');
      expect(wrapper.text()).toContain('刷新已采纳设计后重试');
      expect(wrapper.emitted('update:modelValue')?.at(-1)).toEqual([undefined]);
    } finally {
      wrapper.unmount();
    }
  });
  it('像素不足或请求进行中禁止确认', async () => {
    const { wrapper, stage } = await ready();
    try {
      for (const [clientX, clientY] of [
        [200, 170],
        [300, 170],
        [300, 270],
      ])
        await stage.trigger('click', { clientX, clientY });
      const confirm = wrapper.get('.region-editor__result button');
      expect(confirm.attributes('disabled')).toBeDefined();
      expect(wrapper.text()).toContain('至少 256');
      await wrapper.setProps({ disabled: true });
      const count = wrapper.findAll('.region-editor__point').length;
      await stage.trigger('click', { clientX: 500, clientY: 730 });
      expect(wrapper.findAll('.region-editor__point')).toHaveLength(count);
    } finally {
      wrapper.unmount();
    }
  });
});
