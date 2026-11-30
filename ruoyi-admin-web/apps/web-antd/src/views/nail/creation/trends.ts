import type { NailSelectOption } from '../_shared/options';

export interface NailTrendPreset {
  value: string;
  label: string;
  note: string;
  colors: [string, string, string];
  palette: string;
  finish: string;
}

/** 当季设计方向：选择后自动带入配色描述与材质工艺，仍可在专业参数中调整。 */
export const nailTrends: NailTrendPreset[] = [
  {
    value: 'ROSE_VELVET',
    label: '玫瑰丝绒',
    note: '烟灰玫瑰 · 香槟细线',
    colors: ['#a96f79', '#dfcdd0', '#c4bfb9'],
    palette: '烟粉、冷银、奶白',
    finish: 'VELVET_CAT_EYE',
  },
  {
    value: 'SEA_GLASS',
    label: '海盐玻璃',
    note: '雾蓝透色 · 冰玻璃光',
    colors: ['#86aeb1', '#dce6e5', '#c4d0d2'],
    palette: '雾蓝、海盐白、透明玻璃',
    finish: 'JELLY',
  },
  {
    value: 'BUTTER_MICRO_FRENCH',
    label: '奶油微法式',
    note: '柔奶黄 · 极细法式边',
    colors: ['#ddc46f', '#f1eddf', '#d7c39e'],
    palette: '柔奶黄、象牙白、浅沙色',
    finish: 'MICRO_FRENCH',
  },
  {
    value: 'MIXED_METAL',
    label: '混合金属',
    note: '冷银交错 · 镜面细节',
    colors: ['#b4b8ba', '#9d8858', '#303236'],
    palette: '冷银、钛灰、少量香槟金',
    finish: 'CHROME',
  },
  {
    value: 'AURORA_MAGNETIC',
    label: '极光磁场',
    note: '冷紫偏光 · 深层磁吸',
    colors: ['#756c9f', '#839fb1', '#d6d2e1'],
    palette: '雾紫、冰蓝、珍珠白',
    finish: 'VELVET_CAT_EYE',
  },
  {
    value: 'JADE_CAT_EYE',
    label: '翡翠猫眼',
    note: '翡翠绿 · 玻璃珠光',
    colors: ['#3f7d6a', '#a8d0c0', '#e6efe8'],
    palette: '翡翠绿、水晶透、奶白',
    finish: 'VELVET_CAT_EYE',
  },
  {
    value: 'MINT_FRENCH',
    label: '薄荷法式',
    note: '薄荷绿 · 细法式边',
    colors: ['#9fd8c4', '#eaf6f0', '#c9d2d6'],
    palette: '薄荷绿、透白、银灰',
    finish: 'MICRO_FRENCH',
  },
  {
    value: 'LACE_NAILS',
    label: '蕾丝美甲',
    note: '奶白蕾丝 · 浪漫细纹',
    colors: ['#f2ece4', '#e8c8c9', '#faf6f0'],
    palette: '奶白、裸粉、米白',
    finish: 'SCULPTED_GEL',
  },
  {
    value: 'REVERSE_FRENCH',
    label: '半月法式',
    note: '反向法式 · 根部半月',
    colors: ['#c58b83', '#e5c9bf', '#f5efe8'],
    palette: '豆沙、裸色、奶白',
    finish: 'FRENCH_TIP',
  },
  {
    value: 'LEOPARD_PRINT',
    label: '豹纹',
    note: '焦糖豹纹 · 克制野性',
    colors: ['#b07a4a', '#e8d5b7', '#5a3d2b'],
    palette: '焦糖、奶油、深棕',
    finish: 'GLOSSY_GEL',
  },
  {
    value: 'METALLIC_FRENCH',
    label: '金属法式',
    note: '冷银 · 金属法式边',
    colors: ['#aeb2b5', '#8d7b8f', '#2c2e32'],
    palette: '冷银、灰紫、金属',
    finish: 'CHROME',
  },
  {
    value: 'MILKY_WHITE',
    label: '白月光奶白',
    note: '奶白 · 高光珍珠',
    colors: ['#f5efe6', '#fbf8f3', '#e8dfd3'],
    palette: '奶白、珍珠白、乳白',
    finish: 'GLOSSY_GEL',
  },
  {
    value: 'SUNSET_OMBRE',
    label: '落日渐变',
    note: '珊瑚到薰衣草 · 渐变',
    colors: ['#e89a7a', '#f2c6a8', '#b9a7c9'],
    palette: '珊瑚橘、蜜桃、薰衣草',
    finish: 'OMBRE',
  },
];

export const aspectRatioOptions: NailSelectOption[] = [
  '1:1',
  '16:9',
  '9:16',
  '4:3',
  '3:4',
  '3:2',
  '2:3',
  '21:9',
].map((value) => ({ label: value, value }));

export const resolutionOptions: NailSelectOption[] = [
  { label: '标准 1.5K', value: '1.5K' },
  { label: '高清 2K', value: '2K' },
  { label: '超清 4K', value: '4K' },
];
