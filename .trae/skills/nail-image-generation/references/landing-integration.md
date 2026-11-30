# 落地集成

## 一、端到端链路

```
需求/参考图
   ↓ ① 归一化：填 8 字段（甲型/长度/主色/工艺/饰品/分布/风格/禁忌）
   ↓ ② 选模式：TEXT_TO_IMAGE | IMAGE_TO_IMAGE | LOCAL_EDIT
   ↓ ③ 编译六段式（见 prompt-templates.md，或直接取 style-library.md 的成品）
   ↓ ④ 组装参数（size / seed / thinking / prompt_optimization / referenceImages）
   ↓ ⑤ POST {baseUrl}/images/generations
   ↓ ⑥ 解析 b64_json 或 url → 落盘
   ↓ ⑦ 质检（第八节清单）→ 通过则归档，不通过则单变量迭代一轮
```

## 二、三种模式的完整请求

### 模式 A · 文生图

```json
{
  "model": "doubao-seedream-5-0-pro-260628",
  "prompt": "【交付物】10枚独立美甲甲片，整齐排列在纯白摄影背景上，商业产品目录图，无手部出镜。【主体与构图】短杏仁甲型，2排x5枚，枚间间隔均匀，正面俯视机位，焦平面完全覆盖所有甲片。【材质与工艺】半透明冰透裸粉底色，甲面玻璃光泽；拇指与无名指奶油晕染，其余纯色；每枚边缘0.5mm透明包边。【光影】softbox正上方大面积顶光，每枚甲片有微小高光反射点，无硬阴影，无环境色污染。【约束条件】禁止手指、禁止多余或缺失甲片、禁止改变甲型比例、禁止文字与水印。【画布与风格】商业美妆产品摄影，NailPro杂志内页质感。",
  "size": "2048x2048",
  "response_format": "b64_json",
  "seed": 42,
  "watermark": false,
  "prompt_optimization": "standard",
  "thinking": true
}
```

### 模式 B · 图生图（参考图改款）

```json
{
  "model": "doubao-seedream-5-0-pro-260628",
  "prompt": "参考原图，保留原款约70%，只改客户指定的30%。保留：颜色体系、甲型、长度、构图、其他饰品、整体风格。修改：把蝴蝶结替换为猫耳造型，颜色与第1枚底色一致（冰透裸粉）。【约束条件】除上述修改外禁止改动任何其他元素。【画布与风格】与参考图一致的商品图质感。",
  "size": "2048x2048",
  "response_format": "b64_json",
  "seed": 42,
  "watermark": false,
  "prompt_optimization": "standard",
  "thinking": true,
  "referenceImages": ["https://cdn.example.com/design/round-1.png"]
}
```

### 模式 C · 局部编辑（BBox）

```json
{
  "model": "doubao-seedream-5-0-pro-260628",
  "prompt": "参考原图。仅修改 <bbox>0.42 0.18 0.58 0.52</bbox> 区域的甲片。将该区域甲片从当前设计替换为奶白底加一颗3mm银色珍珠（甲面中心偏右）；底色与工艺与原图第4枚保持一致。保持不变：原图所有其他区域——包括其他甲片的底色、工艺、饰品、排列方式、光影——完全保留，不做任何改动。【约束条件】禁止改动框外任何细节，禁止整体重新构图。",
  "size": "2048x2048",
  "response_format": "b64_json",
  "seed": 42,
  "watermark": false,
  "prompt_optimization": "standard",
  "thinking": true,
  "referenceImages": ["https://cdn.example.com/design/round-2.png"]
}
```

## 三、响应解析

```jsonc
// 成功（两种 payload 都要兼容）
{ "data": [ { "b64_json": "iVBORw0KGgo..." } ] }
{ "data": [ { "url": "https://..." } ] }

// 失败（错误体在顶层 error）
{ "error": { "code": "InvalidParameter", "message": "..." } }
```

解析规则：

1. `error.message` 非空 → 抛 `ProviderUnavailable`，带上 `code` 便于定位。
2. `data` 为空 → 报「未返回图像」。
3. `data[0].b64_json` 优先；否则取 `data[0].url` 下载。
4. 下载/解码后探测 MIME（PNG 魔数 `89 50 4E 47`，JPEG `FF D8 FF`），失败即报错。
5. 宽高解析失败不阻塞，回退 0 并记录。

## 四、与 `CreationPromptCompiler` 的字段映射

现有方法签名：
`compile(modelCode, creativeMode, userPrompt, hasReference, referenceStrategy, nailShape, finish, designStyle, layoutStyle, trendPreset, colorPalette)`

| 六段式段 | 现有输入 | 现状 | 改造点 |
|---|---|---|---|
| 【交付物】 | `creativeMode` | 已有三档（DESIGN_BOARD / ON_HAND / SINGLE_NAIL） | 补齐「电商主图拼版」第四档 |
| 【主体与构图】 | `nailShape` + `aspectRatio` + `resolution` | 甲型已英文化；排列未声明几排几列 | 新增「布局声明」：逐格定义 + 2排x5枚 |
| 【材质与工艺】 | `finish` + `colorPalette` + `layoutStyle` + `trendPreset` + `userPrompt` | 已按段拼接，顺序合理 | 补 `finish` 子类（猫眼 6 子类等）与「每指差异」 |
| 【光影】 | 无（当前在 closing 里按 Profile 段） | 已有 | 独立成段，允许客户覆盖（柔光/硬光/侧光） |
| 【约束条件】 | `hasReference` + `referenceStrategy` | 只有整图语义（REINTERPRET / KEEP_*） | **新增 BBox 局部编辑**与显式 Negative 常量 |
| 【画布与风格】 | `resolution` + Profile | 已有 | 补「对标杂志/画册」锚点 |

### 现存缺口（要落地必须先补）

1. `GenerationCommand` 没有参考图字段 → 图生图实际未通，需加 `referenceImageUrls`。
2. `VolcengineImageProvider` 只发 `/images/generations` 且不带参考图 → 需支持 `referenceImages`。
3. 无 BBox 局部编辑路径 → 需在 prompt 中支持 `<bbox>` 且调用方传参考图。
4. `CreationProperties.promptTemplateVersion` 需随模板升级（如 `nail-designer-v4`），便于回溯出图版本。

## 五、落地方案（把六段式固化进后端）

1. 新增强类型 `CreationPromptTemplate`：把六段式拆成 6 个 `REQUIRED` 槽位与常量段（光影/约束/画布各一份默认），`compile()` 改为按槽位填充。
2. 词表外置为 `enum`（甲型/工艺/风格/布局/趋势），与前端 `options.ts` 同值，避免两边漂移。
3. 新增 `promptTemplateVersion` 与 `structuredInputHash`：同一结构化输入 + 同一模板版本 → 同一 prompt，保证可复现。
4. 输出落库时同时存 `promptRaw` / `promptCompiled` / `referenceStrategy` / `bbox` / `seed`，为迭代追溯提供依据。

## 六、端到端脚本（PowerShell）

```powershell
param(
  [string]$ApiKey = $env:ARK_API_KEY,
  [string]$BaseUrl = 'https://ark.cn-beijing.volces.com/api/v3',
  [string]$PromptFile = '.\prompt.txt',
  [string]$OutFile = '.\out.png',
  [int]$Seed = 42,
  [string]$RefImage = ''
)
$body = @{
  model = 'doubao-seedream-5-0-pro-260628'
  prompt = (Get-Content -Raw -Encoding UTF8 $PromptFile)
  size = '2048x2048'
  response_format = 'b64_json'
  seed = $Seed
  watermark = $false
  prompt_optimization = 'standard'
  thinking = $true
}
if ($RefImage) { $body.referenceImages = @($RefImage) }
$json = $body | ConvertTo-Json -Depth 5
$resp = Invoke-RestMethod -Method Post -Uri "$BaseUrl/images/generations" `
  -Headers @{ Authorization = "Bearer $ApiKey" } -ContentType 'application/json' -Body $json
if ($resp.error) { throw "生成失败: $($resp.error.code) $($resp.error.message)" }
$b64 = $resp.data[0].b64_json
if ($b64) {
  [IO.File]::WriteAllBytes($OutFile, [Convert]::FromBase64String($b64))
} elseif ($resp.data[0].url) {
  Invoke-WebRequest -Uri $resp.data[0].url -OutFile $OutFile
} else { throw '未返回图像' }
Write-Host "已保存: $OutFile"
```

## 七、迭代记录格式

每轮归档一份 JSON，串成可回溯链：

```json
{
  "caseId": "NA-2026-1009-001",
  "round": 2,
  "mode": "LOCAL_EDIT",
  "seed": 42,
  "referenceImages": ["round-1.png"],
  "bbox": [0.42, 0.18, 0.58, 0.52],
  "changedVariable": "decoration",
  "preserved": ["base color", "nail shape", "length", "other nails", "lighting"],
  "prompt": "……",
  "output": "round-2.png",
  "verdict": "PASS"
}
```

## 八、出图质检清单（每张过一遍）

- [ ] 甲片数量正确（10 枚 / 指定数量），无多余或缺失
- [ ] 甲型与长度与设定一致，比例未被拉伸
- [ ] 每枚底色/工艺与逐格声明一致
- [ ] 饰品尺寸与位置符合声明，无悬浮或穿模
- [ ] 光影方向一致，无硬阴影/过曝/环境色污染
- [ ] 无文字、水印、logo、非参考图元素
- [ ] 局部编辑轮：框外区域与参考图逐枚比对，无意外改动
- [ ] 商用检查：不侵犯参考图版权，文化元素已授权
