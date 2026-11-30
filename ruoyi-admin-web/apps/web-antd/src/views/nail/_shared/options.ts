export interface NailSelectOption {
  label: string;
  value: string;
}

export const copyrightStatusOptions: NailSelectOption[] = [
  { label: '原创自有', value: 'ORIGINAL' },
  { label: '已获授权', value: 'AUTHORIZED' },
  { label: '限制使用', value: 'RESTRICTED' },
  { label: '待确认', value: 'UNKNOWN' },
];

export const assetCategoryOptions: NailSelectOption[] = [
  { label: '整套款式', value: 'FULL_SET' },
  { label: '纯色款', value: 'SOLID_COLOR' },
  { label: '法式款', value: 'FRENCH' },
  { label: '渐变款', value: 'GRADIENT' },
  { label: '跳色混搭', value: 'MISMATCHED' },
  { label: '穿戴甲', value: 'PRESS_ON' },
  { label: '主题限定', value: 'SEASONAL_THEME' },
];

export const creativeModeOptions: NailSelectOption[] = [
  { label: '单枚甲片（3D 预览）', value: 'SINGLE_NAIL' },
  { label: '设计排版图', value: 'DESIGN_BOARD' },
  { label: '真人上手效果', value: 'ON_HAND' },
];

export const creationTaskTypeOptions: NailSelectOption[] = [
  { label: '文字创作', value: 'TEXT_TO_IMAGE' },
  { label: '参考图改款', value: 'IMAGE_TO_IMAGE' },
];

export const creationStatusOptions: NailSelectOption[] = [
  { label: '等待生成', value: 'PENDING' },
  { label: '生成中', value: 'RUNNING' },
  { label: '已完成', value: 'SUCCEEDED' },
  { label: '部分完成', value: 'PARTIAL_SUCCEEDED' },
  { label: '生成失败', value: 'FAILED' },
];

export const nailShapeOptions: NailSelectOption[] = [
  { label: '短杏仁', value: 'SHORT_ALMOND' },
  { label: '短方圆', value: 'SHORT_SQUOVAL' },
  { label: '杏仁形', value: 'ALMOND' },
  { label: '方形', value: 'SQUARE' },
  { label: '芭蕾形', value: 'COFFIN' },
  { label: '圆形', value: 'ROUND' },
  { label: '尖形', value: 'STILETTO' },
  { label: '口红形', value: 'LIPSTICK' },
];

export const finishOptions: NailSelectOption[] = [
  { label: '丝绒猫眼', value: 'VELVET_CAT_EYE' },
  { label: '果冻透色', value: 'JELLY' },
  { label: '镜面金属', value: 'CHROME' },
  { label: '微法式', value: 'MICRO_FRENCH' },
  { label: '光晕渐变', value: 'AURA' },
  { label: '立体雕花', value: 'SCULPTED_GEL' },
  { label: '亮面凝胶', value: 'GLOSSY_GEL' },
  { label: '经典法式', value: 'FRENCH_TIP' },
  { label: '牛奶浴', value: 'MILK_BATH' },
  { label: '渐变晕染', value: 'OMBRE' },
  { label: '闪粉', value: 'GLITTER' },
  { label: '珍珠饰面', value: 'PEARL' },
];

export const designStyleOptions: NailSelectOption[] = [
  { label: '静奢风', value: 'QUIET_LUXURY' },
  { label: '韩系清透', value: 'KOREAN_CLEAR' },
  { label: '秀场感', value: 'RUNWAY' },
  { label: '未来感', value: 'FUTURISTIC' },
  { label: '浪漫柔美', value: 'ROMANTIC' },
  { label: '甜酷', value: 'SWEET_COOL' },
  { label: '极简', value: 'MINIMALIST' },
  { label: 'Y2K', value: 'Y2K' },
  { label: '蝴蝶结少女', value: 'COQUETTE' },
  { label: '老钱风', value: 'OLD_MONEY' },
  { label: '多巴胺', value: 'DOPAMINE' },
  { label: '莫兰迪', value: 'MORANDI' },
];

export const colorFamilyOptions: NailSelectOption[] = [
  { label: '裸色系', value: 'NUDE' },
  { label: '粉色系', value: 'PINK' },
  { label: '红色系', value: 'RED' },
  { label: '橙色系', value: 'ORANGE' },
  { label: '黄色系', value: 'YELLOW' },
  { label: '绿色系', value: 'GREEN' },
  { label: '蓝色系', value: 'BLUE' },
  { label: '紫色系', value: 'PURPLE' },
  { label: '黑白灰', value: 'MONOCHROME' },
  { label: '金银金属', value: 'METALLIC' },
  { label: '多彩混色', value: 'MULTICOLOR' },
];

export const layoutStyleOptions: NailSelectOption[] = [
  { label: '十指统一', value: 'UNIFIED' },
  { label: '双指重点', value: 'TWO_ACCENTS' },
  { label: '微法式排版', value: 'MICRO_FRENCH_LAYOUT' },
  { label: '不对称混搭', value: 'MISMATCHED' },
];

export const trendPresetOptions: NailSelectOption[] = [
  { label: '自定义灵感', value: 'CUSTOM' },
  { label: '玫瑰丝绒', value: 'ROSE_VELVET' },
  { label: '海盐玻璃', value: 'SEA_GLASS' },
  { label: '黄油微法式', value: 'BUTTER_MICRO_FRENCH' },
  { label: '混合金属', value: 'MIXED_METAL' },
  { label: '极光磁吸', value: 'AURORA_MAGNETIC' },
  { label: '韩系糖浆', value: 'KOREAN_SYRUP' },
  { label: '翡翠猫眼', value: 'JADE_CAT_EYE' },
  { label: '薄荷法式', value: 'MINT_FRENCH' },
  { label: '蕾丝美甲', value: 'LACE_NAILS' },
  { label: '反法式', value: 'REVERSE_FRENCH' },
  { label: '豹纹', value: 'LEOPARD_PRINT' },
  { label: '金属法式', value: 'METALLIC_FRENCH' },
  { label: '奶白', value: 'MILKY_WHITE' },
  { label: '落日渐变', value: 'SUNSET_OMBRE' },
];

export const referenceStrategyOptions: NailSelectOption[] = [
  { label: '重新演绎', value: 'REINTERPRET' },
  { label: '保留配色', value: 'KEEP_PALETTE' },
  { label: '保留排版', value: 'KEEP_LAYOUT' },
  { label: '保留材质', value: 'KEEP_TEXTURE' },
];

export const assetTagOptions: NailSelectOption[] = [
  '显白',
  '通勤',
  '约会',
  '新娘',
  '节日限定',
  '春夏',
  '秋冬',
  '短甲友好',
  '长甲',
  '小红书热门',
].map((value) => ({ label: value, value }));

export const productTypeOptions: NailSelectOption[] = [
  { label: '穿戴甲', value: 'PRESS_ON_NAIL' },
  { label: '甲油胶', value: 'NAIL_POLISH' },
  { label: '护甲产品', value: 'NAIL_CARE' },
  { label: '美甲饰品', value: 'ACCESSORY' },
  { label: '美甲工具', value: 'TOOL' },
  { label: '礼品卡', value: 'GIFT_CARD' },
];

export const knowledgeEntryTypeOptions: NailSelectOption[] = [
  { label: '常见问题', value: 'FAQ' },
  { label: '专业术语', value: 'TERM' },
  { label: '款式说明', value: 'STYLE' },
  { label: '门店地址', value: 'ADDRESS' },
  { label: '营业时间', value: 'BUSINESS_HOURS' },
  { label: '服务政策', value: 'POLICY' },
  { label: '其他', value: 'OTHER' },
];

export const channelOptions: NailSelectOption[] = [
  { label: '小程序/H5客服', value: 'MINI_APP' },
  { label: '微信公众号', value: 'WECHAT_MP' },
  { label: '企业微信', value: 'WECOM' },
  { label: '模拟渠道', value: 'MOCK' },
  { label: '抖音', value: 'DOUYIN' },
  { label: '美团', value: 'MEITUAN' },
  { label: '小红书', value: 'XIAOHONGSHU' },
];

export const touchTaskTypeOptions: NailSelectOption[] = [
  { label: '预约前 24 小时提醒', value: 'APPOINTMENT_24H' },
  { label: '预约前 2 小时提醒', value: 'APPOINTMENT_2H' },
  { label: '补甲提醒', value: 'REFILL_REMINDER' },
];

const allOptions = [
  ...copyrightStatusOptions,
  ...assetCategoryOptions,
  ...creativeModeOptions,
  ...creationTaskTypeOptions,
  ...creationStatusOptions,
  ...nailShapeOptions,
  ...finishOptions,
  ...designStyleOptions,
  ...colorFamilyOptions,
  ...layoutStyleOptions,
  ...trendPresetOptions,
  ...referenceStrategyOptions,
  ...productTypeOptions,
  ...knowledgeEntryTypeOptions,
  ...channelOptions,
  ...touchTaskTypeOptions,
];

const optionLabelMap = new Map(
  allOptions.map((option) => [option.value, option.label]),
);

export function nailOptionLabel(value?: null | string) {
  if (!value) return '-';
  return optionLabelMap.get(value) ?? value;
}
