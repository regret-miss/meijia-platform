import type { VueWrapper } from '@vue/test-utils';

import type { NailTenantFeature } from '#/api/nail/tenant-feature';

import { flushPromises, mount } from '@vue/test-utils';

import { Switch } from 'ant-design-vue';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import TenantFeatures from './index.vue';

const { listMock, toggleMock } = vi.hoisted(() => ({
  listMock: vi.fn(),
  toggleMock: vi.fn(),
}));

vi.mock('#/api/nail/tenant-feature', () => ({
  tenantFeatureApi: {
    list: listMock,
    toggle: toggleMock,
  },
}));

function feature(
  featureCode: string,
  enabled: boolean,
  extra: Partial<NailTenantFeature> = {},
): NailTenantFeature {
  return { enabled, featureCode, ...extra };
}

beforeEach(() => {
  listMock.mockReset();
  toggleMock.mockReset();
});

/** 找到第 index 行的开关，并模拟用户拨动。 */
async function switchRow(wrapper: VueWrapper, index: number) {
  const toggle = wrapper.findAllComponents(Switch)[index];
  if (!toggle) throw new Error(`列表里没有第 ${index} 行的开关`);
  await toggle.vm.$emit('change', !(toggle.props('checked') as boolean));
  await flushPromises();
}

describe('tenant features page', () => {
  it('loads the whole list without paging and shows every feature key', async () => {
    listMock.mockResolvedValue([
      feature('nail.catalog', true, { remark: '款式库已开' }),
      feature('nail.dashboard', false),
    ]);

    const wrapper = mount(TenantFeatures);
    await flushPromises();

    // 后端返回完整列表，页面不应传任何分页参数。
    expect(listMock).toHaveBeenCalledTimes(1);
    expect(listMock).toHaveBeenCalledWith();
    expect(wrapper.text()).toContain('nail.catalog');
    expect(wrapper.text()).toContain('服务与商品目录');
    expect(wrapper.text()).toContain('款式库已开');
    expect(wrapper.text()).toContain('启用');
    expect(wrapper.text()).toContain('停用');
    expect(wrapper.findAllComponents(Switch)).toHaveLength(2);
  });

  it('enables a disabled feature with the row feature code and reloads the list', async () => {
    listMock.mockResolvedValueOnce([
      feature('nail.booking', false, { id: undefined }),
    ]);
    toggleMock.mockResolvedValue(feature('nail.booking', true, { id: 9 }));
    listMock.mockResolvedValue([feature('nail.booking', true, { id: 9 })]);

    const wrapper = mount(TenantFeatures);
    await flushPromises();

    await switchRow(wrapper, 0);

    expect(toggleMock).toHaveBeenCalledTimes(1);
    expect(toggleMock).toHaveBeenCalledWith('nail.booking', { enabled: true });
    // 提交成功后回读，开关以服务端返回的状态为准（占位行也补到了 id）。
    expect(listMock).toHaveBeenCalledTimes(2);
    expect(wrapper.text()).toContain('启用');
  });

  it('disables an enabled feature and reloads the list', async () => {
    listMock.mockResolvedValueOnce([feature('nail.touch', true)]);
    toggleMock.mockResolvedValue(feature('nail.touch', false));
    listMock.mockResolvedValue([feature('nail.touch', false)]);

    const wrapper = mount(TenantFeatures);
    await flushPromises();

    await switchRow(wrapper, 0);

    expect(toggleMock).toHaveBeenCalledWith('nail.touch', { enabled: false });
    expect(listMock).toHaveBeenCalledTimes(2);
    expect(wrapper.text()).toContain('停用');
  });

  it('reloads the list when toggling fails', async () => {
    listMock.mockResolvedValueOnce([feature('nail.catalog', false)]);
    toggleMock.mockRejectedValue(
      new Error('功能键必须是以下之一：nail.catalog、nail.booking'),
    );
    listMock.mockResolvedValue([feature('nail.catalog', false)]);

    const wrapper = mount(TenantFeatures);
    await flushPromises();

    await switchRow(wrapper, 0);

    // 失败提示由请求拦截器统一弹出，页面只回读一次，把开关拨回服务端真实状态。
    expect(listMock).toHaveBeenCalledTimes(2);
    expect(wrapper.text()).toContain('停用');
  });

  it('shows the read failure alert when the list request fails', async () => {
    listMock.mockRejectedValue(new Error('缺少租户上下文'));

    const wrapper = mount(TenantFeatures);
    await flushPromises();

    expect(wrapper.text()).toContain('功能开关读取失败，请重试。');
    expect(wrapper.findAllComponents(Switch)).toHaveLength(0);
  });
});
