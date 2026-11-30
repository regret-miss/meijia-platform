# 湖湘非遗 AI 定制穿戴甲平台 3D 与试戴开发设计（路线图主案）

**版本：** V2.1
**方案状态：** 以"静态展示 → 手部试戴"五阶段路线图为主案；已落地代码直接复用为阶段 0 基础，方案中已被现状覆盖的步骤标注【替换】
**编制日期：** 2026 年 9 月 16 日
**目标读者：** 后端、前端、3D 技术美术
**文档性质：** 路线图主案 + 已有基础与代码审查 + 真实感参数底座

---

## 1. 核心思路与需求约束

**核心思路：** Three.js 作为唯一 3D 渲染核心，MediaPipe 做手部追踪，开源模型做指甲分割，Spring Boot 做业务底座，LangChain4j 做智能交互。**2D 静态试戴作为快速验证和降级方案，3D 实时试戴作为最终高质量目标。**

| 需求约束 | 落实方式 |
| --- | --- |
| 不想付钱 | 全部走免费：Roboflow 免费 API 起步、开源模型自部署、Tripo Hero 默认关闭（Quick/Relief 路径免费）、chromaTip 木兰许可直接魔改 |
| Java + Spring Boot + LangChain4j 后端 | 复用现有 ruoyi-nail 体验链路；LangChain4j 按项目既有 BuiltinToolRegistry 约定接入 |
| 前端网页 | H5 优先；小程序端不做实时 AR，仅跳 WebView 外链 H5 |
| 2D 和 3D 都要 | 3D 立体展示已就位（阶段 0）；2D 照片试戴为阶段 5 |
| 追求高质量真实感 | MeshPhysicalMaterial 清漆/虹彩 + 自研 PBR 贴图管线（§6） |
| AI 不做业务写入（项目硬约束） | LangChain4j 工具只读（查/推荐/返回链接），创建任务由用户点击 |

**展示边界：** 3D/试戴只产生视觉预览，不产生毫米尺寸承诺，不改变订单、支付、履约状态。免责声明（`3D 模型仅用于视觉体验，不代表实物尺寸或生产结构`）内置于 Viewer Manifest，前端必须展示。

## 2. 阶段 0：已有基础（2026-09-16 审查确认，直接复用不重建）

```text
packages/nail-viewer/                      @nail/experience-viewer（独立 npm 包，框架无关）
├─ index.ts        NailViewer：Three.js 运行时（orbit/体感/WebXR、KTX2+Meshopt、
│                  SHA-256/大小/格式三重校验、STANDARD/LITE 双档、贴图与质感接口、完整 dispose）
├─ types.ts        Manifest 契约、12 种甲型常量（6 形 × 短中长）、deviceQuality 降级
└─ orientation.ts  体感旋转（iOS 权限/基线校准/无数据回退）

ruoyi-ai-main/ruoyi-modules/ruoyi-nail/.../experience/   后端 10 个类
│  ExperienceService（幂等/授权/Manifest/审核/重试）ExperienceWorker（1.5s 轮询+2 并发状态机）
│  TripoProvider（图生 3D，SSRF 防护）ExperienceAssetBuilder（Node 管线调用+OSS+完整性校验）
│  + Repository/Types/Configuration/MergeGuard + 消费者/管理端两个 Controller
│  数据库 V043：nail_experience_3d_task/asset/event/audit/design_grant/artifact

ruoyi-ai-main/tools/nail-experience-worker/   Node.js 资产管线
│  pipeline.mjs（gltf-transform：简化/压缩/KTX2/输出回读校验）
│  geometry.mjs（12 种甲型参数化底模）materials.mjs（前景提取 + 5 种材质贴图生成）

ruoyi-admin-web/apps/web-antd/src/views/nail/experience/   管理端任务列表 + 3D 审核预览
ruoyi-consumer-uniapp/src/pages-sub/experience/            消费者端任务页（3D 外链查看，未内嵌）
```

### 2.1 对原方案的三个【替换】决定

| 原方案步骤 | 现状 | 替换做法 |
| --- | --- | --- |
| 新建 React + TypeScript + Vite 项目 | viewer 包 + Vue3 前端已集成 | **不新建**；AR demo 用独立 H5 页（或 web-antd 加 demo 路由），复用 viewer |
| Meshy.ai 下载指甲模型 | geometry.mjs 已参数化 12 种甲型 | **跳过**；外部模型 UV/命名对不上 NailSurface 贴图契约 |
| Spring Boot 新建 /api/nail-skus | /open/nail/experience-3d-* 全套已有（幂等/限流/授权） | **跳过**，直接复用扩展 |

### 2.2 代码审查结论

做得好：请求幂等（X-Request-Id+哈希+租户锁）、任务租约认领、错误码白名单脱敏、资产三重校验（sha256/大小/输出回读）、SSRF 防护（HTTPS/443/主机白名单/私网过滤）、Hero 防重复扣费检查点、失败清理。**无阻断性问题。**

待修问题（展示级，小改动）：

| # | 位置 | 问题 |
| --- | --- | --- |
| 1 | nail-viewer index.ts | `preserveDrawingBuffer: true` 常开是多余开销（screenshot 已主动重渲染），可移除 |
| 2 | nail-viewer read() | GLB JSON `JSON.parse` 无包裹，坏文件抛英文原始错误 |
| 3 | viewer.vue | 丢弃了 viewer.load() 抛出的具体失败原因，只显泛化文案 |
| 4 | 前端+管线 | `NailSurface` 契约两处字符串硬编码，无常量共享 |
| 5 | ExperienceAssetBuilder | TRIPO_ORIGINAL/height/poster 上传后不在失败回滚清单（孤儿对象靠存储生命周期，可接受） |
| 6 | viewer.vue / uniapp | Viewer 的 setFinish/texture/体感/XR/截图能力未接 UI；消费者端仅外链——这正是后续阶段要接的 |

## 3. 总体技术架构

```text
┌─ 前端（浏览器 H5）────────────────────────────────────────┐
│ 3D 渲染    Three.js（NailViewer 已就位 ✅）                 │
│ 手部追踪   MediaPipe Hands，21 个 3D 关键点（阶段 1 🆕）    │
│ 指甲分割   Roboflow 免费 API → 自部署 U-Net（阶段 2 🆕）     │
│ 真实感     MeshPhysicalMaterial 清漆/虹彩（阶段 3 🆕）      │
├─ 后端（Java）─────────────────────────────────────────────┤
│ Spring Boot 业务底座：ruoyi-nail 体验链路已就位 ✅           │
│ LangChain4j 智能调度：只读工具（阶段 4 🆕）                  │
├─ AI 推理（按需）──────────────────────────────────────────┤
│ Python FastAPI：分割自部署 / 2D 生成式（阶段 2、5 🆕）       │
└───────────────────────────────────────────────────────────┘
```

分层要点：Spring Boot 是鉴权、任务、资产事实源；FastAPI 只做无状态推理；前端 Web Worker 跑分割推理（如走设备端）；WebSocket 仅在浏览器算力不足时作为后端分割的备用通道。

## 4. 五阶段路线图（主案）

### 阶段 1：跑通基础数据流（1 周内，零成本）

**目标：** 证明"手部追踪 → 3D 渲染"在浏览器端实时跑通。

**做法：**
1. 【替换】不新建 React 项目——起一个独立 H5 demo 页（Vite 单页即可，不进管理端），引入 `@mediapipe/tasks-vision` 与 `@nail/experience-viewer`。
2. 打开摄像头，Three.js 渲染一个小球跟随指尖移动。
3. 小球换成现有甲片 GLB：21 关键点定中心/旋转/宽高，材质沿用 §6.2 预设。

**关键坑：** 强制 MediaPipe 使用 **CPU delegate**，GPU 让给 Three.js，避免 WebGL 上下文冲突。

**成本：** 零。

### 阶段 2：引入指甲分割模型（1-2 周，免费额度内）

**目标：** 边缘"严丝合缝"，告别廉价贴图感。

**做法：**
1. MediaPipe 21 关键点算指尖包围盒，裁剪指尖局部图像。
2. 局部图传 Roboflow `FingernailSegment` 或 `DigiManiSeg` 免费 API，返回指甲 mask。
3. mask 作为 Alpha 贴图，裁剪/遮罩 Three.js 甲片模型边缘。
4. 对关键点与 mask 做 **One Euro Filter** 平滑，防甲片"漂浮"。

**自部署选型**（免费额度用尽或要低延迟时，部署到 FastAPI，与原方案"后续优化"一致）：

| 模型 | 说明 |
| --- | --- |
| **Hiep25/Nail-segmentation-pytorch（U-Net）** | **定选**：PyTorch，Dice≈92%（最高 96%），轻量易部署 |
| SwinUNet / DeepNAPS | 仅备选参考：U-Net 实测不达标时再评估，不提前投入 |

注：FingernailSegment 仅约 115 张训练图（CC BY 4.0），演示够用、复杂手型泛化有限。

### 阶段 3：打磨 3D 真实感（2-3 周，零成本）

**目标：** 高光、猫眼、镭射感。

**做法：**
1. 【替换】不用 Meshy.ai——直接用自研 12 种甲型 GLB（阶段 0）。
2. Three.js 侧把 `NailSurface` 材质升级为 `MeshPhysicalMaterial`：开启 `clearcoat`（清漆层）+ `clearcoatRoughness` 模拟甲油封层光泽；开启 `iridescence`（虹彩）模拟猫眼/镭射物理变色；`roughness`/`metalness` 匹配甲油质感。
3. 前端把 `setFinish`（已有接口）接成 UI 旋钮，与 §6.2 五种预设联动。

**成本：** 零，纯前端运行时增强，不写回 GLB，Manifest 不变。

### 阶段 4：接入后端与智能调度（持续迭代，零成本）

**目标：** Java 栈接入 + 自然语言交互。

**做法：**
1. 【替换】不新建 /api/nail-skus——复用 §7.2 现有接口（设计列表/任务创建/Manifest）。
2. 浏览器算力不足时，WebSocket 把裁剪指尖图发后端 FastAPI 算 mask 回传（备选架构，阶段 2 遇墙再切）。
3. LangChain4j 定义只读 `@Tool`：查设计、查任务进度、按材质/甲型推荐并返回 viewer-manifest 链接（如"我想试粉色的猫眼"→推荐+链接）。**创建任务由用户点击完成**（AI 不做业务写入）；工具经 BuiltinToolRegistry 按字符串名注册，不 import nail 模块类，避免循环依赖。

### 阶段 5：2D 静态试戴补充（1 周内，降级方案与 MVP）

**目标：** 低端设备降级 + 快速验证需求。

**做法：**
1. 【替换】不从 JavaCV 自研——**优先魔改开源 chromaTip**（木兰宽松许可、免费商用，生成式 AI 穿戴合成）。
2. 用户上传手部照片 → 合成 → 返回效果图。
3. "野图"（复杂背景）单独走生成式路线；实时管线只服务可控拍摄。
4. 与阶段 1-3 联动：低端设备/低帧率自动降级到 2D 模式。

**成本：** 零～低（生成式 API 若需付费，先用免费额度）。

## 5. 关键避坑指南

原方案 4 条 + 项目特有 4 条：

| 坑 | 对策 |
| --- | --- |
| 性能瓶颈：MediaPipe 15-20ms + 分割 20-30ms + Three.js 5-8ms 易掉帧 | 低端设备自动降级"上传照片→2D 渲染"模式（阶段 5）；持续低于 20 FPS 引导降级 |
| 指甲边缘"漂浮"：mask 抖动 | 关键点与 mask 做 One Euro Filter 平滑 |
| "野图"兼容性：复杂背景实时管线易失效 | 野图走 chromaTip 生成式路线（静态但质量高） |
| engie-main 不是引擎 | 仅作 React+Three.js 集成参考；本项目 Vue 栈且渲染核心已自研，不引入其代码 |
| WebGL 上下文数量（项目特有） | 浏览器通常上限 8-16 个；MediaPipe 与 Three.js 各占一个，视频帧经 2D canvas 桥接，勿叠加第三个 |
| 小程序端不跑 AR（项目特有） | ruoyi-consumer-uniapp 不引入 MediaPipe/ONNX；AR 仅 H5，小程序 WebView 外链 |
| 3D 手部重建研究（Hand3R/HaMeR） | 观察项不排期：浏览器端实时运行尚不成熟 |
| 引擎选型（Zephyr3D 等） | 不采用：渲染核心已自研（NailViewer），不引入双引擎 |

## 6. 展示效果基础（真实感参数底座，服务阶段 3）

### 6.1 资产来源与双档

| 资产类型 | 来源 | 审核 | 用途 |
| --- | --- | --- | --- |
| QUICK_TEXTURED | 参数化底模+设计图贴图（自动） | 自动通过 | 秒级基础立体展示 |
| RELIEF_ENHANCED | 叠加法线/高度浮雕 | 人工审核 | 雕刻感效果 |
| TRIPO_HERO | Tripo 图生 3D（计费，默认关） | 人工审核 | 旗舰真实感；原始结果先存 TRIPO_ORIGINAL 防丢 |
| FIXED_FALLBACK | 兜底 | — | Hero 失败保留 Quick |

双档：standard（2048 贴图/2 万面/8MB）、lite（1024/5 千/3MB），`deviceQuality()` 自动选择。

### 6.2 材质预设（管线与前端 setFinish 同参数源）

| 预设 | roughness | metallic | 观感 |
| --- | --- | --- | --- |
| GLOSS 亮面 | 0.32 | 0 | 甲油光亮 |
| MATTE 磨砂 | 0.68 | 0 | 磨砂豆沙 |
| GOLD 金属 | 0.24 | 0.8 | 金属墨/镜面铬 |
| GLITTER 闪粉 | 0.28 | 0.4 | 半金属闪烁 |
| RELIEF 浮雕 | 0.36 | 0.05 | 配法线图呈现雕花 |

贴图管线：设计图（sha256 校验）→ 前景提取（四角背景色+洪泛填充，多主体拒收 SOURCE_REQUIRES_REVIEW）→ front UV 投影（2px bleed）→ base color + PBR 参数；RELIEF 再生成法线/粗糙度扰动/高度图。渲染侧 ACES Filmic（曝光 0.88）+ RoomEnvironment PMREM + 平行光/半球光。

### 6.3 Viewer 已有能力（阶段 1/3 只需调用，不需重写）

轨道旋转/缩放、自动旋转、体感（含 iOS 权限）、WebXR（配置开关）、`setFinish(roughness,metallic)`、`texture(url)` 换贴图、`screenshot()`、STANDARD→LITE 自动回退、三重资产校验、页面隐藏暂停、完整 dispose、WebGL 上下文丢失兜底。**当前闲置未接 UI：setFinish/texture/体感/XR/截图——阶段 3 接上即可。**

## 7. 后端任务链与 API 复用清单（服务阶段 4）

### 7.1 任务状态机

```text
QUICK_BUILDING → QUICK_READY ──(QUICK 或 AUTO+GLOSS/MATTE)──→ PUBLISHED
                     ├─(AUTO+金属/闪粉/浮雕 或 RELIEF)→ ENHANCEMENT_QUEUED → 管线生成 → REVIEW_PENDING
                     └─(HERO)→ checkpointSubmit → ENHANCEMENT_RUNNING/DOWNLOADING → REVIEW_PENDING
REVIEW_PENDING → 通过 → PUBLISHED；驳回 → FALLBACK_READY（保留 Quick，可 retry ≤ max-retries）
无 Quick 资产的失败 → FAILED_FINAL
```

策略：QUICK 只要快速版；AUTO 按材质自动决定；HERO 强制 Tripo（同设计仅一次，防重复扣费）。

### 7.2 端点

```text
消费者 /open/nail（@SaIgnore，会话解析身份）
GET  experience-3d-designs                        GET/POST experience-3d-tasks
GET  experience-3d-tasks/{id}                     POST experience-3d-tasks/{id}/retry
GET  experience-3d-assets/{id}/viewer-manifest    POST experience-3d-assets/{id}/events

管理端 /nail/experience-3d（权限 nail:experience:list/create/review）
designs / tasks / tasks/{id} / retry / viewer-manifest / review-manifest（PENDING 可见）
tasks/{id}/assets / assets/{id}/review / tasks/{id}/audit / statistics / designs/{id}/customers/{consumer}
```

创建任务携带 `X-Request-Id`（幂等），写接口有 IP 限流。

### 7.3 配置（nail.experience3d.*）

| 键 | 默认 | 说明 |
| --- | --- | --- |
| enabled | false | 总开关 |
| tripo-enabled / tripo-api-key / tripo-model-version | false / — / P1-20260311 | Hero 路径；演示保持关闭 |
| webxr-enabled / ktx2 | true / false | XR 开关；KTX2 需装 basis 转码器 |
| worker-script / node-executable | 管线路径 / node | Node 管线入口 |
| timeout-seconds / poll-ms | 120 / 1500 | 任务超时与轮询 |
| max-active-per-tenant / max-retries | 3 / 1 | 并发与重试上限 |

### 7.4 Viewer Manifest 契约（packages/nail-viewer/src/types.ts）

```ts
export interface ViewerManifest {
  schemaVersion: string;
  assetId: string;
  assetType: 'QUICK_TEXTURED' | 'RELIEF_ENHANCED' | 'TRIPO_HERO' | 'FIXED_FALLBACK';
  standard: AssetResource;   // {url, bytes, sha256, ...}
  lite: AssetResource;
  posterUrl: string;
  disclaimer: string;
  modes: { orbit: boolean; gyro: boolean; webxr: boolean };
}
```

服务端组装 Manifest 时才把 objectKey 换成短期签名 URL，前端不接触存储键。

## 8. 明天就可以开始的行动清单

1. **修小问题**：审查 #1/#2/#3（preserveDrawingBuffer、JSON.parse 包裹、错误文案透出），半天内完成。
2. **跑 Demo**：独立 H5 页引入 MediaPipe Hands（CPU delegate）+ viewer，实现"手指移动，小球跟随"。
3. **调材质**：`NailSurface` 换 `MeshPhysicalMaterial`，手动调 `clearcoat`/`iridescence`，感受真实感变化；顺手把 setFinish 接成 UI。
4. **接 API**：注册 Roboflow 拿 key，写测试脚本验证一张手部照片能返回指甲 mask。

遇到 MediaPipe 与 Three.js 集成的具体报错或冲突，把代码发出来即可定位。

## 9. 文档依据

- 已有基础与审查事实来自 2026-09-16 代码审查：`packages/nail-viewer/src/{index,types,orientation}.ts`、`ruoyi-nail/experience` 10 个类、`tools/nail-experience-worker` 管线、`ruoyi-admin-web/.../nail/experience`、`ruoyi-consumer-uniapp/src/pages-sub/experience`、`docs/script/sql/nail/V043__experience_3d.sql`。
- 路线图主体来自需求方确认的"零成本五阶段方案"（Three.js/MediaPipe/Roboflow/Spring Boot/LangChain4j/chromaTip），【替换】条目为结合仓库现状的落地修正。
- V1.0（生产级全量：AR+生产件+模型训练）与 V2.0（展示级、现有代码为主）为本版前身；生产件与模型训练内容在两版中均已剥离，未来另行立项。
