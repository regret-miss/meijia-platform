# 湖湘非遗 AI 定制穿戴甲平台 - AI 虚拟试戴可行性评估与实施计划

**版本：** V1.1（并入《指甲尺寸精准测量方案评估》V2.2 → §8，测量列为阶段 6）
**编制日期：** 2026 年 9 月 16 日（V1.1 更新：2026 年 9 月 18 日）
**方案性质：** 原始试戴路线图（Three.js + MediaPipe + 指甲分割 + LangChain4j + 2D 降级）的联网核实、可行性评估与落地修正
**上游文档：** 《3D 与 AR 代码开发设计》V2.0 第 7 章（二期路线）
**目标读者：** 后端、前端、3D 技术美术
**约束前提：** 不想付钱（零成本起步）、Java + Spring Boot + LangChain4j 后端、前端网页、2D 与 3D 都要、追求高质量真实感

---

## 1. 结论先行

**方案总体可行，但原路线图存在一处致命额度漏洞和三处与仓库现状冲突，必须修正后执行。**

| 判定 | 结论 |
| --- | --- |
| 3D 实时试戴（浏览器端） | ✅ **可行，且真正零成本**。渲染、追踪全部消耗用户设备算力，服务器零负载。桌面/旗舰机 30fps 可达，中低端机需降级 |
| 3D 真实感（猫眼/镭射/清漆） | ✅ **可行**。Three.js `MeshPhysicalMaterial` 官方内置 `clearcoat`/`iridescence`，当前依赖 three 0.181.2 全部支持 |
| 指甲分割 | ⚠️ **有条件可行**。原方案"每帧调 Roboflow 免费 API"不可行（免费额度仅 15 credits/月 ≈ 1.5 万次推理，实时 15fps 约 **16 分钟耗尽**）。必须改为：低频分割 + 关键点传播 mask，或本地轻量模型，或后端自部署 |
| 2D 生成式试戴（chromaTip 式） | ⚠️ **有条件可行**。项目真实存在（Gitee），但依赖 ComfyUI + GPU，"零成本"不成立；许可证需核实。优先复用本仓库已有 AI 创作图生图链路 |
| LangChain4j 智能调度 | ✅ **可行**。复用现有 reception agent + BuiltinToolRegistry 模式，工具只读，遵守"AI 不做业务写入"红线 |
| 指甲尺寸精准测量（V1.1 并入，阶段 6） | ✅ **成立**。RF-DETR-Seg（Apache 2.0）+ A4 标定 + 三端三模式（快速/高精度/手动校准）；工程目标 **±1mm**（视差上限，±0.5mm 不承诺）；与试戴共享 ORT Java 运行时与后端 BFF，详见 §8 |
| 新建 React 项目 / 引入 engie-main / 另建后端 | ❌ **不采纳**。渲染核心 `@nail/experience-viewer` 已自研，前端是 Vue 栈，后端 ruoyi-ai 已具备全部 BFF 能力 |

**一句话总路线：先做 3D 静态展示真实感增强（0 成本、3 天见效）→ 再做浏览器 3D 实时试戴（0 成本、核心投入）→ 分割用"低频云 API/本地模型"混合策略 → 2D 生成式试戴作为野图兜底与降级 MVP → LangChain4j 只读工具串联全程 → 阶段 6 并入指甲尺寸精准测量（RF-DETR-Seg + 三端三模式，§8）。**

---

## 2. 逐项可行性评估（2026-09 联网核实）

### 2.1 手部追踪：MediaPipe Hands ✅

**核实结论：可行，性能有官方背书，但同步调用会阻塞主线程。**

- 官方 Web 端方案为 `@mediapipe/tasks-vision` npm 包 + `hand_landmarker.task` 模型（约 7.8MB），输出 21 个 3D 关键点 + 左右手判定 + 世界坐标。
- 官方基准（Pixel 6，2026-04 更新）：**HandLandmarker (full) CPU 17.12ms / GPU 12.27ms**。学界实测：笔记本 CPU 25–35ms/帧，端到端 28–30 FPS，关节平均误差约 6.1mm——对"甲片贴合手指"这一精度要求足够（甲片定位误差容忍度远大于 6mm）。
- 浏览器兼容：WebGL GPU delegate 支持 Chrome/Edge 80+、Firefox 75+、Safari 14+；`delegate: 'CPU'` 可强制回退。
- **关键坑（官方文档明示）**：`detectForVideo()` 是**同步调用，阻塞 UI 线程**。必须走 `LIVE_STREAM` 模式 + `resultListener` 异步回调，或放入 Web Worker。
- **CPU delegate 的正确理由**：不是"GPU 被 Three.js 占用"（两者各建独立 WebGL 上下文，可以共存），而是**稳定性**——MediaPipe 与 Three.js 各持一个 WebGL 上下文时存在上下文丢失与性能争抢风险，CPU delegate 17ms 在旗舰机可接受，代价是中低端手机变慢（见 §2.6 降级策略）。

**可行性判定：核心依赖 Google 维护、免费、离线运行、模型体积小。完全可行。**

### 2.2 3D 渲染与真实感：Three.js PBR ✅

**核实结论：可行，所需材质特性全部为官方内置，无需任何付费资产。**

- Three.js 官方文档确认 `MeshPhysicalMaterial` 内置：`clearcoat`（清漆层，模拟甲油封层的湿润高光）、`clearcoatRoughness`、`iridescence` / `iridescenceIOR` / `iridescenceThicknessRange`（虹彩，模拟猫眼/镭射变色）、`anisotropy`（拉丝金属）、`transmission`（透甲质感）。
- 本仓库 `packages/nail-viewer` 依赖 three 0.181.2（peer `>=0.180 <0.190`），上述特性全部可用。
- **官方性能提示**：MeshPhysicalMaterial 逐像素开销高于其它材质，每开启一项特性增加一份开销，且**必须搭配环境贴图**（本项目 NailViewer 已有 `RoomEnvironment` PMREM 环境光，条件已满足）。
- 猫眼石效果建议参数起点：`iridescence: 1.0, iridescenceIOR: 1.3~1.5, iridescenceThicknessRange: [100, 400]`，叠加 `metalness: 0.6~0.8`；镭射提高 thickness range 上限至 600+。
- **演示级 vs 生产级的差距（要有预期）**：`iridescence` 是薄膜干涉的**程序化光学近似**，能骗过眼睛，Demo 够用；但真猫眼甲油的"一字高光随方向收束"本质是**各向异性反射**（磁吸颗粒排列），真镭射是实拍级多角碎闪。用户若要求"照片级真实"，需叠加高分辨率实拍 PBR 贴图（法线图、**anisotropy/各向异性贴图**、清漆粗糙度贴图）增强——这属于**素材生产任务**（实拍甲板采样）而非代码问题。阶段 1 按演示级交付即可，生产级贴图采集单列素材任务。

**与仓库现状的衔接**：NailViewer 当前用 `MeshStandardMaterial`，升级为 `MeshPhysicalMaterial` 属于**纯前端运行时增强**，不写回 GLB，Manifest 契约无需变更；5 种质感预设（GLOSS/MATTE/GOLD/GLITTER/RELIEF）参数可直接映射为 Physical 材质预设。

**可行性判定：完全可行，改动集中在 `packages/nail-viewer/src/index.ts` 一处材质工厂。**

### 2.3 指甲分割 ⚠️（原方案最大漏洞所在）

**核实结论：技术路线成立，但"实时逐帧调免费云 API"在额度上不成立，必须修正调用策略。**

**额度真相（Roboflow 官方定价页，2026-07 核实）：**
- 免费 Public 计划：**15 credits/月**，2 用户，10 个项目（部分第三方页面写 30 credits，以官方页 15 为准）。
- Serverless Hosted API：1 credit = 1,000 次模型推理 → 免费额度 ≈ **15,000 次推理/月**。
- 实时试戴若每帧调用：15fps × 60s = 900 次/分钟 → **免费额度约 16 分钟用完**。结论：逐帧云分割不可行。

**修正后的三种可行分割策略（按推荐顺序）：**

| 策略 | 做法 | 延迟 | 成本 | 适用 |
| --- | --- | --- | --- | --- |
| S1 低频云分割 + 关键点传播（推荐起步） | 每 300~500ms 取一关键帧调 Roboflow `segment.roboflow.com` 出高精度 mask；中间帧用 MediaPipe 21 关键点的仿射变换**变形传播**上一帧 mask；One Euro Filter 平滑 | 云端往返 100~300ms（异步不阻塞渲染） | 15k 次/月 ≈ 每用户每次试戴约 2 分钟连续使用；可再加用户级限流 | 演示、试点，**零成本** |
| S2 后端自部署 U-Net（**正式上线首选**） | 开源 **Hiep25/Nail-segmentation-pytorch**（U-Net，宣称 Dice≈92%，选型时须在自有手部照片上复现验证）导出 ONNX，**Spring Boot 内嵌 ONNX Runtime（Java API，`com.microsoft.onnxruntime`）推理**，**不建 Python 微服务**；指尖 ROI 小图（≤256px）服务器 CPU 推理约 20~80ms，配合低频调用足够 | 单次 20~80ms（异步，不阻塞渲染） | 零（推理消耗现有后端服务器 CPU） | 正式上线，摆脱云 API 额度依赖 |
| S2b 浏览器本地推理（备选） | 同一份 ONNX 模型走 ONNX Runtime Web (WASM) 在浏览器推理，或转 MediaPipe Image Segmenter 自定义 tflite | 20~50ms（低端机 80ms+） | 零 | 后端负载过高或弱网/离线场景 |
| S3 Python FastAPI 微服务 | 仅当前后处理依赖 Python 生态（复杂增强/色彩管线）才建，Spring Boot HTTP 调用 | 网络往返 + 30ms | 服务器资源 | 兜底，尽量不建 |

- Roboflow Universe 上的 `FingernailSegment`（约 115 张训练图，CC BY 4.0）与 `DigiManiSeg` 可直接托管调用；S1 阶段注意**泛化局限**：深肤色/握拳/侧视角可能失败，失败时回退"纯关键点贴合"（阶段 2 的能力），不中断体验。
- 另有零散公开指甲分割数据集（二值分割、52 张级别）与多个 U-Net 指甲分割开源实现，S2 训练数据可得。
- **注意区分**：学术文献中的"nailfold capillary segmentation"（甲襞毛细血管，医学）不是我们要的"美甲指甲分割"，选型时别拿错数据集。

**可行性判定：修正调用策略后可行；"严丝合缝"的边缘质量取决于 S1→S2 的迭代，一期先接受 90 分边缘。**

### 2.4 2D 生成式试戴（chromaTip 路线）⚠️

**核实结论：项目真实存在、架构可借鉴，但"零成本"不成立，且许可证需核实后再魔改。**

- chromaTip 真实存在：Gitee `qqq219/chroma-tip`（"指尖魔镜"系列开发日记，2026-01 起更新），架构为 **Java 业务基座 + Python FastAPI 算力网关 + ComfyUI 工作流（手部 Mask 分割 + ControlNet 手部结构控制 + IP-Adapter 风格迁移）**，迭代规划含 Java/Python 异构联调、Redis Stream 队列、商业化付费。
- **成本真相**：ComfyUI + ControlNet 推理需要 GPU。零成本选项仅剩：本机显卡跑推理（开发演示可行，线上不可行）或免费 Colab（不稳定、不商用）。**该路线作为"野图兜底"保留，但上线必然产生算力成本。**
- **许可证待核实**："木兰松果许可、免费商用"的说法未能从官方渠道直接核实，魔改前必须先查 Gitee 仓库 LICENSE 原文。
- **更符合本仓库现状的替代**：本系统已有 AI 创作（creation）图生图链路与已接入的图像模型。可复用该链路，以"手部照片 + 已采纳设计图"双图输入做图生图试戴——成本为现有模型 API 调用费（与创作功能同源），不需要另建 Python 服务。
- **零成本兜底**：JavaCV（OpenCV）传统管线做"关键点定位 + 透视变换 + 颜色融合"的 2D 叠加，质量中等但完全免费，可作为最低档降级。

**可行性判定：演示可行；商用前需解决算力成本或许可证问题。排期放在 3D 实时试戴之后。**

### 2.5 智能调度：LangChain4j ✅

- 复用现有 reception agent 与 `BuiltinToolRegistry`（字符串名注册，不 import nail 模块类，避免循环依赖）。
- 工具全部**只读**：`searchNailDesigns(材质, 甲型)`、`getExperienceManifest(assetId)`（返回 viewerLink）、`getMyTryOnTasks()`。
- 用户说"我想试试粉色的猫眼"→ agent 调只读工具检索并**返回试戴链接**，用户**点击**后才进入试戴页。创建 3D 任务、下单等写操作仍由用户手动完成——与既有红线一致。
- 不新建后端：试戴相关 API 挂在 ruoyi-nail 模块下（消费者端 `/open/nail/tryon/*`，管理端 `/nail/tryon/*`），复用既有鉴权/限流/租户体系。

### 2.6 性能预算与降级阶梯（原方案"避坑"的量化版）

**单帧预算（目标 30fps = 33ms）：**

| 环节 | 旗舰/桌面 (CPU delegate) | 中低端手机 | 说明 |
| --- | --- | --- | --- |
| MediaPipe 手部追踪 | ~17ms | 30~60ms | LIVE_STREAM 异步模式 |
| 指甲分割（S1 关键帧/低频） | 摊销 ~2ms | 摊销 ~4ms | 每 300~500ms 一次，其余帧传播 |
| mask 传播 + One Euro Filter | ~1ms | ~2ms | 纯 CPU 仿射变换 |
| Three.js 渲染（单甲片×5指 PBR） | 3~8ms | 8~16ms | Physical 材质比 Standard 略贵 |
| **合计** | **~23-27ms ✅** | **~45-80ms ⚠️** | 低端机达不到 30fps |

**降级阶梯（设备检测 + 运行时帧率监测自动切换）：**

```
L0 3D 实时全功能（PBR + 虹彩 + 分割边缘贴合）
L1 3D 实时（关闭 iridescence/clearcoat，仅 Standard 材质）
L2 3D 定格模式（拍一张照 → 单次分割 + 3D 叠加展示，非实时）
L3 2D 静态试戴（上传/拍摄照片 → 生成式或传统叠加出效果图）
L4 现有 3D 展示（NailViewer 无手模式，已上线）
```

**其他硬约束（继承自上游文档 §7.3）：**
- WebGL 上下文最多两个（MediaPipe 一个 + Three.js 一个），视频帧经 2D canvas 桥接，禁止第三个。
- 小程序端不跑 AR（不引入 MediaPipe/ONNX），试戴仅限 H5；uniapp 小程序内跳 WebView 外链。
- iOS Safari 摄像头需 HTTPS + 用户手势触发；**iOS 微信内置浏览器对 `getUserMedia` 限制较多，不能假设可用**——微信内主路径改为：微信 JSSDK `chooseMedia` 拍照（走 L2 定格 / L3 2D 静态），实时 AR 引导"在浏览器打开"（open in browser）；安卓微信内置浏览器对新版 WebView 放开了 getUserMedia 但机型碎片化，真机清单必须覆盖 iOS 微信 / 安卓微信 / Safari / Chrome 四类。

---

## 3. 原路线图修正对照表

| 原路线图步骤 | 修正 | 理由 |
| --- | --- | --- |
| 新建 React + TypeScript 项目（参考 engie-main） | ❌ 不新建。试戴 H5 页放 ruoyi-admin-web（Vue 栈）或独立轻量 H5，渲染复用 `@nail/experience-viewer` | 渲染核心已自研；engie-main 是 React+Three.js 演示，仅可当阅读材料 |
| Meshy.ai 下载指甲模型 | ❌ 不需要 | `geometry.mjs` 已参数化 12 种甲型并产出 GLB，试戴直接复用 |
| Spring Boot BFF / SKU 接口 | ✅ 保留但**不新建服务** | experience 链路已具备任务/资产/Manifest/审核全套模式，照搬扩展 |
| Python FastAPI 推理微服务 | ⏸ 延后 | 分割先走 S1 低频云 API（零成本、零部署），S2 本地模型也无需 Python；S3 备选才建 |
| Roboflow 免费 API 做实时分割 | ⚠️ 改为低频关键帧调用 + 关键点传播 | 免费额度 15k 次/月，逐帧调用 16 分钟耗尽 |
| 强制 CPU delegate | ✅ 保留，理由修正 | 是稳定性选择（避免 WebGL 上下文争抢），非性能必须 |
| One Euro Filter 防抖 | ✅ 保留 | 关键点与 mask 双侧平滑，消除"漂浮感" |
| chromaTip 魔改做 2D | ⚠️ 降为备选 | 许可证未核实 + 需 GPU；优先复用本仓库 creation 图生图链路 |
| LangChain4j 定义 @Tool | ✅ 保留，只读工具 | 遵守"AI 不做业务写入"红线 |

---

## 4. 分阶段实施计划

### 阶段 1：真实感材质增强（P0，纯前端，零成本，最先做）

> 原路线图"第三阶段"前置。因为它不依赖任何追踪/分割，3 天内可交付，且同时提升现有 3D 展示与未来试戴的观感。

| 任务 | 内容 | 涉及文件 | 验收标准 |
| --- | --- | --- | --- |
| 1.1 | **运行时材质转换**（关键事实：viewer **不创建材质**，NailSurface 材质内嵌于 GLB，且发布物契约保持不动——见 index.ts `texture()` 注释）：`load()` 解析成功后，把 `NailSurface` 的 `MeshStandardMaterial` **就地升级**为 `MeshPhysicalMaterial`（复制 color/map/normalMap/roughness/metalness 后 dispose 旧材质）。Physical 继承 Standard，`texture()`/`setFinish` 既有路径无需改动 | `packages/nail-viewer/src/index.ts` | 5 种质感观感不劣于现状 |
| 1.2 | `types.ts` 导出 `FINISH_PRESETS`（单一参数来源）：GLOSS/MATTE/GOLD/GLITTER/RELIEF 五预设迁移为 Physical 参数；新增 CAT_EYE（`iridescence:1.0, iridescenceIOR:1.4, iridescenceThicknessRange:[100,400], metalness:0.7, roughness:0.15, clearcoat:0.7`）与 LASER（thickness 上调至 [200,600]）；数值与 `materials.mjs PROFILES` 保持同源对齐（上游审查项 #9，防两处漂移） | `packages/nail-viewer/src/types.ts` | 转动模型可见变色，与真猫眼甲油对照达"演示级" |
| 1.3 | `setFinish` **扩参不换签名**：现有 `setFinish(roughness, metallic)`（index.ts:110）已被 viewer.vue 与内部 `texture()` 调用，保持兼容；新增 `setFinishPreset(name)` 应用 clearcoat/iridescence 组；**clearcoat/iridescence 与 0 互跨会改变着色器编译参数（USE_CLEARCOAT/USE_IRIDESCENCE），必须置 `needsUpdate=true`**，纯标量微调则不需要 | 同上 | 亮面出现湿润高光层；预设切换无闪烁/卡顿 |
| 1.4 | 体验页/审核页接质感切换 UI（能力已闲置，见上游文档审查项 #7） | `views/nail/experience/*.vue`、uniapp 体验页 | 用户可实时切换 7 种质感 |
| 1.5 | 性能回归与降级：LITE 档在材质转换时**直接不启用** clearcoat/iridescence（`load(manifest, quality)` 本身已接收 quality 参数，无需渲染循环内判断）；低端机帧率不因 Physical 材质跌破 24fps | — | 中端手机 ≥24fps |

### 阶段 2：手部追踪 + 甲片贴合 Demo（核心投入，零成本）

| 任务 | 内容 | 说明 | 验收标准 |
| --- | --- | --- | --- |
| 2.1 | 新建试戴 H5 页（建议 `ruoyi-admin-web/apps/web-antd/src/views/nail/tryon/` 或独立 H5 入口），安装 `@mediapipe/tasks-vision` | CDN 加载 WASM/模型或自托管静态资源 | 页面可打开摄像头，叠加骨架绘制 |
| 2.2 | LIVE_STREAM 异步模式 + CPU delegate；摄像头帧经 2D canvas 桥接 | 禁止同步 `detectForVideo` 阻塞主线程 | 桌面 30fps 不卡 UI |
| 2.3 | 指尖小球跟随（食指 landmark[8] 定位渲染 Three.js 小球） | 验证"追踪→渲染"数据流 | 小球贴指尖移动，延迟可感 <100ms |
| 2.4 | 小球替换为现有甲片 GLB（12 甲型之一）：landmark[8]/[6]/[5] 三点定中心、轴向、宽度，甲片沿手指坐标系贴合 | 复用 `geometry.mjs` 产物与阶段 1 材质预设 | 单指甲片随手移动/旋转，无明显错位 |
| 2.5 | One Euro Filter（minCutoff≈1.0, beta≈0.007 起调）平滑关键点 | 消除高频抖动 + 静止时强滤波压制低频漂移（见本节末"视觉稳定性三层分类"） | 静止时甲片"钉"在指甲上，移动时不拖尾 |
| 2.6 | 扩展五指（landmark 8/12/16/20），甲型/材质/设计图选择面板接现有 `/open/nail/experience-3d-designs` API | 复用 Manifest 签名 URL 机制 | 五指可同时试戴，可切换设计 |
| 2.7 | 微信 H5 兜底路径（**三通道，详见 §7.2**）：通道 P 零依赖 `<input type="file">` 拍照（视觉隐藏非 display:none、真实手势触发，规避 WKWebView change 陷阱）→ L2 定格；通道 J 为 JSSDK `wx.chooseImage` 可选增强（注意 `wx.chooseMedia` 是小程序 API，不是 JSSDK）；实时模式在 iOS 微信内禁用并显示"在浏览器打开"引导 | 风险 #12 对策落地 | 真机矩阵四环境通过（iPhone 微信内可完成拍照试戴） |

#### 视觉稳定性三层分类（2.4/2.5 调参与排障的判据）

实时试戴的"不稳"不是一回事，必须先分清症状属于哪一层，才知道该调 One Euro 还是该改贴合算法——**调错方向会白耗几天**。

| 层 | 症状 | 根因 | 对策 | 归属任务 |
| --- | --- | --- | --- | --- |
| ① 高频抖动 | 甲片每帧微颤、像信号不良 | MediaPipe 关键点逐帧随机噪声（±1~2px 白噪声） | **One Euro Filter 主力**：低通滤掉高频 | 2.5 |
| ② 低频慢漂 | 手静止时甲片缓慢游走、"漂浮" | 关键点噪声含**低频随机游走分量**（累积成可见位移） | **One Euro Filter 同样是对症药**——其自适应特性（静止→强滤波压漂移；移动→弱滤波防拖尾）正是为压制这类游走而设计。这也是它优于固定参数低通滤波的核心 | 2.5 |
| ③ 结构性错位 | 甲片"稳定地贴在错误位置"（恒偏上 2mm、转手腕画弧） | **系统性偏差**：关键点→甲面坐标的映射标定错、视频透视与 3D 相机不一致 | **One Euro 修不了**（只会把错误值平滑稳住）；须改贴合几何标定 | 2.4 |

**判据（排障用）**：
- 甲片"抖" → 调 One Euro（降 minCutoff 增强平滑）。
- 甲片静止时"漂" → 仍归 One Euro（它同时管①②，不是只管抖动）；若已调到极限仍漂，查是否检测器在关键帧间跳变（回到 3.2 关键帧重锚定）。
- 甲片"稳定但贴错地方" → **别调滤波**，直接查 2.4 坐标映射，这是几何 bug 不是噪声。

**验收口径修正**：2.5 的"静止钉得住 + 移动不拖尾"两条必须**同时**测——只测静止会漏掉②，只测移动会漏掉①；③的验收属于 2.4，不在滤波任务内。

### 阶段 3：分割边缘贴合（额度内零成本）

| 任务 | 内容 | 验收标准 |
| --- | --- | --- |
| 3.1 | 注册 Roboflow 账号拿 API Key（仅存后端配置，前端不经手），选定 `FingernailSegment` / `DigiManiSeg` 项目 | 测试脚本：传手部照片返回指甲 mask |
| 3.2 | 关键帧分割：每 300~500ms 抠指尖 ROI（21 关键点算包围盒）异步调云 API；返回 mask 用关键点仿射变换反投影回视频坐标系 | 云调用不阻塞渲染循环 |
| 3.3 | 中间帧 mask 传播：以最近关键帧 mask 为底，按本帧关键点做仿射变形；mask 边缘同样过 One Euro Filter | 甲片边缘无"漂浮"、无锯齿跳动 |
| 3.4 | 额度守护：后端加用户级限流（建议 20 次分割/分钟/用户）与月度配额表，额度耗尽自动回退"纯关键点贴合"（阶段 2 能力） | 额度用尽功能不崩，体验降一档 |
| 3.5 | （并行预研，S2 主线，**模型无关选型**，详见 §7.3）公开数据集微调 U-Net → 导出 ONNX（固定 256×256）→ Spring Boot 内嵌 ONNX Runtime Java（`com.microsoft.onnxruntime:onnxruntime:1.25.0`）推理 PoC（`POST /open/nail/tryon/segment` 增加本地模式，与 Roboflow 互为开关）；**首日先做 Windows session 加载冒烟**（VC 14.42 JDK 兼容风险 #14）；自有测试集 Dice ≥0.85 为切换门槛。注：原路线图引用的 Hiep25 仓库无法定位（风险 #13），不作为依赖 | 产出选型结论；达标则 S1 切 S2，额度依赖归零 |

### 阶段 4：Spring Boot 接口 + LangChain4j 智能调度（零成本）

| 任务 | 内容 | 验收标准 |
| --- | --- | --- |
| 4.1 | `nail` 模块新增试戴 API：`GET /open/nail/tryon/designs`（可试戴设计列表，复用 experience 授权）、`GET /open/nail/tryon/assets/{id}/viewer-manifest`（复用）、分割代理 `POST /open/nail/tryon/segment`（**provider 开关 roboflow/local-onnx + fallback + 熔断，见 §7.3**；服务端持 Key，带限流/配额） | 接口联调通过，Key 不落前端 |
| 4.2 | LangChain4j 只读工具经 BuiltinToolRegistry 注册：`searchNailDesigns`、`recommendTryOn`（按材质/甲型/肤色描述推荐并返回 H5 链接） | 用户对 reception 说"试试粉色猫眼"得到试戴链接 |
| 4.3 | 写操作红线：agent 不提供创建任务/下单工具；试戴入口链接由用户点击 | 代码评审确认无写工具 |

### 阶段 5：2D 静态试戴（降级 MVP，野图兜底）

| 任务 | 内容 | 成本 |
| --- | --- | --- |
| 5.1 | 优先：复用 creation 图生图链路——"用户手部照片 + 已采纳设计图"双图输入，prompt 模板约束"仅改变指甲部分"，产出静态试戴效果图 | 现有模型 API 调用费（与创作同源） |
| 5.2 | 零成本兜底：JavaCV 传统管线（MediaPipe/后端关键点 → 指甲 ROI → 透视变换贴甲图 → 羽化边缘 + 颜色融合） | 零 |
| 5.3 | 备选：核实 chromaTip（Gitee `qqq219/chroma-tip`）LICENSE 后评估魔改；其 ComfyUI 管线需要 GPU，上线有算力成本 | 待定 |
| 5.4 | 降级串联：阶段 2 的 L2 定格模式与 5.x 共用上传/拍摄 UI | — |

### 阶段 6：指甲尺寸精准测量（V1.1 并入，三端三模式）

> 选型与核实底稿见《指甲尺寸精准测量方案评估》V2.2；架构、接口、交互与验收细则见本文档 §8。与试戴共享 ONNX Runtime Java 1.25.0 运行时（§7.3）、后端 BFF（`/open/nail/tryon/*`）与 MediaPipe Web 集成经验（§2.1）。

| 任务 | 内容 | 验收标准 |
| --- | --- | --- |
| 6.1 | **M0 标定 PoC（止损闸门）**：A4 四角标定 + 分割 mask 测甲宽，固定机位 30 张已知宽度物件实测 | 误差 ≤±1mm，不过即止损退回"人工量甲 + 客服选码" |
| 6.2 | RF-DETR-Seg-Nano 微调 → ONNX 导出（opset 17、312×312）→ ORT Java 集成（无 NMS 后处理、squash-resize 预处理） | 端到端 P95 ≤3s；与 Python 参考实现数值一致 |
| 6.3 | 三模式后端：`POST /open/nail/tryon/measure`（FAST / HIGH_PRECISION / MANUAL）+ `confirm` 确认态（advisory 红线落地） | 三模式均出毫米尺寸；确认态才能进选码/下单快照 |
| 6.4 | P0 前端：上传 + AI 预置标尺框 + 放大镜微调（§8.3） | 真机四环境"预置→微调→确认"闭环 |
| 6.5 | P1 H5 实时 AR / P2 小程序 AR（U-Net 端侧 + 关键点尺度传播；失败链路全落 P0） | §8.2 里程碑表 |

### 里程碑建议

```
W1        阶段 1（材质真实感）→ 可直接发布给现有 3D 展示功能
W2-W3     阶段 2（追踪+贴合 Demo）→ 内部演示"指尖魔镜"
W4-W5     阶段 3（分割边缘）→ 试点级试戴 H5
W6        阶段 4（接口+agent 调度）→ 闭环
W7-W8     阶段 5（2D 静态）→ 全设备覆盖（低端机/野图兜底）
W9+       阶段 6（测量三端：P0 → P1 → P2，可与试戴并行推进，§8.2）
```

---

## 5. 风险清单

| # | 风险 | 等级 | 对策 |
| --- | --- | --- | --- |
| 1 | Roboflow 免费额度耗尽或服务调整 | 高 | 阶段 3.4 配额守护 + 自动降级；并行预研 S2 本地模型（3.5） |
| 2 | FingernailSegment 训练图仅 ~115 张，复杂手型泛化差 | 中 | 失败帧回退纯关键点贴合；S2 用自有照片微调 |
| 3 | 中低端手机帧率不足 | 中 | §2.6 降级阶梯，运行时帧率监测自动切档 |
| 4 | MediaPipe 同步调用阻塞主线程导致卡顿 | 中 | 强制 LIVE_STREAM 异步模式，代码评审把关 |
| 5 | iOS Safari / 微信 H5 摄像头权限与兼容 | 中 | HTTPS 前提 + 授权引导页 + 真机清单测试（iPhone Safari/微信/Chrome） |
| 6 | chromaTip 许可证未核实，盲目魔改有合规风险 | 中 | 5.3 前置 LICENSE 审查；优先走 5.1 复用 creation 链路 |
| 7 | Physical 材质在低端机过贵 | 低 | 分档关闭 clearcoat/iridescence（任务 1.5） |
| 8 | WebGL 上下文丢失（多上下文 + 移动端后台切换） | 低 | NailViewer 已有上下文丢失处理，试戴页复用；页面隐藏暂停渲染 |
| 9 | 摄像头隐私合规 | 低 | 视频帧不出浏览器（S1 关键帧除外，需在页面明示"仅用于边缘对齐，不留存"）；接入既有隐私合规口径 |
| 10 | 与既有 agent 红线冲突（AI 写操作） | 低 | 阶段 4 只读工具 + 代码评审 |
| 11 | 猫眼/镭射的"演示级"与"生产级"差距：`iridescence` 是程序化光学近似，非真实物理折射，"照片级真实"要求达不到 | 中 | 阶段 1 按演示级交付并明示边界；**程序化各向异性弥补一字高光（零成本，方案见 §7.1）**；生产级列入素材任务——实拍甲板采集高分辨率 PBR 贴图（法线/各向异性/清漆粗糙度），叠加 `anisotropy` 通道增强 |
| 12 | **iOS 微信内置浏览器 `getUserMedia` 受限**，实时 AR 在微信内可能直接不可用（试戴主力入口恰恰是微信） | 高 | 双路径设计：微信内走拍照通道 → L2 定格/L3 2D 静态；实时 AR 引导"在浏览器打开"；**三通道详细设计见 §7.2**；真机矩阵（iOS 微信/安卓微信/Safari/Chrome）纳入阶段 2 验收 |
| 13 | **Hiep25/Nail-segmentation-pytorch 无 LICENSE 且不含权重**（GitHub API 核实：仅 notebook + 数据目录四项，README 描述的 unet.py/train.py/predict.py/model/ 均缺失；单人项目 2025-08 后未更新）——"下载权重直接用"不成立，默认版权不可商用 | 中 | S2 维持**模型无关选型**：CC BY 4.0 公开数据 + 自有照片自训 U-Net（架构参考其 notebook），自有测试集 Dice ≥0.85 硬门槛（§7.3）；商用授权可邮件联系作者 |
| 14 | ONNX Runtime 1.21+ 的 Windows 原生库以较新 MSVC 工具链（VC 14.42+）编译，与部分 JDK 发行版自带旧版 `msvcp140.dll` 冲突抛 `UnsatisfiedLinkError`（本项目 = Windows + JDK 21） | 低 | 集成首日冒烟（`OrtEnvironment.getEnvironment()` + 空 session）→ 失败换 **Microsoft OpenJDK 21**（社区验证 21.0.8）或 Temurin/Zulu → 仍失败装 **VC++ Redistributable v14.44+**；三阶梯见 §7.3 |
| 15 | **测量视差精度上限（阶段 6）**：指甲面高于 A4 平面 10~15mm，随手拍误差 >1mm；±0.5mm 对外承诺不可防御 | 高 | 工程目标 **±1mm**；拍摄协议硬约束（引导页屏幕参考框锁定物距 ≥40cm）；M0 止损闸门（§8.1/§8.2） |
| 16 | **测量 P1/P2 端侧推理受阻**：ViT 前端推理过慢、130MB 模型塞不进小程序、VKSession 手部关键点能力不确定 | 中高 | P1 分割改轻量 U-Net（复用 S2）；P2 CDN 下载+缓存+版本管理、VKSession 能力前置验证；所有失败链路降级 P0 拍照上传（§8.2） |

---

## 6. 明天就可以开始的行动清单

1. **调材质（0.5 天）**：`packages/nail-viewer/src/index.ts` 把 NailSurface 换成 `MeshPhysicalMaterial`，手调 `clearcoat`/`iridescence` 参数，对照真猫眼甲油照片调到"像"。
2. **跑追踪 Demo（1 天）**：试戴 H5 页装 `@mediapipe/tasks-vision`（`pnpm` 安装），LIVE_STREAM + CPU delegate，实现"手指移动、小球跟随"。
3. **验分割（0.5 天）**：注册 Roboflow 拿 API Key，写测试脚本把一张手部照片 POST 到 `segment.roboflow.com`，确认能返回指甲 mask 并量化边缘质量。
4. **验图生图（0.5 天）**：用现有 creation 链路手动跑一单"手部照片 + 设计图"图生图，评估能否直接当 2D 静态试戴用——能，则阶段 5 成本几乎归零。

遇到 MediaPipe 与 Three.js 集成的具体报错（常见：WASM 路径 404、WebGL 上下文丢失、Safari 权限），把代码和报错发过来即可。

---

## 7. 三大硬仗：详细解决方案（2026-09-16 联网核实版）

### 7.1 硬仗一：材质"演示级 → 生产级"（双轨并行）

**平台事实（three.js 官方文档核实）：**

| 属性 | 语义 |
| --- | --- |
| `anisotropy` | 各向异性强度，0~1 |
| `anisotropyMap` | **R/G 通道 = 切空间方向向量 [-1,1]**（再被 `anisotropyRotation` 旋转）；**B 通道 = 强度 [0,1]**（乘以 `anisotropy`）；属 non-color data，保持线性色彩空间 |
| `anisotropyRotation` | 切空间内**逆时针旋转的弧度**（不是度数！） |
| glTF 对应 | `KHR_materials_anisotropy` 扩展（本项目运行时启用，不写回 GLB，契约不变） |

**⚠️ 对第三方指南的关键修正**："用 CanvasTexture 画横向灰细条纹当 anisotropyMap"是**错误做法**——灰条纹只填了 R 通道（G=0），方向向量会解析为 (1,-1) 的斜向而非水平一字高光。正确实现按优先级：

1. **首选不用贴图**（最小改动、零素材成本）：标量 `anisotropy` + `anisotropyRotation`（弧度）对齐甲片 UV 长轴：
   - CAT_EYE：`anisotropy: 0.8, anisotropyRotation: 0`（沿甲片长轴）+ `metalness: 0.7, roughness: 0.15` + iridescence 组 → "一字高光随手指转动而收束"
   - LASER：`anisotropy: 0.6, anisotropyRotation: 0.785`（45°）+ `metalness: 0.6, roughness: 0.2` + 大 thickness range → 多角碎闪观感
2. 需要方向场空间变化时才生成贴图，且必须按官方通道语义：中性方向 = R/G 各 128 灰（解析为 (0,0)）；水平长轴方向 = R=255、G=128；B 通道 = 强度（如 230 ≈ 0.9）。
3. 实现落点：任务 1.1 的运行时转换函数中为 CAT_EYE/LASER 附加 anisotropy 属性；**anisotropy 与 0 互跨同样改变着色器编译参数，切换预设时必须置 `needsUpdate=true`**。

**切线（Tangent）注意**：anisotropy 在切空间计算。`geometry.mjs` 参数化底模若无 TANGENT 属性，three.js 会以屏幕空间导数推导 TBN——先直接渲染验证；若高光方向异常或 UV 接缝处扭曲，给底模烘焙切线（Blender 导出勾选切线，或 gltf-transform 补 tangent）再进管线。

**验收标准**：转动模型，CAT_EYE 出现沿甲片长轴的"一字高光"且随观察角收束移动；LASER 在多角度下呈现变色碎闪。与真猫眼甲油照片对照达"演示级+"

**轨道 B（素材生产任务，按需启动，不阻塞排期）**：真猫眼/镭射甲板样本，交叉偏振光（去镜面反光）+ 多角度（0°/30°/60°）拍摄 → Substance 3D Sampler 等工具转 PBR 贴图集（各向异性方向图/法线图/清漆粗糙度图）→ `materials.mjs` 增加贴图输出通道 → 前端运行时直接消费。仅当用户/市场提出"照片级真实"诉求后启动。

### 7.2 硬仗二：iOS 微信 H5 摄像头死结（三通道设计）

**平台事实（2025–2026 多来源交叉核实）：**

- iOS 微信 WebView（定制 WKWebView）**未完整实现 `getUserMedia`**：`video:true` 请求抛 NotAllowedError/SecurityError；`capture` 属性被静默忽略。结论：**纯 H5 在 iOS 微信内"稳定调起摄像头实时取流"不是尚未实现，而是平台级不可实现**，任何"强行 polyfill/Webrtc 库"方案均已证伪（白屏/无限 pending）。
- 但 `<input type="file" accept="image/*">` 在 iOS 微信内**能弹出原生"拍照/从相册选择"面板**——这就是微信内可用的拍照通道。
- **WKWebView 陷阱（2026-09 实测文章确认）**：当 input 处于 `display:none` 且用 JS 合成 `click()` 触发时，选择器能弹出、但**选完图 `change` 事件不触发**（iOS 认为不是用户直接操作）。两个硬性要求：
  1. input 只能视觉隐藏，**不能 `display:none`**（用 `position:fixed;left:-9999px;opacity:0` 等方式）；
  2. 必须由**真实用户手势直接触发**点击，不能走合成 click / 异步回调。

**API 修正（对第三方指南）**：公众号 H5 用的 JSSDK 接口是 **`wx.chooseImage`**；**`wx.chooseMedia` 是小程序/微信小程序框架的 API，不是 JSSDK 接口**——原指南把两者混为一谈，照抄会编译/运行报错。

**三通道设计（运行时按环境自动选择）：**

| 通道 | 机制 | 前置条件 | 优先级 |
| --- | --- | --- | --- |
| **P：零依赖拍照**（微信内外通用） | `<input type="file" accept="image/*">`（视觉隐藏、非 display:none、真实手势触发）→ 系统原生面板（拍照/相册）→ `change` 拿 File → L2 定格（单帧分割+3D 叠加）或 L3 2D 静态 | 无（不需公众号/签名/域名配置），**第一天就能用** | 全环境兜底，P0 |
| **J：JSSDK 增强**（仅微信内） | `wx.config` → `wx.chooseImage`（sourceType: album+camera）→ localId → 上传 | ① 认证公众号 AppID；② H5 主域名加入"JS 接口安全域名"（≤5 个、需 ICP 备案、不带端口）；③ 后端签发签名（jsapi_ticket 的 SHA1，前端不硬编码） | 可选增强；若项目公众号安全域名未配置则不阻塞，P1 |
| **R：实时 AR** | `getUserMedia` + MediaPipe | 非微信浏览器；安卓微信部分机型可用（失败自动落通道 P） | iOS 微信内禁用入口 |

**环境检测与引导：**

```javascript
const ua = navigator.userAgent;
const isWechat = /MicroMessenger/i.test(ua);
const isIOS = /iPhone|iPad|iPod/i.test(ua);

if (isWechat && isIOS) {
  // 隐藏实时模式入口；显示【拍照试戴】(通道P，可选升级J) + 【在浏览器打开】引导遮罩
  // 引导文案：点击右上角 "···" → "在浏览器打开"，获得实时动效试戴
} else {
  // 启动实时 AR；getUserMedia 失败（安卓微信部分机型）自动落通道 P
}
```

**通道 J 落地时的 iOS 签名大坑（2025-12 社区实测）**：iOS 微信的 `wx.config` 签名 URL 必须用**入口 URL**（第一次进入 webview 的 URL），Android 用当前页 URL；SPA 路由跳转后 iOS 签名必然失败——方案是应用入口处缓存 `sessionStorage` 的入口 URL 供 iOS 签名，或 hash 路由统一 `location.href.split('#')[0]`。签名永远在后端生成。

**真机验收矩阵（阶段 2 出门标准）：**

| 环境 | 实时 AR | 拍照 L2 | 预期 |
| --- | --- | --- | --- |
| iPhone Safari | ✅ getUserMedia | ✅ input | 全功能 |
| iPhone 微信 | ❌ 显示引导 | ✅ 原生面板 | L2/L3 兜底 |
| Android 微信 | ⚠️ 机型相关，失败自动降通道 P | ✅ | 检测+降级 |
| Android Chrome | ✅ | ✅ | 全功能 |

### 7.3 硬仗三：S1（云 API）→ S2（本地模型）切换（互为开关 + 硬回退）

**ONNX Runtime Java（官方核实）：**

- 依赖：`com.microsoft.onnxruntime:onnxruntime:1.25.0`（Maven Central，2026-04 正式版；CPU 包支持 Windows x64 / Linux x64 / macOS x64；Java 8+，与本项目 JDK 21 兼容）
- **Windows 坑（本项目就在 Windows 跑，集成首日必须冒烟）**：ORT 1.21+ 的 Windows 原生库以较新 MSVC 工具链（VC 14.42+）编译，与部分 JDK 发行版自带的旧版 `msvcp140.dll` 冲突抛 `UnsatisfiedLinkError`。缓解阶梯（社区验证）：① 首日跑冒烟脚本——`OrtEnvironment.getEnvironment()` + 空 session + `env.getVersion()`，不加载模型；② 失败则换 **Microsoft OpenJDK 21**（社区验证 21.0.8 可用）或 Temurin/Zulu；③ 仍失败则安装最新 **VC++ Redistributable（v14.44+）**。
- **推理骨架（修正版：不需要 OpenCV Mat，也不需要 Nd4j——纯 Java 数组即可，原指南引入 Nd4j 属多余依赖）**：

```java
// nail-seg-256.onnx：输入 [1,3,256,256] float32 RGB 归一化 [0,1]（NCHW）；输出 [1,1,256,256]
try (OrtEnvironment env = OrtEnvironment.getEnvironment();
     OrtSession session = env.createSession(modelBytes, new OrtSession.SessionOptions())) {
  float[] nchw = toNchwNormalized(roiRgbBytes, 256, 256);   // 纯 Java：BGR→RGB、/255f、平面化
  try (OnnxTensor input = OnnxTensor.createTensor(env, FloatBuffer.wrap(nchw), new long[]{1, 3, 256, 256});
       OrtSession.Result out = session.run(Map.of(inputName, input))) {
    float[] mask = threshold(postprocess(out), 0.5f);       // 单通道 → 0.5 阈值 → 可选 3x3 形态学去噪
  }
}
```

**模型选型核实（2026-09-16 GitHub API 复核，修正上版"无法定位"结论）**：Hiep25/Nail-segmentation-pytorch **确认存在**（public，2025-07-31 创建；上版检索未命中系 1-star 小仓库不被搜索引擎索引 + HTML 抓取失败，GitHub API 才是权威通道）。README（越南语）自报**测试集 Dice ≈ 92.39%、部分 batch 96%**——原调研数字属实。但三项生产化障碍同样经 API 核实：

1. **无 LICENSE**（API `license: null`，README 无任何许可声明）→ 默认保留所有权利，**权重与代码不可直接商用、不可再分发**；仅限内部学习/基线参考，商用需邮件联系作者（hiepbt17@gmail.com）取得书面授权。
2. **仓库不含预训练权重，README 与实际内容不符**：实际文件仅 `Nails.ipynb`（1.1MB notebook）、`README.md`、`images/`、`labels/` 四项；README 描述的 `unet.py / train.py / predict.py / model/` 均不存在——**"克隆仓库下载权重"的捷径不成立**，权重必须按 notebook 自行训练得到。
3. **单人低维护**：1 star / 1 fork，2025-08-04 后无更新。

**S2 结论（模型无关选型维持，理由与路径修正）**：

- **主路线（方案 B）**：Roboflow Universe `FingernailSegment`（约 115 张，**CC BY 4.0 可商用**）+ 自有照片微调 U-Net（架构参考其 notebook）→ `torch.onnx.export` 固定 1×3×256×256 → ORT Java 推理。仓库附带的 `images/labels/` 数据因许可未声明，仅作内部评估参考，**不进生产训练集**。
- **基线测试（方案 A 修正版）**：按 notebook 自训得到权重后，在自有测试集（深肤色/长甲/侧视角各 ≥20 张）复现 Dice 作为参考基线——作者自报的 92.39% 基于其自选测试集，**必须复现**；**Dice ≥ 0.85 仍是切 S2 主用的硬门槛**。
- **ONNX 导出校验**：固定输入尺寸导出，比对 ONNX 与 PyTorch 输出数值误差 < 1e-5 后方可上线。

**接口契约与互为开关（阶段 4 任务 4.1 的 segment 代理）：**

```yaml
nail:
  tryon:
    segment:
      provider: local-onnx       # local-onnx | roboflow
      fallback-on-error: true   # 主 provider 失败自动切备
      roboflow:
        api-key: ${ROBOFLOW_KEY} # 仅后端，前端不经手
        model-id: fingernailsegment/1
        monthly-quota: 15000    # 对齐免费额度（15 credits × 1000 推理）
        alert-threshold: 0.8    # 80% 告警
        user-rate-per-min: 20   # 用户级限流
      local:
        model-path: classpath:models/nail_seg.onnx
        input-size: 256
        session-threads: 2
        timeout-ms: 500
```

- 熔断：local-onnx 连续 3 次失败（异常或超时）→ 熔断 5 分钟只走 roboflow；roboflow 额度耗尽（HTTP 402/403）→ 永久切 local-onnx 直至下月。
- **额度守护**：月度配额表（对齐 15,000 次）+ 用户级 20 次/分钟限流；80% 消耗告警、100% 强制切换。

**终极回退（硬编码，不依赖任何外部服务）**：S1、S2 全部不可用时，回到阶段 2 的**纯关键点贴合**——甲片边缘退化（略带"贴纸感"）但功能连续、不崩。完整降级链：

```text
L0/L1 实时 AR（S2 或 S1 精确边缘）
  ↓ 额度耗尽 / S2 熔断 / 云 API 故障
纯关键点贴合（无精确边缘，阶段 2 能力，零外部依赖）
  ↓ 设备帧率过低
L2 3D 定格（拍照 → 单次分割；拍照走 §7.2 通道 P，微信内可用）
  ↓ 分割完全不可用
L3 2D 静态试戴 → L4 无手 3D 展示（已上线能力）
```

**三仗优先级与成本汇总：**

| 硬仗 | 解决方式 | 优先级 | 成本 |
| --- | --- | --- | --- |
| 材质真实感 | 程序化 anisotropy（标量+旋转，正确通道语义）→ 后期实拍 PBR 贴图 | P0（并入阶段 1） | 零 |
| iOS 微信死结 | 通道 P 零依赖拍照 + 通道 J 可选增强 + R 实时外开引导 | P0（并入任务 2.7） | 零 |
| S1→S2 切换 | ORT Java 内嵌 + 互为开关熔断 + 纯关键点硬回退 | P1（并入阶段 3.5/4.1） | 零（服务器 CPU） |

---

## 8. 指甲尺寸精准测量：三端三模式（V1.1 并入，2026-09-18）

> **底稿**：《指甲尺寸精准测量方案评估》V2.2（RF-DETR-Seg 选型与许可核实、训练/导出细节、工程修正清单、合规细则）——本节只保留落地所需结论与契约，细节疑问查底稿。与试戴共享：ORT Java 1.25.0（§7.3）、后端 BFF（`/open/nail/tryon/*`）、MediaPipe Web 集成经验（§2.1）。

### 8.1 模型与几何基础（结论）

| 项 | 结论 |
| --- | --- |
| 模型 | **RF-DETR-Seg-Nano**（Apache 2.0，33.6M，312×312，官方基准 AP50 63.0；YOLO 系因 AGPL-3.0 弃用）。自训现状：检测 AP50 0.97（仅说明"找得到指甲"）、mask mAP@50_95 0.69（边缘质量口径，训练仍在进行） |
| 推理 | ORT Java 1.25.0（§7.3 运行时直接复用），**CPU FP32 单张 200~800ms**——测量是异步单张任务（复用 experience 轮询模式），不做实时；实时链路用轻量 U-Net（S2） |
| 后处理 | DETR 系**无 NMS**：逐 query argmax（跳背景位）→ sigmoid → 阈值 → cxcywh→xyxy → mask 裁剪上采样；预处理为 **squash-resize + ImageNet 归一化**（不能沿用 Letterbox），FP16 部署会致 ViT 崩塌，Java 侧锁 FP32 |
| 几何 | A4 四角 `findContours`→`approxPolyDP`→`warpPerspective` → `pixelsPerMM`（210mm 宽）；**视差硬伤**：指甲面高于纸面 10~15mm，15mm 甲 @400mm 物距仍 ±0.46mm 系统偏差，人工对边不消除比例误差 → **工程目标 ±1mm，±0.5mm 不作对外承诺** |
| 业务红线 | 测量结果 advisory-only；写入订单必须经 `confirm` 人工确认（与 §2.5"AI 不做业务写入"红线同源） |

### 8.2 三端三模式（一套后端、一个模型、三种模式、三端共享）

**模式矩阵（口径已修正）：**

| 模式 | 参照物 | 原理 | 精度口径 | 推理位置 | 适用 |
| --- | --- | --- | --- | --- | --- |
| 快速 FAST | 无 | MediaPipe 21 关键点按手部比例（指节长度，可叠加身高/性别修正）反推 `pixelsPerMM` | **±1.5~2mm（纯预估，实测后定口径）** | 后端（H5 上传）/ 端侧（实时 AR） | 实时 AR、快速预估、选码 |
| 高精度 HIGH_PRECISION | A4 纸/硬币 | OpenCV 四角检测 → 透视校正 → `pixelsPerMM` + ONNX 分割 | **±1mm（工程目标）** | 后端 Java | H5 上传、定制下单 |
| 手动校准 MANUAL | 用户拖线对齐已知物 | 检测不到参照物/不信任 AI 时，拖线对齐银行卡/硬币重算 `pixelsPerMM` | **±1mm（同受视差限制）** | 后端 Java | 全场景兜底 |

**对上游三端方案文本的三处口径修正**：① 高精度/手动校准的 ±0.5mm 不承诺（视差上限 §8.1）；② 快速模式本质是"身体比例估算"，UI 必须明示"预估尺码"；③ 汇报口径"±0.5~1.5mm"改为"快速 ±2mm 内（预估）、高精度 ±1mm（工程目标）"。

**架构：**

```text
H5 上传照片(P0)    H5 实时 AR(P1)       小程序 AR(P2)
 零模型/后端推理     MediaPipe+U-Net端侧   VKSession+原生推理
        └──────────────┼───────────────────┘
                 HTTPS /open/nail/tryon/*
        ┌──────────────▼───────────────────┐
        │ MeasureService（共享）            │
        │  mode = FAST|HIGH_PRECISION|MANUAL│
        │  OpenCV 标定 / ORT 推理 / px→mm   │
        └──────────────┬───────────────────┘
   共享资产：RF-DETR-Seg ONNX / A4 标定逻辑 / OpenCV 后处理 / 3D 底模 GLB
```

**核心接口：**

```java
// 测量（mode: FAST | HIGH_PRECISION | MANUAL），异步任务化（复用 experience 轮询模式）
POST /open/nail/tryon/measure         // 返回 mask + 每甲建议尺寸 + 置信度
POST /open/nail/tryon/measure/confirm // 用户确认/微调后的最终尺寸（advisory → 用户确认态）
```

- FAST 模式服务端同样可跑：关键点由前端算好随图上传（21×3 浮点，几 KB）或后端补算。
- confirm 是"写入订单必须人工确认"红线的落地：AI 结果永远 advisory，确认态才允许进入选码/下单尺寸快照。

**三端实现要点：**

| 端 | 关键技术 | 修正与约束 |
| --- | --- | --- |
| **P0 H5 上传**（1~2 周，最先做） | `<input type="file">` → 后端推理 → §8.3 人工微调层 → 确认下单 | 组件/EXIF/坐标契约以 §8.3 为准；通道 P 拍照复用 §7.2（微信内可用）；接口走 `/open/nail/tryon/*` |
| **P1 H5 实时 AR**（2~3 周） | `@mediapipe/tasks-vision` LIVE_STREAM（§2.1）+ 端侧分割 + Canvas 尺寸叠加 | **端侧分割用轻量 U-Net（S2 路线），不用 RF-DETR**——ViT@312 手机 WASM/WebGPU 单帧数百 ms~秒级，"INT8 量化到 30~40MB"未经本模型验证；每 2~3 帧推理一次；WebGL 上下文预算 ≤2（§2.6 硬约束），WebGPU delegate 引入前须验证；**"首次银行卡校准 30 秒"只在该物距成立**——手前后移动比例即失效，须用关键点尺度传播（校准只定 landmark→mm 比例系数）；要高精度时引导"定格一张走 P0 通道" |
| **P2 小程序 AR**（2~3 周，最后做） | VisionKit `VKSession`（手部关键点）+ `wx.createInferenceSession` + xr-frame | ① VKSession 手部关键点能力按基础库版本**先验证再立项**（无则回退拍照上传）；② Seg-Nano FP32 ≈130MB **远超小程序包体**（主包 2MB）：必须 CDN 下载 + 本地缓存 + 版本管理，且端侧复刻无 NMS 后处理；③ 低端机掉帧即降级 P0 拍照通道；④ §2.6"小程序不跑 AR"是**试戴**侧决策，测量侧上 P2 须单独立项验证，不默认继承 |

**里程碑（P0 即阶段 6.1~6.4，内含 M0 止损闸门）：**

| 阶段 | 时间 | 任务 | 验收 |
| --- | --- | --- | --- |
| P0 | W1~W4 | M0 止损 → 数据 → 微调 → 导出 → Java 集成 → 前端微调层 | 端到端出毫米尺寸；实测 ≤±1mm（闸门不过即止损退回人工量甲） |
| P1 | W5~W7 | H5 实时 AR：MediaPipe + U-Net 端侧 + 银行卡比例校准 + 关键点尺度传播 | 中高端机 ≥24fps；快速模式实测误差收敛后固化口径 |
| P2 | W8~W10 | 小程序 AR：VKSession 能力验证 → 端侧推理 → 降级策略 | 微信内可用；所有失败链路落到 P0 |
| 联调 | W11+ | 三端联调 + 比赛演示 | "上传/伸手 → 测量 → 确认 → 下单"全流程闭环 |

**共享后端设计**：Provider 开关沿用 §7.3 YAML 契约（`local-onnx | roboflow` + fallback + 熔断），`input-size: 312`；`OrtSession` 线程安全 + `Semaphore(4)` 限流并发；尺寸换算唯一入口在后端（`pixelsPerMM` 单一来源）。

### 8.3 P0 前端交互层："AI 预置 + 人工微调"

**定位**：不是"AI 不行让用户上"的补丁，而是高定服务的"专属人工复核环节"——AI 毫秒级出轮廓与建议尺寸，用户只做确认/微调；责任边界从"平台背书"转为"用户确认"（配合一次免费重做政策），与 advisory 红线闭环。

**交互流程（铁律：用户永远不从零开始量）**：

1. 拍照/上传 → 后端异步推理返回 mask + 每甲建议尺寸；
2. 前端按 mask **自动预置十指独立拖拽框**（默认吸附 mask 边缘）——观感是"AI 已经量好了，我复核一下"；
3. 点任一甲 → **局部放大镜**（4x + 十字准星）+ **±0.1mm 步进按钮**（补偿触屏精度）；
4. 逐甲确认 → 提交最终像素坐标 → 后端换算毫米（advisory，下单时人工确认）。

**组件选型核实（2026-09-18 联网）：**

| 组件 | 核实结果 | 结论 |
| --- | --- | --- |
| magnifx（ES6 零依赖放大镜） | **真实存在**：同步多缩放、滚轮 1~10x、crosshair、`listener:'click'` | 可选作"查看放大"辅助；面向 `<img>` hover/click 查看场景，**触摸微调核心交互自研**（canvas `drawImage` 局部放大 + 拖拽把手 + 步进按钮，约 300 行） |
| vue3-sketch-ruler（v3.1.6，MIT） | **真实存在**，但定位是低代码/大屏的**页面级缩放标尺+参考线** | **不引入**：形态是画布缩放引擎，不是照片测量读数 |
| h5-ruler / `MeasureRuler.js`（xingxiaoyiyio） | **未检索到该仓库，疑似不存在**；"滑动刻度尺"形态亦不符 | **不引用** |

**关键规范**：

- **触摸**：canvas 容器 `touch-action: none`；原生 `addEventListener(..., { passive: false })`（iOS 17.4+ 微信内置浏览器合成绑定可能只触发一次 touchmove）；坐标用 `e.targetTouches[0]`（兜底 `changedTouches[0]`），经 `getBoundingClientRect()` 换算 CSS 像素 → canvas 内部像素（× dpr）。
- **坐标契约（最高优先级）**：前端提交**透视校正后图像坐标系**的像素坐标 + 甲 ID；`px→mm` 只在后端换算（`pixelsPerMM` 单一来源）。严禁"标尺画原图、标定在校正图"错位。
- **EXIF（现代浏览器已简化）**：Chrome 81+/Safari 13.4+ 的 `drawImage` 自动应用 EXIF Orientation，手动旋转会**二次旋转**；统一 `createImageBitmap(file, { imageOrientation: 'from-image' })`，旧 WebView 才回退 piexifjs（注意 `piexif.load()` 只接受 binary string，须 `readAsDataURL`）。`canvas.toBlob('image/jpeg', 0.9)` 重编码顺带剥离 EXIF（含 GPS，隐私加分）。
- **压缩红线**：长边 ≥2000px、quality ≥0.85（过度压缩直接吃掉精度预算）；上传前梯度方差模糊检测，不达标引导重拍；组件动态 `import()` 不阻塞首屏。
- **防滥用校验（后端）**：单甲宽 8~20mm、十甲尺寸一致性、A4 长宽比 210:297——防"打印缩小的 A4"刷大尺码。

**修正后比赛话术**：

> "我们采用 AI 预判 + 用户确认的双重测量机制：自研 RF-DETR-Seg 分割模型（mask mAP@50_95 0.69）毫秒级提取指甲轮廓并给出建议尺寸；用户在放大镜中逐甲微调确认后才生成最终尺寸。开放拍摄条件下工程误差 ±1mm，且最终尺寸由用户确认生成——效率与责任边界同时闭环。"

**§8 核实来源（2026-09-18）**：

- RF-DETR 官方文档（许可 FAQ/安装/导出/基准）：https://rfdetr.roboflow.com/latest/
- RF-DETR-Seg 发布（v1.4 起 Apache 2.0 检查点）：https://blog.roboflow.com/rf-detr-segmentation/
- RF-DETR 免费商用官方博客（Apache 2.0）：https://blog.roboflow.com/rf-detr-is-free-to-use-commercially/
- DeepStream 部署 RF-DETR（无 NMS 后处理、squash-resize 依据）：https://blog.roboflow.com/rf-detr-nvidia-deepstream/
- Magnifx 放大镜库介绍（ES6 零依赖、crosshair）：https://agconsulting.altervista.org/basta-librerie-pesanti-come-zoommare-lo-stesso-punto-di-piu-immagini-con-magnifx/
- vue3-sketch-ruler（npm，形态不符不采用）：https://www.npmjs.com/package/vue3-sketch-ruler
- 微信 VisionKit（VKSession 能力清单，手部关键点按基础库版本验证）：https://developers.weixin.qq.com/miniprogram/dev/framework/visionkit/
- 微信 `wx.createInferenceSession`（支持 ONNX，模型须自管分发）：https://developers.weixin.qq.com/miniprogram/dev/api/ai/inference/wx.createInferenceSession.html
- ONNX Runtime Web（P1 端侧推理能力与限制）：https://onnxruntime.ai/docs/tutorials/web/

---

## 9. 参考资料与核实来源

**手部追踪**
- MediaPipe Hand Landmarker Web 指南（tasks-vision 包、LIVE_STREAM 异步、Worker 建议）：https://developers.google.com/edge/mediapipe/solutions/vision/hand_landmarker/web_js
- 官方任务基准（Pixel 6 CPU 17.12ms / GPU 12.27ms，2026-04 更新）：https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker
- 浏览器兼容与 delegate 配置（第三方封装 @localmode/mediapipe 说明）：https://www.npmjs.com/package/@localmode/mediapipe
- 学术实测（笔记本 CPU 25–35ms/帧、28–30FPS、MPJPE≈6.1mm，WJARR 2026）：https://wjarr.com/sites/default/files/fulltext_pdf/WJARR-2026-0860.pdf

**3D 渲染**
- Three.js MeshPhysicalMaterial 官方文档（clearcoat/iridescence/IOR/thickness）：https://threejs.org/docs/pages/MeshPhysicalMaterial.html
- PBR 材质参数实战（虹彩金属示例：iridescence 1.0 / IOR 1.5 / thickness [200,600]）：https://www.ramijames.com/learn-threejs/building-blocks/physically-based-rendering
- 中文详解（七大力学特性、性能开销与环境贴图要求）：https://blog.csdn.net/gitblog_00133/article/details/155467593

**指甲分割与云 API 额度**
- Roboflow 官方定价（免费 Public 计划 15 credits/月）：https://roboflow.com/pricing
- Roboflow credits 换算（1 credit = 1,000 次 Serverless 推理）：https://roboflow.com/credits
- Universe 托管推理端点模式（segment.roboflow.com）：https://www.openpublicapis.com/api/roboflow-universe
- Roboflow Inference 自托管推理服务器（S3 备选）：https://inference.roboflow.com/quickstart/run_model_on_image/
- U-Net 指甲分割开源实现先例（Devpost "Nailed it!"）：https://devpost.com/software/fingernail-segmentation
- 指甲二值分割小数据集示例（52 张，U-Net 入门可用）：https://wenku.csdn.net/doc/30fin3zo8q

**2D 生成式试戴**
- chromaTip"指尖魔镜"架构日记（Java 基座 + FastAPI + ComfyUI + ControlNet/IP-Adapter）：https://tencentcloud.csdn.net/69ea91ca0a2f6a37c5a4a5cb.html
- chromaTip Gitee 仓库（魔改前先核实 LICENSE）：https://gitee.com/qqqq219/chroma-tip

**各向异性渲染（§7.1）**
- three.js `MeshPhysicalMaterial.anisotropyMap` 官方通道语义（R/G=方向 [-1,1] 切空间、B=强度 [0,1]）：https://threejs.org/docs/#api/materials/MeshPhysicalMaterial.anisotropy
- glTF 对应扩展 `KHR_materials_anisotropy`（Khronos 规范）：https://github.com/KhronosGroup/glTF/blob/main/extensions/2.0/Khronos/KHR_materials_anisotropy/README.md

**微信 H5 摄像头（§7.2）**
- 微信官方 JS-SDK 文档（wx.config/签名算法/JS 接口安全域名/chooseImage）：https://developers.weixin.qq.com/doc/subscription/guide/h5/jssdk.html
- JSSDK iOS 入口 URL 签名坑与三种解法（2025-12）：https://developers.weixin.qq.com/community/develop/article/doc/000a2e71edcf70993974cc9da6b813
- iOS WKWebView input[type=file] `display:none`+合成 click 致 change 不触发（2026-09）：https://blog.csdn.net/guige8888811/article/details/165452814
- iOS 微信 getUserMedia 平台级不可实现分析（2026-04）：https://ask.csdn.net/questions/9534785
- `wx.chooseMedia` 为小程序 API 的官方文档（区分 JSSDK）：https://dev.weixin.qq.com/docs/miniapp/api/diffapi/chooseMedia.html
- 微信域名白名单规则（JS 安全域名 ≤5 主域名/ICP 备案/不带端口）：https://cloud.tencent.cn/developer/information/%E5%BE%AE%E4%BF%A1%E5%9F%9F%E5%90%8D%E7%9A%84%E7%99%BD%E5%90%8D%E5%8D%95

**ONNX Runtime Java（§7.3）**
- 安装矩阵（CPU 包 artifact 与支持平台）：https://onnxruntime.ai/docs/install/
- Java 入门（OrtEnvironment/OrtSession/Result try-with-resources）：https://onnxruntime.ai/docs/get-started/with-java.html
- OrtSession Javadoc：https://onnxruntime.ai/docs/api/java/ai/onnxruntime/OrtSession.html
- 发布路线图（1.25.0，2026-04 正式发布）：https://onnxruntime.ai/roadmap
- Windows VC 14.42 与 JDK 发行版 UnsatisfiedLinkError 冲突备注（DJL 文档）：https://docs.djl.ai/master/engines/onnxruntime/onnxruntime-engine/index.html

**分割模型（§7.3，2026-09-16 GitHub API 复核）**
- Hiep25/Nail-segmentation-pytorch 仓库（public，Dice≈92.39% 于 README；无 LICENSE，不含权重，仅 notebook+数据）：https://github.com/Hiep25/Nail-segmentation-pytorch
- 同上（API 元数据，确认 license:null）：https://api.github.com/repos/Hiep25/Nail-segmentation-pytorch