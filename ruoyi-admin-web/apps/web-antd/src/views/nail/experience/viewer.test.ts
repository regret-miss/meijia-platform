import type { ViewerManifest } from '@nail/experience-viewer';

import { flushPromises, mount } from '@vue/test-utils';

import { Segmented } from 'ant-design-vue';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import AssetViewer from './viewer.vue';

const runtime = vi.hoisted(() => ({
  contextLost: undefined as (() => void) | undefined,
  dispose: vi.fn(),
  hasReliefDetail: vi.fn(),
  load: vi.fn(),
  setFinishPreset: vi.fn(),
}));

vi.mock('@nail/experience-viewer', () => ({
  DISCLAIMER: '3D 模型仅用于视觉体验',
  FINISH_LABELS: {
    GLOSS: '亮面',
    GLITTER: '闪粉',
    GOLD: '金属',
    MATTE: '磨砂',
    RELIEF: '浮雕',
  },
  FINISH_PRESETS: { GLOSS: {}, GLITTER: {}, GOLD: {}, MATTE: {}, RELIEF: {} },
  NailViewer: class {
    dispose = runtime.dispose;
    hasReliefDetail = runtime.hasReliefDetail;
    load = runtime.load;
    setFinishPreset = runtime.setFinishPreset;

    constructor(_host: HTMLElement, options: { onContextLost: () => void }) {
      runtime.contextLost = options.onContextLost;
    }
  },
  OrientationController: { supported: () => false },
  deviceQuality: () => 'LITE',
}));
vi.mock('#/utils/file/download', () => ({ downloadByData: vi.fn() }));

function manifest(assetId = 'plain'): ViewerManifest {
  return {
    assetId,
    assetType: 'QUICK_TEXTURED',
    disclaimer: '',
    lite: { url: `/${assetId}/lite.glb` },
    modes: { gyro: false, orbit: true, webxr: false },
    posterUrl: `/${assetId}/original.png`,
    schemaVersion: '1.0',
    standard: { url: `/${assetId}/standard.glb` },
  };
}

function deferred() {
  let resolve!: (value: boolean) => void;
  let reject!: (error: Error) => void;
  const promise = new Promise<boolean>((done, fail) => {
    resolve = done;
    reject = fail;
  });
  return { promise, reject, resolve };
}

async function ready() {
  const wrapper = mount(AssetViewer, { props: { manifest: manifest() } });
  await flushPromises();
  return wrapper;
}

type ViewerWrapper = Awaited<ReturnType<typeof ready>>;
function radio(wrapper: ViewerWrapper, label: string) {
  const item = wrapper
    .findAll('.ant-segmented-item')
    .find((item) => item.text() === label);
  if (!item) throw new Error(`未找到质感控件：${label}`);
  return item.get('input');
}

describe('管理端按资产真实起伏能力开放浮雕', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    runtime.contextLost = undefined;
    runtime.load.mockResolvedValue(true);
    runtime.hasReliefDetail.mockReturnValue(false);
  });

  it('无起伏时真实控件禁用并提示，事件入口也拒绝浮雕', async () => {
    const wrapper = await ready();
    try {
      expect(radio(wrapper, '浮雕').attributes('disabled')).toBeDefined();
      expect(wrapper.get('[role="status"]').text()).toContain('未附带起伏贴图');
      expect(wrapper.get('a').attributes('href')).toBe('/plain/original.png');
      wrapper.getComponent(Segmented).vm.$emit('change', 'RELIEF');
      await flushPromises();
      expect(runtime.setFinishPreset).not.toHaveBeenCalled();
    } finally {
      wrapper.unmount();
    }
  });

  it('有起伏时允许选择原资产浮雕，其他材质仍可切换', async () => {
    runtime.hasReliefDetail.mockReturnValue(true);
    const wrapper = await ready();
    try {
      expect(radio(wrapper, '浮雕').attributes('disabled')).toBeUndefined();
      expect(wrapper.find('[role="status"]').exists()).toBe(false);
      for (const [label, preset] of [
        ['浮雕', 'RELIEF'],
        ['亮面', 'GLOSS'],
        ['磨砂', 'MATTE'],
        ['金属', 'GOLD'],
        ['闪粉', 'GLITTER'],
      ] as const) {
        await radio(wrapper, label).trigger('change');
        expect(runtime.setFinishPreset).toHaveBeenLastCalledWith(preset);
      }
    } finally {
      wrapper.unmount();
    }
  });

  it('换到无起伏资产后撤销旧能力，并将浮雕选择回落到亮面', async () => {
    runtime.hasReliefDetail.mockReturnValue(true);
    const wrapper = await ready();
    try {
      await radio(wrapper, '浮雕').trigger('change');
      const next = deferred();
      runtime.load.mockReturnValueOnce(next.promise);
      await wrapper.setProps({ manifest: manifest('other') });
      expect(radio(wrapper, '浮雕').attributes('disabled')).toBeDefined();
      expect(radio(wrapper, '亮面').attributes('disabled')).toBeDefined();
      runtime.hasReliefDetail.mockReturnValue(false);
      next.resolve(true);
      await flushPromises();
      expect(runtime.setFinishPreset).toHaveBeenLastCalledWith('GLOSS');
      expect((radio(wrapper, '亮面').element as HTMLInputElement).checked).toBe(
        true,
      );
      expect(radio(wrapper, '浮雕').attributes('disabled')).toBeDefined();
      expect(wrapper.get('a').attributes('href')).toBe('/other/original.png');
    } finally {
      wrapper.unmount();
    }
  });

  it('加载失败后不允许旧模型能力或事件重新启用质感', async () => {
    runtime.hasReliefDetail.mockReturnValue(true);
    const wrapper = await ready();
    try {
      runtime.load.mockRejectedValueOnce(new Error('expired URL'));
      await wrapper.setProps({ manifest: manifest('failed') });
      await flushPromises();
      expect(wrapper.text()).toContain('模型加载失败');
      expect(radio(wrapper, '浮雕').attributes('disabled')).toBeDefined();
      expect(radio(wrapper, '亮面').attributes('disabled')).toBeDefined();
      wrapper.getComponent(Segmented).vm.$emit('change', 'GLOSS');
      await flushPromises();
      expect(runtime.setFinishPreset).not.toHaveBeenCalled();
    } finally {
      wrapper.unmount();
    }
  });

  it('过期加载响应不读取能力或覆盖当前无起伏结果', async () => {
    const old = deferred();
    runtime.load.mockReturnValueOnce(old.promise);
    const wrapper = mount(AssetViewer, {
      props: { manifest: manifest('old') },
    });
    try {
      await wrapper.setProps({ manifest: manifest('current') });
      await flushPromises();
      runtime.hasReliefDetail.mockClear();
      runtime.hasReliefDetail.mockReturnValue(true);
      old.resolve(true);
      await flushPromises();
      expect(runtime.hasReliefDetail).not.toHaveBeenCalled();
      expect(radio(wrapper, '浮雕').attributes('disabled')).toBeDefined();
      expect(radio(wrapper, '亮面').attributes('disabled')).toBeUndefined();
    } finally {
      wrapper.unmount();
    }
  });

  it('取消的加载不算模型就绪，显示中断也会撤销能力', async () => {
    runtime.load.mockResolvedValueOnce(false);
    const wrapper = await ready();
    try {
      expect(runtime.hasReliefDetail).not.toHaveBeenCalled();
      expect(radio(wrapper, '亮面').attributes('disabled')).toBeDefined();
      runtime.hasReliefDetail.mockReturnValue(true);
      await wrapper.setProps({ manifest: manifest('ready') });
      await flushPromises();
      runtime.contextLost?.();
      await flushPromises();
      expect(wrapper.text()).toContain('3D 显示已暂停');
      expect(radio(wrapper, '浮雕').attributes('disabled')).toBeDefined();
    } finally {
      wrapper.unmount();
    }
  });

  it('卸载后加载完成不会再读取能力或设置材质', async () => {
    const pending = deferred();
    runtime.load.mockReturnValueOnce(pending.promise);
    const wrapper = mount(AssetViewer, { props: { manifest: manifest() } });
    wrapper.unmount();
    pending.resolve(true);
    await flushPromises();
    expect(runtime.dispose).toHaveBeenCalledOnce();
    expect(runtime.hasReliefDetail).not.toHaveBeenCalled();
    expect(runtime.setFinishPreset).not.toHaveBeenCalled();
  });
});
