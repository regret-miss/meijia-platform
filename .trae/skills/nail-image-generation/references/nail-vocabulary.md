# 美甲词表（多元版）

中英锚点。英文列取自本项目 `CreationPromptCompiler` 已投产词表，可中英混用；每项只写一遍。

## 一、甲型（13）

| 中文 | 值 | 英文锚点 | 适配 |
|---|---|---|---|
| 短杏仁 | SHORT_ALMOND | short almond nails with a refined natural apex | 短甲显长，通用 |
| 短方圆 | SHORT_SQUOVAL | short squoval nails with clean balanced sidewalls | 甲床宽、通勤 |
| 杏仁 | ALMOND | medium almond nails with elegant tapered symmetry | 显手长，最百搭 |
| 椭圆 | OVAL | oval nails with a soft elongated curve | 短甲显长 |
| 微椭圆 | SOFT_OVAL | softly rounded oval nails with a natural taper | 短甲、学生 |
| 方形 | SQUARE | modern square nails with precise straight edges | 俐落、欧美 |
| 欧方 | EURO_SQUARE | long straight-edged euro square nails, flat tip | 长甲、辣妹 |
| 芭蕾（棺材） | COFFIN | medium coffin nails with a slim architectural silhouette | 中长，可画纹样 |
| 圆形 | ROUND | soft round nails with a gentle even curve | 短甲、自然款 |
| 尖形 | STILETTO | dramatic stiletto nails with a sharp elongated point | 暗黑、拽酷 |
| 水滴 | TEARDROP | teardrop nails with a tapered rounded point | 中长、欧美 |
| 口红形 | LIPSTICK | lipstick nails with an asymmetric angular tip | 个性款 |
| 方圆形 | SQUOVAL | squoval nails with balanced square-to-round transition | 通用、耐看 |

短甲显长法则：优先椭圆/微椭圆/短杏仁，配细法式、纵向线条、渐变；避免横向粗图案与过粗微笑线。

## 二、长度

短（约 8–10mm）｜中短｜中｜中长｜长｜超长。
写长度必须与甲型绑定，否则模型会自行拉伸比例。穿戴甲默认短～中长。

## 三、颜色

**色系（14）**：裸色系、奶白系、粉色系、红色系、橙色系、黄色系、绿色系、蓝色系、紫色系、棕色系、黑色系、灰色系、透明系、金属色系。

**2026 命名色盘（优先使用，模型识别度高）**

| 色名 | 说明 | 位置 |
|---|---|---|
| Cloud Dancer 云舞白 | Pantone 2026 年度色，乳白非光学白 | Milky / Glazed 底 |
| Pink Chrome 粉金镜面 | 2026 第一大色，兼具高级与百搭 | 主色 |
| Milky Nude 乳白裸 | 连续三年前五，瓷感柔光 | 主色 |
| Glazed Donut 釉面 | 珍珠釉面抓光 | 工艺层 |
| Butter Yellow 黄油黄 | 带灰/棕调，取代柠檬黄 | 主色 |
| Sage Green 鼠尾草绿 | 灰绿调，取代薄荷 | 主色 |
| Dusty Lavender 灰调薰衣草 | 取代丁香紫，甜度更低 | 主色 |
| Baby Blue 婴儿蓝 | 低存在感清爽 | 主色 |
| Cherry Red 车厘子红 | 圣诞/新年主色 | 主色 |
| Oxblood 牛血红 | 取代普通酒红，更沉稳 | 主色 |
| Chocolate Brown / Dark Espresso | 深浓缩棕，取代老气哑光棕 | 主色 |
| Burgundy 勃艮第 | 经典回归 | 主色 |
| Emerald 祖母绿 | 配金细节最显贵 | 主色 |
| Coral 珊瑚 | 春夏回暖 | 主色 |
| Silver Chrome 银镜面 | 安全而现代 | 主色 |
| Black Matte 拉丝哑光黑 | 取代高光黑 | 主色 |
| Neon 荧光 | 夏季 pop | 点缀 |
| 香槟 / 玫瑰金 / 古铜金 / 珍珠白 | 金属与珠光系 | 饰品与细线 |

**中文商品色名（国内在售款，可混用）**：冰透裸粉、奶白、奶油杏、奶咖、厚乳拿铁、蜜桃奶、腮红粉、柔雾粉、海莉渐变、月光蜜桃、香槟、鸢尾紫、烟紫、焦糖琥珀、莫兰迪灰、抹茶拿铁、海盐薄荷、雾霾蓝、星闪蓝、浅银。

**2026 两条配色演进方向**（写 prompt 时用来「显得不像旧款」）：
- **柔雾成熟化**：马卡龙色全部加灰/棕底（Butter 取代柠檬、Sage 取代薄荷、dusty Lavender 取代丁香），更 editorial、更不甜腻。
- **深色精炼化**：Oxblood 取代普通酒红、Dark Espresso 取代哑光棕、brushed matte black 取代高光黑。

**显白规则**：暖皮 → 暖调裸棕 / 奶油杏 / 焦糖 / 蜜桃；冷皮 → 冷调裸粉 / 海盐薄荷 / 雾霾蓝；通用显白 → 低饱和 + 微珠光；避免高饱和荧光色。

## 四、工艺（大类 + 子类）

**基础底**：纯色、透色、半透、牛奶浴（MILK_BATH）、果冻（JELLY）、腮红底（BLUSH）、裸透。

**猫眼（6 子类）**：丝绒猫眼（VELVET_CAT_EYE）、极光磁吸（AURORA_MAGNETIC）、翡翠猫眼（JADE_CAT_EYE）、玫瑰丝绒（ROSE_VELVET）、玻璃珠猫眼、星空猫眼。

**法式（5 子类）**：经典法式（FRENCH_TIP）、微法式（MICRO_FRENCH）、反法式（REVERSE_FRENCH）、双法式、彩色法式；另可叠加玻璃尖（GLASS TIP）与柔雾法式。

**渐变晕染（4）**：渐变晕染（OMBRE）、手绘晕染、腮红晕染（BLUSH）、光晕（AURA）。2026 趋势是「多层光晕」而非单点光斑。

**光泽材质（7）**：亮面凝胶（GLOSSY_GEL）、镜面金属（CHROME）、柔雾镜面（SOFT_CHROME）、珍珠饰面（PEARL）、哑光（MATTE）、玻璃光（GLASS）、镭射全息（HOLO）。

**手绘（5）**：手绘线条、手绘花卉、手绘几何、手绘卡通、水墨山石。

**立体（4）**：立体雕花（SCULPTED_GEL）、浮雕、3D 花朵、树脂饰品。

**特殊（6）**：闪粉（GLITTER）、碎钻、金箔、贝壳、烟熏（SMOKY）、琥珀晕染。

**2026 主流**：soap nails（皂感清透）、玻璃甲、微法式、柔雾镜面、混合金属、宝石/诞生石、织物纹理（格纹/粗花呢）、跳色混搭（skittle）、短甲。

## 五、饰品

| 类别 | 项 |
|---|---|
| 珠类 | 珍珠、大小珍珠、贝母珠、玻璃珠 |
| 钻类 | 水钻、锆石、碎钻、异形钻、大钻 |
| 金属 | 金属球、金属链、细金属线、金属片、铆钉、字母 |
| 造型 | 蝴蝶结、蝴蝶、花朵、爱心、星星、月亮、皇冠、十字、几何、吊坠、链条、流苏、贝壳、小猫/小狗/小熊 |
| 季节 | 枫叶、雪花、姜饼人、彩灯、圣诞树、贝壳海星 |

**尺寸规范**：微珠 1–2mm｜小 3mm｜中 4–6mm｜大 8mm+。**位置规范**：甲根 / 甲面中心 / 中心偏右 / 甲尖 / 侧边 / 微笑线沿线。写饰品必须带「尺寸 + 位置 + 数量」，否则模型会随机摆。

**经典搭配组合（10）**
1. 3mm 珍珠 + 细金属线（静奢）
2. 碎钻 + 丝绒猫眼（层次）
3. 蝴蝶结 + 爱心（甜美）
4. 金属球 + 几何片（甜酷）
5. 贝母珠 + 贝壳（清新/度假）
6. 大钻 + 纯色底（重点甲）
7. 金箔 + 琥珀晕染（复古）
8. 雪花 + 银箔（冬季）
9. 花朵 + 珍珠 + 蕾丝（新娘）
10. 竹叶 + 云纹 + 哑光（新中式）

## 六、图案 / 纹样

波点、格纹、粗花呢、蕾丝、豹纹、条纹、大理石、贝壳纹、树叶、雪花、姜饼人、竹叶、水墨、云纹、星轨、极光、渐变棋盘、抽象线条、手绘小花、字母、数字。

## 七、风格（20+）

静奢、韩系清透、秀场、未来感、浪漫柔美、甜酷、极简、Y2K、蝴蝶结少女、老钱风、多巴胺、莫兰迪、新中式、国风、非遗、辣妹、欧美、复古、暗黑、昭和、芭蕾核、松弛感、艺术感、老钱运动。

## 八、场景 × 人群

**场景**：通勤、约会、婚礼、宴会、度假、日常、节日（圣诞/新年/生日/情人节）、面试、拍照、送礼、居家。
**人群**：学生、职场、新娘、宝妈、时尚博主、男性、长辈、辣妹、二次元。

## 九、视觉复杂度与克制

```
视觉复杂度 = 颜色复杂度 + 图案复杂度 + 饰品复杂度 + 材质复杂度 + 光泽复杂度
```

任两个维度拉满时必须压低其他维度：
- 已用「猫眼 + 晕染 + 手绘」→ 饰品只留 1 枚，颜色收敛到 2 色。
- 已用「大钻 + 亮片」→ 光泽降到哑光或柔雾。
- 「纯色 + 透色底」时可放宽，用一件饰品做唯一视觉重点。

## 十、物理描述替代形容词

| 禁用 | 替换为 |
|---|---|
| 漂亮 / 高级 | 低饱和配色 + 大面积留白 + 单点高光 |
| 高清 / 精致 | 甲面边缘 0.5mm 透明包边、焦平面完全覆盖所有甲片 |
| 闪 | 碎钻覆盖甲面约 10% 面积、丝绒猫眼柔光带 |
| 有质感 | 甲面呈玻璃光泽，可见微小镜面高光点 |
| 复杂 / 丰富 | 甲面含 A+B+C 三层可见层次 |

## 十一、Negative 清单

```text
多余手指、多余或缺失甲片、甲片数量错误、变形甲片、甲型比例被拉伸、
饰品错位或悬浮、饰品尺寸失比例、塑料感反光、过曝高光、颜色溢出、
边缘锯齿、杂乱背景、环境色污染、文字、水印、logo、
非参考图中的元素、过度堆饰、设计混乱、指甲长在指甲外
```
