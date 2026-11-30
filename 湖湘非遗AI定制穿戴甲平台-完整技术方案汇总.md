# 湖湘非遗 AI 定制穿戴甲 — 完整技术方案汇总（V2.1）

**日期：** 2026-09-18
**核心引擎：** Three.js (WebGPU) + micro-handpose + RF-DETR-Seg
**核心策略：** 一套后端，三端共享，双模型分工（测量 RF-DETR / 实时 U-Net），三种测量模式
**底稿：** 《AI虚拟试戴可行性评估与实施计划》V1.1（试戴主线）、《指甲尺寸精准测量方案评估》V2.2（测量选型核实）——本汇总只保留结论与契约，细节疑问查底稿
**V2.0 → V2.1 修正记录：** ① micro-handpose 联网核实（真实组件，3 处细节修正）；② 删除"WebGPU 性能提升 75%"编造数字；③ 全文精度口径 ±0.5mm → **±1mm**（视差上限）；④ P1 实时分割改 U-Net；⑤ "OpenCV平滑去边缘化"更名并降级为视觉优化

## 1. 总体架构

```
┌─────────────────────────────────────────────────────────────────┐
│                         前端层                                   │
│                                                                 │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────────────┐  │
│  │ H5上传照片    │  │ H5实时AR      │  │ 小程序AR              │  │
│  │ 后端推理      │  │ 前端推理      │  │ 微信原生推理          │  │
│  │ 标尺+放大镜   │  │ micro-handpose│  │ VisionKit(待验证)+    │  │
│  │ （自研微调）  │  │ + U-Net端侧   │  │ xr-frame              │  │
│  └──────┬───────┘  └──────┬───────┘  └──────────┬───────────┘  │
│         │                 │                      │              │
│         └─────────────────┴──────────────────────┘              │
│                           │ HTTPS                               │
└───────────────────────────┼─────────────────────────────────────┘
                            ▼
┌─────────────────────────────────────────────────────────────────┐
│                    Spring Boot 后端（共享）                       │
│                                                                 │
│  ┌─────────────────────────────────────────────────────────┐   │
│  │  MeasureService                                          │   │
│  │  - OpenCV标定（A4纸/硬币）+ 透视校正                      │   │
│  │  - ONNX Runtime推理（RF-DETR-Seg，测量专用）              │   │
│  │  - Mask后处理（形态学闭运算+轮廓平滑）                    │   │
│  │  - MediaPipe世界坐标估算（辅助，低频采样）                │   │
│  │  - 像素→毫米换算（pixelsPerMM 单一来源）                  │   │
│  └─────────────────────────────────────────────────────────┘   │
│                                                                 │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────────────┐  │
│  │ 订单服务      │  │ SKU服务      │  │ LangChain4j智能调度   │  │
│  │ 设计/尺寸快照 │  │ 设计图管理   │  │ 只读工具              │  │
│  └──────────────┘  └──────────────┘  └──────────────────────┘  │
└─────────────────────────────────────────────────────────────────┘
                            │
                            ▼
┌─────────────────────────────────────────────────────────────────┐
│                      共享资产层                                   │
│  RF-DETR ONNX（测量）/ U-Net ONNX（实时）/ A4纸标定              │
│  OpenCV后处理 / 3D底模GLB / PBR材质预设 / SKU / 用户尺寸档案      │
└─────────────────────────────────────────────────────────────────┘
```

## 2. 技术选型清单（最终版）

### 2.1 渲染引擎

| 技术模块 | 选型 | 说明 |
|:---|:---|:---|
| **3D渲染** | **Three.js WebGPURenderer** | 复杂场景（万级 draw call）较 WebGL 提升约 50~70%，简单场景相当；**自动回退 WebGL 2**（TSL 一套材质双后端）。2026-01 起 Firefox 147 默认启用，全主流浏览器覆盖约 95%，WebGPU 1.0 GA。注意：`renderer.init()` 必须 await；移动端满载 5 分钟以上会热节流，须做帧预算管理 |
| **小程序渲染** | **微信 `xr-frame`** | 微信官方 AR 组件，接近原生性能 |

### 2.2 手部追踪（双轨并行）

| 技术模块 | 选型 | 说明 |
|:---|:---|:---|
| **实时追踪（主）** | **@svenflow/micro-handpose v0.3.0（WebGPU，MIT）** | 纯 compute shaders 零依赖，74KB JS + 7.7MB 权重（`weightsUrl` 自托管），21 点按 MediaPipe 顺序，ROI 追踪跳过掌部检测，最多 3 手。桌面基准 **2.2ms**（Mac Mini M4 Pro / Chrome 134；MediaPipe 同硬件 4.0ms，约 2 倍快）——**手机端实测后更新口径**。锁版本 + 保留回退开关（单作者早期项目，0 依赖者） |
| **世界坐标（辅，低频）** | **MediaPipe Hand Landmarker `keypoints3D`** | **唯一米制坐标来源**（单位：米，TF 官方）。micro-handpose v0.3.0 **无米制字段**（landmarks 为归一化 [0,1] + 相对 z），"可用则弃用 MediaPipe"不成立。**低频采样**（每 N 帧/定格时）取世界坐标，避免同帧双跑 |
| **小程序追踪** | 微信 VisionKit `VKSession` | 手部关键点能力**按基础库版本先验证再立项**，无则回退拍照上传 |
| **回退链** | MediaPipe tasks-vision（WASM） | WKWebView（微信内置浏览器）WebGPU 可用性真机验证前，H5 实时 AR 的兜底追踪方案 |

### 2.3 指甲分割（双模型分工）

| 技术模块 | 选型 | 说明 |
|:---|:---|:---|
| **测量模型** | **RF-DETR-Seg-Nano（自训练，Apache 2.0）** | 检测框 AP50 0.97（定位能力）+ mask mAP@50_95 0.69（边缘质量口径，自训持续提升中）。YOLO 系因 AGPL-3.0 弃用 |
| **后端推理** | ONNX Runtime Java 1.25.0 | 测量为异步单张任务，CPU FP32 单张 200~800ms；无 NMS 后处理（逐 query argmax → sigmoid → 阈值 → cxcywh→xyxy），预处理 squash-resize + ImageNet 归一化（不能沿用 Letterbox），FP16 会使 ViT 崩塌故锁 FP32 |
| **实时分割（P1 端侧）** | **轻量 U-Net ONNX（试戴文档 S2 路线复用）** | **不用 RF-DETR 跑实时**——ViT@312 手机 WASM/WebGPU 单帧数百 ms~秒级，INT8 量化收益未经本模型验证；U-Net 支持量化压缩，P1 定格高精度时切后端 RF-DETR |
| **小程序推理** | `wx.createInferenceSession` | 支持 ONNX；约 130MB 的模型**必须 CDN 下载+本地缓存+版本管理**（主包 2MB 装不下），且端侧须复刻无 NMS 后处理 |

### 2.4 平滑与滤波

| 技术模块 | 选型 | 说明 |
|:---|:---|:---|
| **时序平滑** | **One Euro Filter** | 自适应平滑，消除抖动/漂浮 |
| **Mask传播** | 关键点仿射变换 | 中间帧用关键点变形传播 Mask |
| **旋转平滑** | 四元数 Slerp | 配合 One Euro 使用 |

### 2.5 测量与标定

| 技术模块 | 选型 | 精度口径 | 适用 |
|:---|:---|:---|:---|
| **高精度标定** | A4纸 + OpenCV透视校正 | **±1mm（工程目标）** | H5上传照片 |
| **轻量标定** | 硬币/银行卡检测 | **±1mm（同受视差限制）** | 备选 |
| **快速估算** | MediaPipe 世界坐标（身体比例） | **±1.5~2mm（纯预估，实测后定口径）** | 实时AR |
| **人工确认** | 交互式标尺 + 放大镜（自研） | 不改变标定精度；作用 = 责任边界（用户确认态）+ 边缘微调 | 所有场景 |
| **Mask后处理** | 形态学闭运算 + `approxPolyDP` 轮廓平滑 | 不提升测量精度口径；作用 = 试戴贴合边缘自然 | 试戴/测量标配 |

> **口径红线**：视差硬伤不变——参照物在纸面、指甲悬于上方 10~15mm，15mm 甲 @400mm 物距仍有 ±0.46mm 系统偏差，人工对边不消除比例误差。**对外一律 ±1mm，禁承诺 ±0.5mm**；快速模式 UI 必须明示"预估尺码"。

### 2.6 材质与渲染

| 技术模块 | 选型 | 说明 |
|:---|:---|:---|
| **PBR材质** | `MeshPhysicalMaterial` | 物理渲染基础 |
| **清漆层** | `clearcoat` + `clearcoatRoughness` | 甲油封层光泽 |
| **虹彩** | `iridescence` + `ior` + `thicknessRange` | 猫眼/镭射变色 |
| **各向异性** | `anisotropy` + `anisotropyRotation` | 一字高光/拉丝 |
| **透射** | `transmission` + `thickness` + `ior` | 果冻/琉璃甲 |
| **环境光照** | `RoomEnvironment` + PMREM | PBR反射环境 |
| **次表面散射** | SSS Shader（进阶） | 本甲透光质感 |

### 2.7 3D底模

| 技术模块 | 选型 | 说明 |
|:---|:---|:---|
| **底模生成** | `geometry.mjs` 参数化生成 | 12种甲型，毫米级可控 |
| **贴图压缩** | KTX2 + Meshopt | 减小包体 |
| **双档机制** | STANDARD / LITE | 按设备性能自动切换 |

## 3. 三种测量模式

### 模式一：快速模式（无参照物）

**原理：** micro-handpose 每帧 2D 追踪；MediaPipe `keypoints3D`（米制）低频采样，用指节长度按身体比例反推 `pixelsPerMM`。

**流程：**
```
打开页面 → 手指伸到镜头前/拍一张手部照片
→ micro-handpose追踪21个关键点（每帧）
→ MediaPipe世界坐标低频采样（每N帧/定格）
→ 实时分割（U-Net）→ 换算毫米（预估）
→ 显示尺寸（明示"预估"）→ 用户确认
```

**精度：** ±1.5~2mm（纯预估，实测后定口径）
**适用：** H5实时AR、小程序AR

### 模式二：高精度模式（A4纸/硬币）

**原理：** OpenCV检测A4纸四角或硬币轮廓，计算精确的`pixelsPerMM`，并做透视校正。

**流程：**
```
按引导把手放在A4纸上拍摄（引导页屏幕参考框锁定物距≥40cm）
→ OpenCV标定 + 透视校正
→ 后端RF-DETR分割指甲
→ Mask后处理（闭运算+轮廓平滑）
→ 换算毫米 → 用户确认（advisory→确认态）
```

**精度：** ±1mm（工程目标，M0 止损闸门验收）
**适用：** H5上传照片、线上定制下单

### 模式三：手动校准模式（兜底）

**原理：** 用户上传照片后，如果检测不到参照物，手动拖一条线对齐已知物体，系统重新计算`pixelsPerMM`。

**流程：**
```
上传照片 → AI先给估算值
→ 用户觉得不准 → 点击"手动校准"
→ 拖动一条线对齐硬币/银行卡
→ 系统重新计算 → 更新尺寸 → 用户确认
```

**精度：** ±1mm（同受视差限制）
**适用：** 所有场景的兜底方案

## 4. 三端实现方案

### 4.1 H5上传照片（P0，最先做）

| 组件 | 技术 |
|:---|:---|
| 文件上传 | `<input type="file" accept="image/*">` |
| 标尺 | Canvas绘制可拖拽矩形框（AI 预置吸附 mask 边缘，**自研**） |
| 放大镜 | `magnifx` 作查看辅助；**触摸微调核心交互自研**（局部放大+步进按钮） |
| EXIF校正 | **`createImageBitmap(file, {imageOrientation:'from-image'})` 为主**（现代浏览器 drawImage 已自动应用 EXIF，手动旋转会二次旋转）；旧 WebView 回退 piexifjs（注意 `piexif.load()` 只接受 binary string） |
| 后端 | OpenCV + ONNX Runtime Java |

**用户流程：** 拍照/选图 → 上传 → 等待1-2秒 → 显示照片+AI标尺框 → 用户微调 → 确认 → 下单

**关键规范：** 触摸事件原生 `addEventListener` + `{passive:false}`（iOS 17.4+ 合成绑定只触发一次 touchmove）；坐标经 `getBoundingClientRect()` × dpr 换算；压缩长边≥2000px、quality≥0.85；`toBlob` 重编码剥离 EXIF（含 GPS）；后端防滥用校验（单甲 8~20mm、A4 长宽比 210:297）。

### 4.2 H5实时AR（P1，第二做）

| 组件 | 技术 |
|:---|:---|
| 手部追踪 | **micro-handpose（WebGPU）+ MediaPipe 世界坐标低频采样**；WKWebView 未验证前回退 MediaPipe WASM |
| 指甲分割 | **轻量 U-Net（ONNX Runtime Web，量化后）**；RF-DETR 不跑实时，定格高精度走 P0 后端 |
| 3D渲染 | Three.js WebGPURenderer（自动回退 WebGL2） |
| 时序平滑 | One Euro Filter + 关键点仿射 Mask 传播 |
| 尺寸叠加 | Canvas |

**用户流程：** 首次校准（银行卡，定 landmark→mm 比例系数）→ 打开摄像头 → 手指伸到镜头前 → 实时显示预估尺寸 → 定格高精度确认 → 下单

**关键优化：** U-Net 量化压缩；每2-3帧推理一次；动态加载模型；**银行卡校准只在该物距成立**——手前后移动须用关键点尺度传播延续比例；WebGL 上下文预算 ≤2（试戴文档硬约束）；WebGPU delegate 引入前须真机验证。

### 4.3 小程序AR（P2，最后做）

| 组件 | 技术 |
|:---|:---|
| 手部追踪 | 微信 VisionKit `VKSession`（**能力先验证再立项**） |
| 模型推理 | `wx.createInferenceSession`（模型 CDN 下载+缓存+版本管理；端侧复刻无 NMS 后处理） |
| 渲染 | `xr-frame` |

**注意：** 小程序不支持`getUserMedia`；约 130MB 模型远超主包 2MB；低端安卓机掉帧即**降级拍照模式（走 P0 通道）**；试戴文档"小程序不跑 AR"是试戴侧决策，测量侧上 P2 须单独立项验证，不默认继承。

## 5. 共享资产清单

| 资产 | 用途 | 共享范围 |
|:---|:---|:---|
| RF-DETR ONNX模型 | 指甲分割（测量） | 三端（端侧经推理接口/分发） |
| U-Net ONNX模型 | 实时分割（试戴/快速） | H5 双端 |
| A4纸标定逻辑 | 像素→毫米（单一来源在后端） | 三端 |
| Mask后处理（闭运算+轮廓平滑） | 边缘自然化 | 三端 |
| MediaPipe世界坐标逻辑（低频采样） | 快速估算 | H5 双端 |
| AI预置标尺 + 放大镜微调（自研） | 人工确认环节 | 三端 |
| One Euro Filter | 时序平滑 | H5 双端 |
| micro-handpose | 高性能追踪（WebGPU） | H5 双端（小程序不用） |
| 3D底模GLB / PBR材质预设 | AR试戴 | 三端 |
| SKU数据 / 订单系统 | 设计图管理/下单 | 三端 |

## 6. 开发顺序与里程碑

| 阶段 | 时间 | 任务 | 验收标准 |
|:---|:---|:---|:---|
| **阶段1** | W1-W2 | **M0 标定 PoC（止损闸门）**：A4 标定+mask 测甲宽 30 张实测 → H5上传照片 + Java后端ONNX推理 + Mask后处理（并入，半天工作量） | M0 误差 ≤±1mm 不过即止损；端到端跑通输出毫米尺寸，P95 ≤3s |
| **阶段2** | W3-W4 | A4纸标定完善 + AI预置标尺 + 放大镜微调（自研） | 高精度实测 ≤±1mm；真机"预置→微调→确认"闭环 |
| **阶段3** | W5-W7 | H5实时AR（micro-handpose + U-Net + Three.js WebGPU + One Euro Filter） | 中高端机30fps无漂浮；快速模式实测误差收敛后固化口径 |
| **阶段4** | W8-W10 | 小程序AR（xr-frame + VisionKit 能力验证 + 模型CDN分发） | 微信内可用；所有失败链路降级到拍照模式 |
| **阶段5** | W11+ | 三端联调 + 比赛演示 | 全流程闭环 |

**核心原则：** M0 闸门先行（不过即止损退回"人工量甲+客服选码"）；先跑通后端，再优化前端；上传照片验证模型，实时AR验证性能，小程序验证生态。

## 7. 比赛汇报要点

> "我们构建了**三端协同的 AI 测量与试戴系统**。H5上传照片用于高精度定制，H5实时AR用于快速试戴，小程序AR用于微信生态引流。三端共享同一套 Java 后端与标定逻辑：自研 RF-DETR-Seg 分割模型（Apache 2.0）负责测量，轻量 U-Net 负责实时试戴。用户无论在哪个端，都能完成'上传/伸手 → AI测量 → 确认尺寸 → 下单'的完整闭环——AI 给建议，用户做确认，效率与责任边界同时闭环。"

**关键数据（核实后口径）：**
- 分割模型：检测框 AP50 0.97（定位精准）+ mask mAP@50_95 0.69（边缘质量，自训持续提升）
- 测量误差：高精度工程目标 **±1mm**（拍摄协议控制下）；快速模式为预估口径（±2mm 内，实测后更新）
- 三端共享：一套后端、双模型分工（测量 RF-DETR / 实时 U-Net）
- 追踪性能：micro-handpose **桌面基准 2.2ms**（MediaPipe 同硬件约 2 倍耗时；手机端实测后更新）
- 渲染性能：WebGPU 复杂场景提升 50~70%，WebGL2 自动回退；2026 年起全主流浏览器支持

## 8. 立刻行动清单

1. **今晚**：等训练跑完（80 轮，best mask mAP@50_95 0.6942@ep18），导出 `inference_model.onnx`（opset 17、312×312 固定输入）
2. **明天**：M0 标定 PoC——Java 后端跑通"A4 四角标定 → ONNX 推理 → 输出毫米尺寸"，30 张已知宽度物件实测
3. **后天**：M0 达标（≤±1mm）后做 H5上传页面 + 后端联调；不达标按止损条款退回人工量甲
4. **一周后**：加上 AI预置标尺 + 放大镜微调 + Mask后处理（闭运算+轮廓平滑）
5. **两周后**：启动 H5实时AR（micro-handpose WKWebView 真机验证 → U-Net 量化 → Three.js WebGPU）
6. **一个月后**：启动小程序AR（VKSession 能力验证 → 模型 CDN 分发 → xr-frame）

## 9. 核实来源（2026-09-18 联网）

- micro-handpose（npm，基准/API/兼容性/MIT）：https://www.npmjs.com/package/@svenflow/micro-handpose
- MediaPipe keypoints3D 米制坐标（TF 官方博客）：https://blog.tensorflow.org/2021/11/3D-handpose.html
- Three.js WebGPURenderer 与 WebGL 对比（r176 仍有 WebGL 更快场景）：https://ics.media/en/entry/250501/
- WebGPU vs WebGL 选型（three.js r181，何时 WebGPU 真正占优）：https://threejsresources.com/webgpu/vs-webgl
- Three.js WebGPU 性能实测（千级 ~47% / 万级 ~62%）：https://juejin.cn/post/7506429267829358626
- WebGPU 1.0 + Three.js r170 实测（100K instance 60→90fps）：https://www.youngsam.net/notes/webgpu-1-threejs-r170-browser-3d-game-demo
- RF-DETR 官方（许可/基准/导出）：https://rfdetr.roboflow.com/latest/
- RF-DETR-Seg 发布（Apache 2.0）：https://blog.roboflow.com/rf-detr-segmentation/
- 微信 VisionKit（VKSession 能力清单）：https://developers.weixin.qq.com/miniprogram/dev/framework/visionkit/
- 微信 `wx.createInferenceSession`：https://developers.weixin.qq.com/miniprogram/dev/api/ai/inference/wx.createInferenceSession.html
- ONNX Runtime Web（端侧推理能力与限制）：https://onnxruntime.ai/docs/tutorials/web/
