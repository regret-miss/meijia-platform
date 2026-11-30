# 湖湘非遗 AI 定制穿戴甲平台 - 指甲尺寸精准测量方案评估（RF-DETR-Seg 版）

**版本：** V2.2（V2.1 新增 §4.1 前端交互层；V2.2 并入三端三模式测量架构 §4.2；V2.0 取代 V1.0《双 YOLO 差分尺寸测量方案评估》）
**编制日期：** 2026 年 9 月 16 日（V2.1/V2.2 更新：2026 年 9 月 18 日）
**方案性质：** "RF-DETR-Seg 指甲分割 + A4 参照物标定"精准测量方案的联网核实、可行性评估与落地修正。V1.0 的 YOLOv8 选型因 **AGPL-3.0 传染风险** 弃用，改用 Roboflow **RF-DETR-Seg（Apache 2.0）**
**关联文档：** 《AI 虚拟试戴可行性评估与实施计划》（共用 ONNX Runtime Java 运行时，下称"试戴文档"）；**V2.2 内容已于 2026-09-18 并入试戴文档 V1.1 §8（测量列为阶段 6），本文档保留作为选型与核实底稿**
**目标读者：** 后端、算法、产品
**约束前提：** 零许可成本、Java + Spring Boot、无 Python 微服务（训练在 Python、推理在 Java）、结果服务穿戴甲选码/定制
**适用端（V2.2）：** H5 上传照片（P0）/ H5 实时 AR（P1）/ 小程序 AR（P2），三端三模式见 §4.2

---

## 1. 结论先行

| 判定 | 结论 |
| --- | --- |
| 模型选型 RF-DETR-Seg | ✅ **成立且已核实**。核心模型（Nano~Large）与全部 Seg 检查点为 **Apache 2.0**，商用闭源零许可费、无传染——V1.0 的头号红线（AGPL）就此解除 |
| Nano 规格（33.6M / AP50 63.0 / 3.4ms / 312×312） | ✅ **与官方基准表逐项一致**。但 3.4ms 是 **T4 + TensorRT FP16** 数值；ONNX Runtime Java **CPU FP32** 推理预计数百毫秒级——单张测量场景可接受，实时试戴不可（见 §5.6） |
| 方法论（分割 + 参照物标定 + 尺寸换算） | ✅ 成立，继承 V1.0 已核实的 IEEE DSC 论文背书；"先单类、Java 后处理稳定后再加甲床类"的提醒正确（§7） |
| "亚毫米级"精度 | ⚠️ **不照搬**。视差硬伤与 V1.0 相同（§4），**工程目标仍为 ±1mm**；另增 312 低分辨率输入的掩码边缘量化误差需 M1 实测验证 |
| 方案文本中的两处错误 | ⚠️ `rfdetr==1.2.1` 过时（Seg-Nano 需 ≥1.4，现最新 1.9.x）；"输入需被 14 整除"不准确（规则是 `patch_size × num_windows`，按变体而异，312 本身不被 14 整除）——见 §5.1/5.2 |
| 业务红线 | ⚠️ 不变：结果只能作**建议尺码（advisory）**，写入订单/生产必须人工确认；保留免责声明与隐私合规（§6.2~6.4） |
| 排期 | 仍为试戴主线之后的**阶段 6**；M0 PoC 止损逻辑保留（§7） |
| 前端交互层"AI 预置 + 人工微调"（V2.1 新增） | ✅ 成立且必要（责任边界闭环，§6.2/6.3）；但组件选型须修正：核心拖拽/放大镜交互**自研**，vue3-sketch-ruler 形态不符不引入，h5-ruler 未核实疑不存在；**对外口径锁 ±1mm，禁承诺 ±0.5mm**（§4.1） |
| 三端三模式架构（V2.2 并入） | ✅ 采纳：一套后端、一个模型、三种模式、三端共享；修正三处——①快速模式 ±1.5mm 降为"预估 ±2mm 内，实测后定口径"；②高精度/手动校准统一 **±1mm**（视差上限，±0.5mm 不承诺）；③P1 实时 AR 端侧分割用**轻量 U-Net** 而非 RF-DETR，且无 NMS 后处理须复刻（§4.2） |

**一句话总评：换模型换对了——Apache 2.0 直接消除 V1.0 最大合规风险，Nano 精度（AP50 63.0）远超 YOLOv8n-seg（45.6）。把方案文本里的版本号与整除规则两处错误改掉、按"CPU 单张推理"而非"3.4ms 实时"设定预期，即可按阶段 0→5 落地。**

---

## 2. 方案概述（V2.0 相对 V1.0 的变化）

| 维度 | V1.0（双 YOLOv8） | V2.0（RF-DETR-Seg） |
| --- | --- | --- |
| 分割模型 | YOLOv8-seg / YOLO26n-seg | **RF-DETR-Seg-Nano**（DINOv2 ViT 骨干 + MaskDINO 式分割头） |
| 许可 | AGPL-3.0（商用闭源需企业许可）| **Apache 2.0**（商用自由，含微调后权重归你所有） |
| 输入尺寸 | 640×640 | **312×312**（Nano 默认，可自定义但受整除规则约束） |
| 后处理 | sigmoid(mask系数×proto) + **Java 端 NMS** | **无 NMS**（集合预测）：逐 query argmax 跳背景位 → sigmoid 置信度 → 阈值过滤 → cxcywh→xyxy → mask 裁剪上采样 |
| 预处理 | Letterbox 填充 114 | **squash-resize（不保持宽高比）+ ImageNet 归一化**——与训练一致，不能沿用 YOLO 的 Letterbox |
| 双模型差分 | 模型 A/B 并行差分 | **先单类（指甲）**，Java 链路稳定后再训第二类（甲床）做差分 |
| 训练环境 | Colab T4 | 本地 **RTX 4060 8GB**（batch_size=2 + grad_accum_steps=8）或 Colab T4 |
| A4 标定、JavaCV、ORT Java、±1mm 目标、advisory-only | —— 全部继承不变 —— | |

---

## 3. 模型选型核实（2026-09-16 联网，官方渠道）

### 3.1 许可（决定性问题）

- 官方文档与博客确认：**核心模型（Nano 至 Large）及全部训练/推理代码为 Apache 2.0**；2026-01 随 rfdetr v1.4 发布的 **RF-DETR-Seg 全尺寸检查点（Nano~2XL）均为 Apache 2.0**。
- Apache 2.0 含义：可闭源商用、可修改分发、含专利授权、无 copyleft、无需购买任何企业许可；**你的数据、训练出的权重、外围代码归你所有**。
- 边界两条：① **XL/2XL 检测模型**（非 Seg）需 `rfdetr[plus]`，为 PML 1.0 许可——本项目只用 Seg-Nano，不触碰；② **Roboflow 平台**（托管标注/训练/部署）是独立付费产品，非商用前提——用开源包全程可自托管。
- 对比锚点：YOLOv8-seg / YOLO11 / YOLO26 / YOLOE / YOLOv12 均为 AGPL-3.0。

### 3.2 规格与基准（官方 SAB 复测，T4 TensorRT FP16 bs=1）

| 模型 | COCO AP50 | AP50:95 | 延迟 | 参数 | 输入 |
| --- | --- | --- | --- | --- | --- |
| **RF-DETR-Seg-N** | **63.0** | 40.3 | **3.4ms** | **33.6M** | **312×312** |
| RF-DETR-Seg-S | 66.2 | 43.1 | 4.4ms | 33.7M | 384×384 |
| RF-DETR-Seg-M | 68.4 | 45.3 | 5.9ms | 35.7M | 432×432 |
| YOLOv8-N-Seg（V1.0 候选） | 45.6 | 28.3 | 3.5ms | 3.4M | 640×640 |
| YOLOv8-S-Seg | 53.8 | 34.0 | 4.2ms | 11.8M | 640×640 |

- 用户方案中 Nano 四项数字**逐项属实**。
- 精度优势明确：Seg-N（63.0）比 YOLOv8n-seg（45.6）高 17.4 AP，与 YOLOv8-XL（61.3）同级但输入仅 312。
- 代价：**参数量 10 倍于 YOLO-N**（33.6M vs 3.4M），ViT 骨干对 CPU 不友好（§5.6）。
- 学术背书：论文 arXiv:2511.09554，**ICLR 2026 收录**；GitHub roboflow/rf-detr（6.7k+ stars）官方维护。
- 延迟口径警示：3.4ms 为 **GPU+TensorRT+FP16**；ONNX Runtime Java CPU FP32 下单张预计 **200~800ms 量级**（ViT 312 输入，无官方数字，M1 实测）——测量是"上传照片→异步出结果"的单张流程，秒级可接受。

### 3.3 训练与导出 API（官方核实）

- 微调：`RFDETRSegNano().train(dataset_dir, epochs, batch_size, grad_accum_steps, lr=1e-4, output_dir)`；数据集为 **COCO 格式**（train/valid/test 各含 `_annotations.coco.json`，分割需 `segmentation` 多边形键）。
- 官方显存指引：**维持 total batch = batch_size × grad_accum_steps = 16**（A100 用 16×1，T4 用 4×4）。方案的 2×8=16 符合官方建议；RTX 4060 8GB 是否装得下 33.6M ViT@312 需首日实测（必要时降 batch=1×16）。
- 导出：`model.export(opset_version=17, shape=..., batch_size=1)`——**opset 17 为官方默认值**，方案正确；导出图已 simplify、静态 batch。
- 输出张量（按名称读取）：`dets` [Q,4] cxcywh 归一化 0~1、`labels` [Q,C+1] 原始 logits（含背景位）、`masks` [Q,H,W] mask logits。Q 为查询数（检测 Nano 为 300，Seg 以导出 ONNX 实际形状为准）。

---

## 4. 几何硬伤：视差决定精度上限（继承 V1.0，与模型无关）

透视校正（A4 四角 `warpPerspective`）只纠正**标定平面内**的形变；指甲面比 A4 平面高 10~15mm，不同高带来固有比例误差，任何分割模型都无法消除：

| 物距 H（俯拍） | 高差 d=12mm | 比例误差 ≈ d/(H−d) | 15mm 宽指甲的误差 |
| --- | --- | --- | --- |
| 300mm | 12mm | ~4.2% | ±0.6mm |
| 400mm | 12mm | ~3.1% | ±0.46mm |
| 600mm | 12mm | ~2.0% | ±0.31mm |

- **工程目标 ±1mm**（穿戴甲码差 1~2mm，选码够用）；"亚毫米"仅受控协议下追求，不作对外承诺。
- **拍摄协议（引导页硬性要求）**：俯拍近似垂直、物距 ≥40cm、手指压平指甲朝上、指甲居中（避边缘畸变）、A4 四角完整、光照均匀。
- 参照物：A4（210×297mm）首选，银行卡（85.60×53.98mm）备选。
- 低置信度/标定失败时**返回重拍引导而非给数值**。
- V2.0 新增量化项：312×312 输入下掩码边缘存在像素量化误差（A4 宽 210mm 映射约 0.67mm/像素），与视差同量级——M1 用已知宽度物件实测总误差。

### 4.1 前端交互层："AI 预置 + 人工微调"（V2.1 新增，H5）

**定位：不是"AI 不行让用户上"的补丁，而是高定服务的"专属人工复核环节"。** AI 负责毫秒级提取轮廓并给出建议尺寸，用户只做确认/微调；同时把尺寸责任的边界从"平台背书"转为"用户确认"——与 §6.2/6.3 的 advisory 红线正好闭环。商业逻辑：纯 AI 测量出错=平台背锅；AI 建议+用户确认=责任共担（配合一次免费重做政策）。

**交互流程（铁律：用户永远不从零开始量）**：

1. 拍照/上传 → 后端异步推理（§7 阶段 4 `POST /open/nail/tryon/measure`）返回 mask + 每甲建议尺寸；
2. 前端按 mask **自动预置十指独立拖拽框**（默认吸附 mask 边缘）——用户观感是"AI 已经量好了，我复核一下"，而不是面对空白照片从零拖尺；
3. 点任一甲 → 弹出**局部放大镜**（4x + 十字准星）+ **±0.1mm 步进按钮**（补偿手指触屏精度不足，不依赖悬停）；
4. 逐甲确认 → 前端提交最终像素坐标 → 后端换算毫米（仍 advisory，下单时人工确认）。

**组件选型核实（2026-09-18 联网）：**

| 组件 | 核实结果 | 结论 |
| --- | --- | --- |
| magnifx（ES6 零依赖放大镜） | **真实存在**：同步多缩放、滚轮 1~10x、crosshair、`listener:'click'` | 可选作"查看放大"辅助；但它面向 `<img>` hover/click 查看场景（视觉回归测试起家），**触摸微调核心交互自研**——canvas `drawImage` 局部放大 + 拖拽把手 + 步进按钮，约 300 行，比引库更可控 |
| vue3-sketch-ruler（v3.1.6，MIT） | **真实存在**，但定位是低代码平台/大屏可视化的**页面级缩放标尺+参考线**（PS 式画布工具） | **不引入**：形态是画布缩放引擎，不是"照片上拖拽测量读毫米"，引入徒增复杂度 |
| h5-ruler / `MeasureRuler.js`（xingxiaoyiyio） | **未检索到该仓库，疑似不存在**（搜索仅命中无关 APP/uniapp 插件）；且"滑动刻度尺选值"形态（身高尺式）与"对齐指甲边缘"不符 | **不引用**，上游方案文本中删除 |

**关键技术规范：**

- **触摸事件**：canvas 容器 `touch-action: none`；事件用原生 `addEventListener(..., { passive: false })`（iOS 17.4+ 微信内置浏览器合成绑定可能一次滑动只触发一个 touchmove）；坐标用 `e.targetTouches[0]`（兜底 `changedTouches[0]`），经 `getBoundingClientRect()` 把 CSS 像素换算为 canvas 内部像素（× dpr）。
- **坐标契约（防错位，最高优先级）**：前端提交**透视校正后图像坐标系**的像素坐标 + 甲 ID；`px→mm` 换算只在后端做（`pixelsPerMM` 单一来源）。严禁"标尺画在原图、标定算在校正图"的两张图错位。
- **EXIF 方向（现代浏览器已简化，勿过度工程）**：Chrome 81+ / Safari 13.4+ 的 `drawImage` **自动应用 EXIF Orientation**，再手动旋转会**二次旋转**。统一用 `createImageBitmap(file, { imageOrientation: 'from-image' })` 加载；仅旧 WebView 回退 piexifjs（注意 `piexif.load()` 只接受 binary string，须 `readAsDataURL`——上游方案 `readAsArrayBuffer` 的示例代码跑不通）。`canvas.toBlob('image/jpeg', 0.9)` 重编码顺带**剥离 EXIF（含 GPS，隐私加分）**。
- **压缩红线**：测量图不过度压缩——长边 ≥2000px、quality ≥0.85（A4 宽占满长边时约 0.1mm/px，过度压缩直接吃掉精度预算）；上传前梯度方差模糊检测，不达标引导重拍。
- 放大镜/标尺组件在测量页**动态 `import()`**，不阻塞首屏。

**精度口径（对外承诺红线，修正上游话术）：**

- 上游话术称"用户拖拽会自动忽略透视误差"——**不成立**。人工对边消除的是**边界判断误差**，不消除**视差比例误差**：指甲面高于 A4 平面，标定比例来自纸面，15mm 甲 @400mm 物距仍有 ±0.46mm 系统偏差（§4 表），这与用户对得多准无关。
- 误差预算合计：视差 ±0.46mm + mask 边缘量化 ±0.67mm + 标定/镜头畸变残差 → **总工程目标维持 ±1mm**。
- 视差靠**拍摄协议压缩**而非交互：引导页加"屏幕参考框对齐 A4 短边"锁定物距（≥40cm），必要时后端按已知高差加补偿系数；M0 实测达标前**对外禁用 ±0.5mm 承诺**。
- 指标口径：mAP@50（0.97）是 IoU=0.5 检测框指标，只说明"找得到指甲"，**不能用来暗示毫米级边缘精度**；边缘质量对应 mask mAP@50_95（本轮自训最好 0.69，训练仍在进行）——这恰是"人工复核"存在的理由，话术应坦然引用而非混用。

**修正后比赛话术：**

> "我们采用 AI 预判 + 用户确认的双重测量机制：自研 RF-DETR-Seg 分割模型（mask mAP@50_95 0.69）毫秒级提取指甲轮廓并给出建议尺寸；考虑到穿戴甲定制对精度的极高要求，我们引入交互式复核——用户在放大镜中逐甲微调确认后才生成最终尺寸。开放拍摄条件下工程误差 ±1mm，且最终尺寸由用户确认生成，效率与责任边界同时闭环。"

**小程序端路径（保留但不进主线）**：测量与 H5 共用后端 API（拍照上传 → measure 接口），不在端侧跑模型。`wx.createInferenceSession` 虽支持 ONNX，但 Seg-Nano FP32 约 130MB，远超小程序包体限制（主包 2MB），须 CDN 下载 + 本地缓存 + 版本管理，且端侧需复刻无 NMS 后处理（§5.3）——列为远期增强，不阻塞主线。

**防滥用校验（后端）**：单甲宽合理性区间（约 8~20mm）、十甲尺寸一致性、参照物长宽比校验（A4 = 210:297）——防"打印缩小的 A4"刷大尺码。

### 4.2 三端三模式测量架构（V2.2 并入：一套后端、一个模型、三种模式、三端共享）

**模式矩阵（精度口径已按 §4/§4.1 修正）：**

| 模式 | 参照物 | 原理 | 精度口径 | 推理位置 | 适用 |
| --- | --- | --- | --- | --- | --- |
| 快速 FAST | 无 | MediaPipe 21 关键点按手部比例（指节长度，可叠加用户身高/性别修正）反推 `pixelsPerMM` | **±1.5~2mm（纯预估，实测后定口径）** | 后端（H5 上传）/ 端侧（实时 AR） | 实时 AR、快速预估、选码 |
| 高精度 HIGH_PRECISION | A4 纸/硬币 | OpenCV 四角检测 → `warpPerspective` → `pixelsPerMM` + ONNX 分割 | **±1mm（工程目标，§4 视差上限）** | 后端 Java | H5 上传、定制下单 |
| 手动校准 MANUAL | 用户拖线对齐已知物 | 检测不到参照物/用户不信任 AI 时，拖一条线对齐银行卡/硬币重算 `pixelsPerMM` | **±1mm（同受视差限制）** | 后端 Java | 全场景兜底 |

**对上游三端方案文本的三处口径修正**：① 高精度/手动校准的 **±0.5mm 不作对外承诺**——参照物在纸面、指甲悬于上方，视差上限与 §4 相同；② 快速模式本质是"身体比例估算"，UI 必须明示"预估尺码"；③ 汇报口径"±0.5~1.5mm"改为"快速 ±2mm 内（预估）、高精度 ±1mm（工程目标）"。

**架构（三端共享一个 MeasureService）：**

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

**核心接口（对齐既有路由风格与 advisory 红线）：**

```java
// 测量（mode: FAST | HIGH_PRECISION | MANUAL），复用 §7 阶段 4 异步任务化
POST /open/nail/tryon/measure         // 返回 mask + 每甲建议尺寸 + 置信度
POST /open/nail/tryon/measure/confirm // 用户确认/微调后的最终尺寸（advisory → 用户确认态）
```

- FAST 模式服务端同样可跑：关键点由前端算好随图上传（21×3 浮点，几 KB）或后端补算。
- confirm 是 §6.2"写入订单必须人工确认"红线的落地：AI 结果永远 advisory，确认态才允许进入选码/下单尺寸快照。

**三端实现要点：**

| 端 | 关键技术 | 修正与约束 |
| --- | --- | --- |
| **P0 H5 上传**（1~2 周，最先做） | `<input type="file">` → 后端推理 → §4.1 人工微调层 → 确认下单 | 组件/EXIF/坐标契约以 §4.1 为准（magnifx 仅辅助、piexifjs 仅旧 WebView 兜底）；接口走 `/open/nail/tryon/*` |
| **P1 H5 实时 AR**（2~3 周） | `@mediapipe/tasks-vision` LIVE_STREAM + 端侧分割 + Canvas 尺寸叠加 | **端侧分割用轻量 U-Net（试戴文档 S2 路线），不用 RF-DETR**——ViT@312 在手机 WASM/WebGPU 单帧数百 ms~秒级，"INT8 量化到 30~40MB"未经本模型验证（ViT 量化掉点风险）；每 2~3 帧推理一次；WebGL 上下文预算 ≤2（试戴文档 §2.6 硬约束），ORT WASM 不占 GPU 上下文、WebGPU delegate 引入前须验证；**"首次银行卡校准 30 秒"只在该物距成立**——手前后移动比例即失效，须用关键点尺度传播（校准只定 landmark→mm 比例系数）；要高精度时引导"定格一张走 P0 通道" |
| **P2 小程序 AR**（2~3 周，最后做） | VisionKit `VKSession`（手部关键点）+ `wx.createInferenceSession` + xr-frame | ① VKSession 手部关键点能力按基础库版本**先验证再立项**（无则回退拍照上传）；② Seg-Nano FP32 ≈130MB **远超小程序包体**（主包 2MB）：必须 CDN 下载 + 本地缓存 + 版本管理，且端侧复刻无 NMS 后处理（§5.3）；③ 低端机掉帧即降级 P0 拍照通道；④ 试戴文档"小程序不跑 AR"是**试戴**侧决策，测量侧上 P2 须单独立项验证，不默认继承 |

**共享后端设计：**

- Provider 开关沿用试戴文档 §7.3 YAML 契约（`local-onnx | roboflow` + fallback + 熔断），`input-size: 312`。
- `OrtSession` 线程安全，`Semaphore(4)` 限流并发；测量为低频单张任务，CPU FP32 单张 200~800ms（§5.6）。
- **后处理修正**：RF-DETR 是 DETR 系，**无 NMS**——逐 query argmax（跳背景）→ sigmoid → 阈值 → cxcywh→xyxy → mask 裁剪上采样（§5.3）；上游文本"NMS 过滤重叠框"一句删除。
- 尺寸换算唯一入口在后端（`pixelsPerMM` 单一来源），前端只提交坐标（§4.1 坐标契约）。

**里程碑（P0 即 §7 阶段 0→4.5，内含 M0 止损闸门）：**

| 阶段 | 时间 | 任务 | 验收 |
| --- | --- | --- | --- |
| P0 | W1~W4 | §7 阶段 0→4.5：M0 止损 → 数据 → 微调 → 导出 → Java 集成 → 前端微调层 | 端到端出毫米尺寸；实测 ≤±1mm（M0 闸门不过即止损） |
| P1 | W5~W7 | H5 实时 AR：MediaPipe + U-Net 端侧 + 银行卡比例校准 + 关键点尺度传播 | 中高端机 ≥24fps；快速模式实测误差收敛后固化口径 |
| P2 | W8~W10 | 小程序 AR：VKSession 能力验证 → 端侧推理 → 降级策略 | 微信内可用；所有失败链路落到 P0 |
| 联调 | W11+ | 三端联调 + 比赛演示 | "上传/伸手 → 测量 → 确认 → 下单"全流程闭环 |

**修正后汇报要点**：三端协同叙事保留（"一个模型、一套后端、三端共享模型复用/逻辑复用/订单复用"）；关键数据改为——检测框 AP50 0.97（定位能力）、mask mAP@50_95 0.69（边缘质量，训练仍在进行）、快速模式为预估口径（±2mm 内，实测后更新）、高精度工程目标 ±1mm。

---

## 5. 工程修正清单（对《指甲尺寸精准测量方案 V1.0》文本）

| # | 方案原文 | 修正 | 依据 |
| --- | --- | --- | --- |
| 5.1 | `rfdetr==1.2.1` | **改用 ≥1.4、建议锁最新稳定版（现 1.9.x）**。RF-DETR-Seg Nano~2XL 检查点自 v1.4 起发布，1.2.1 装不上 `RFDETRSegNano`；1.9.0 起增广后端会随是否安装 Albumentations 漂移，训练脚本显式传 `augmentation_backend="torchvision"` 保证可复现 | 官方 changelog / 发布博客 |
| 5.2 | "输入尺寸需被 14 整除" | **不准确**。官方规则：每边可被 **`patch_size × num_windows`** 整除（按变体而异，如 Medium 为 32；patch_size 典型 14/16）。反证：Nano 默认输入 312 并不被 14 整除。落地做法：**直接用默认 312 导出**，自定义分辨率时以导出期报错/文档为准 | 官方 export 文档 |
| 5.3 | Java 端"NMS 与掩码解码"（沿 V1.0 思路） | **DETR 系无 NMS**。Java 后处理改为：逐 query `argmax(labels)`（跳过背景位）→ `sigmoid` 取分 → 阈值过滤 → `cxcywh→xyxy` 反归一化到原图 → 对应 mask 裁剪、双线性上采样、**以 0 为阈值二值化**（官方后处理语义）。逻辑比 YOLO 更简单，但 mask 上采样要自己做 | 官方 DeepStream 部署文 / API 参考 |
| 5.4 | 预处理 Letterbox 填充 114（沿 V1.0） | **不适用 RF-DETR**。官方管线为 **squash-resize（直接缩放到 312×312，不保持宽高比）+ ImageNet mean/std 归一化**；训练/推理预处理必须逐位一致，否则精度崩塌 | DeepStream 配置 `maintain-aspect-ratio=0` + 社区实测教训 |
| 5.5 | FP16/半精度部署想法 | **Java 侧保持 FP32**。ViT 骨干 LayerNorm 在 FP16 下数值不稳定，社区实测出现"模型无输出"级崩塌；312 输入 FP32 的 CPU 开销增量可接受 | 部署实战记录 |
| 5.6 | "3.4ms 所以很快"预期 | 3.4ms 是 T4+TensorRT FP16；**ORT Java CPU FP32 单张预计 200~800ms**。测量流程按"异步任务 + 前端 loading"设计（复用 experience 任务轮询模式），不做实时；**试戴链路的实时分割 S2 仍用轻量 U-Net，不因本文档改选 RF-DETR** | §3.2 口径分析 |
| 5.7 | ONNX Runtime / JavaCV | 继承 V1.0 已核实结论：ORT 统一 **1.25.0**（Windows VC 14.42 坑与 JDK 缓解阶梯见试戴文档 §7.3）；JavaCV 只引 `opencv` + 目标平台 classifier，**禁用 `javacv-platform`**；纯 Java FloatBuffer 构建 NCHW，无需 Nd4j | V1.0 §5 |
| 5.8 | T4 服务器约 1700 元/月 | 量级合理（各云厂商 T4 包月大致千元级），但**非必需**：测量是低频单张任务，先在现有后端服务器 CPU 跑 FP32（日活百级完全够），QPS 上来了再评估 GPU——与"零成本起步"前提一致 | 云厂商报价量级 |
| 5.9 | 数据集 `nails_segmentation` 115 张（CC BY 4.0）+ `NailsMachine` 1.11k | 前者已在 V1.0 核实（Roboflow Universe，二值指甲 mask，CC BY 4.0 可训）；**后者下载时需核实许可证与标注格式**（COCO 多边形）；自有 200~300 张需覆盖深肤色/长甲/多甲型，标注用 Roboflow 免费额度或 CVAT | V1.0 §3 + 待核 |

---

## 6. 合规与业务红线

### 6.1 许可（V1.0 头号风险 → 已解除）

- V1.0 的 AGPL-3.0 三选一困境（买企业许可 / 换 Apache 实现 / 仅内部试点）随选型 RF-DETR-Seg **整体消解**：Apache 2.0 允许闭源商用、无 copyleft、微调产物归己。
- 保留两条纪律：① 只用 **Seg Nano~Large**（Apache 2.0），不引入 XL/2XL 检测模型（PML 1.0）；② 训练部署全程走开源 `rfdetr` 包，不绑定 Roboflow 付费平台。

### 6.2 AI 不做业务写入（不变）

测量结果只作**建议尺码（advisory）**返回；写入订单/生产尺寸字段必须人工确认——平台既有红线。

### 6.3 尺寸承诺责任（不变）

保留"不代表实物尺寸"免责声明；测量供数给定制生产需**人工复核** + 文案"建议尺码，下单前请与客服确认"。

### 6.4 隐私（不变）

手部照片 + 人体尺寸属敏感个人信息：明示用途、留存策略、支持删除，沿用平台既有隐私合规口径。

---

## 7. 落地计划（吸收方案阶段 0~5，叠加 M0 止损）

| 阶段 | 内容 | 验收 |
| --- | --- | --- |
| **阶段 0 环境（0.5 天）** | 训练机：Python≥3.10 + `pip install "rfdetr[onnx]"`（≥1.4，锁 1.9.x）+ CUDA（RTX 4060）；推理机：Microsoft OpenJDK 21 + ORT 1.25.0 + JavaCV opencv（平台 classifier），空 session 冒烟 | 三端环境各跑通 hello-world |
| **M0 标定 PoC（1 周，止损点，继承 V1.0）** | A4 四角标定（`findContours`→`approxPolyDP`→`warpPerspective`→`pixelsPerMM`）+ 复用试戴 S2 U-Net mask 测甲宽；固定机位俯拍 30 张，已知宽度物件验证 | 误差 **≤±1mm**；不达标即止损，退回"人工量甲宽 + 客服选码"，**不进入后续阶段** |
| **阶段 1 数据集（2 天）** | 公开集 + 自有拍摄合并为 COCO 格式（train/valid/test 三目录 + `_annotations.coco.json`，polygon 标注）；**先只标单类 nail**；显式 `augmentation_backend="torchvision"` | ≥400 张训练图；导出校验脚本通过 |
| **阶段 2 微调（2~3 天）** | `RFDETRSegNano().train(batch_size=2, grad_accum_steps=8, lr=1e-4, epochs≈50~100)`；8GB 显存首日实测，OOM 则 batch=1×16 或降 epochs 早停 | 验证集 AP50 达标（目标 >90，自有域）；FP16 训练不开 |
| **阶段 3 导出（1 天）** | `model.export(opset_version=17, shape=(312,312), batch_size=1)`；Python vs ONNX Runtime 数值一致性 <1e-4；记录 `dets/labels/masks` 实际形状与 Q 值 | 一致性通过；输出契约写入 YAML（同试戴文档 §7.3 模式） |
| **阶段 4 Java 集成（3~4 天）** | 预处理（squash-resize+ImageNet 归一化）→ 推理 → §5.3 后处理 → mask 轮廓 `minAreaRect` → `pixelsPerMM` 换算；熔断（超时/异常回退人工流程）；`POST /open/nail/tryon/measure` 异步任务化（复用 experience 轮询模式） | 端到端 P95 ≤3s；与 Python 参考实现结果一致 |
| **阶段 4.5 前端人工微调层（2~3 天，V2.1 新增）** | 自研 canvas 拖拽确认组件（十指独立框、mask 吸附预置、局部放大镜、±0.1mm 步进）；EXIF 自动方向/压缩/模糊门禁（§4.1）；坐标契约（前端提交校正后图像坐标）；测量页动态 `import()` | 真机矩阵（iOS 微信/Safari/安卓微信/Chrome）完成"预置→微调→确认"全流程；AI 预置命中率高（多数甲无需大幅微调） |
| **阶段 5 部署与第二类（择机）** | 现有服务器 CPU FP32 起步（不购 GPU）；灰度收集真实误差；**Java 链路稳定 ≥2 周后**再训甲床第二类做差分（长度/弧面测量），复用同一管线 | 尺码推荐与人工客服判断一致率 ≥90%，才启动双类 |

**总投入约 12~15 天（不含 M0 止损判定等待）**；GPU 服务器采购从"必需"降为"QPS 触发后评估"。
**V2.2 注**：阶段 0~4.5 即三端方案的 **P0（H5 上传）**；P1 实时 AR / P2 小程序 AR 的排期、技术修正与验收见 §4.2 里程碑表。

---

## 8. 风险清单

| # | 风险 | 等级 | 对策 |
| --- | --- | --- | --- |
| R1 | ~~AGPL-3.0 传染~~ | **已解除** | 选型 RF-DETR-Seg（Apache 2.0，§3.1）；纪律：不碰 XL/2XL 检测模型（PML 1.0） |
| R2 | 视差精度上限：指甲面高于 A4 平面 10~15mm，随手拍误差轻松 >1mm | 高 | 工程目标 ±1mm；拍摄协议硬约束（§4）；M0 止损 |
| R3 | **CPU FP32 延迟数百 ms**，被误当作实时能力规划进试戴链路 | 中 | 测量按异步单张任务设计（§5.6）；实时试戴 S2 维持 U-Net 不变 |
| R4 | 预处理/归一化与训练不一致导致精度崩塌；FP16 部署致 ViT 输出无界 | 中 | §5.4/5.5：squash-resize+ImageNet 归一化写进 YAML 契约；Java 侧锁 FP32；数值一致性校验（阶段 3）作为闸门 |
| R5 | 8GB 显存微调 33.6M ViT OOM；公开集无"甲床"类标注、自有标注工时 | 中 | batch=1×16 或 Colab T4；先单类（标注量减半），CVAT/SAM 预标注辅助 |
| R6 | 结果写入订单/生产触碰红线、尺寸承诺纠纷 | 高 | advisory-only + 人工确认 + 免责声明（§6.2/6.3）——继承 V1.0，不因换模型变化 |
| R7 | 前端交互崩坏（用户放弃微调或乱确认）；打印缩小 A4 作弊刷尺码 | 中 | AI 预置默认对齐把微调量压到最小；放大镜+步进按钮补偿触屏精度；交互不过关时降级为"AI 数值 + 数字微调滑杆"；后端合理性校验（单甲 8~20mm、A4 长宽比 210:297）（§4.1） |
| R8 | P1/P2 端侧推理不可行或分发受阻：ViT 前端推理过慢、130MB 模型塞不进小程序、VKSession 手部关键点能力不确定 | 中高 | P1 分割改轻量 U-Net（复用试戴 S2）；P2 CDN 下载+缓存+版本管理、VKSession 能力前置验证；所有失败链路降级 P0 拍照上传（§4.2） |

---

## 9. 参考资料（2026-09-16 核实）

- RF-DETR 官方文档（许可 FAQ/安装/导出/基准）：https://rfdetr.roboflow.com/latest/
- RF-DETR-Seg 官方基准表（Seg-N 63.0 AP50 / 3.4ms / 33.6M / 312×312，SAB 复测口径）：https://rfdetr.roboflow.com/latest/learn/benchmarks/
- ONNX 导出文档（opset 17 默认、shape 整除规则 patch_size×num_windows）：https://rfdetr.roboflow.com/latest/learn/export/
- "RF-DETR Is Free to Use Commercially (Apache 2.0)"（Roboflow 官方博客，2026-03）：https://blog.roboflow.com/rf-detr-is-free-to-use-commercially/
- RF-DETR-Seg Nano~2XL 发布（v1.4 起 Apache 2.0 检查点，2026-01）：https://blog.roboflow.com/rf-detr-segmentation/
- 论文 RF-DETR: Neural Architecture Search for Real-Time Detection Transformers（ICLR 2026）：https://arxiv.org/abs/2511.09554
- DeepStream 部署 RF-DETR（无 NMS 后处理、squash-resize、sigmoid+argmax 解码示例，2026-07）：https://blog.roboflow.com/rf-detr-nvidia-deepstream/
- rfdetr PyPI（最新版本序列与导出扩展）：https://pypi.org/project/rfdetr/
- FP16 下 ViT 骨干崩塌与预处理一致性教训（部署实战记录）：https://gnidinger.tistory.com/1350
- Twin YOLOv8 差分测量论文（DSC 算法，方法论背书保留）：https://ieeexplore.ieee.org/document/11497387
- ONNX Runtime Java 入门与 1.25.0 路线图：https://onnxruntime.ai/docs/get-started/with-java.html
- Roboflow Universe 指甲分割数据集（FingernailSegment，115 张，CC BY 4.0）：https://universe.roboflow.com/

**前端交互层（§4.1，2026-09-18 核实）**
- Magnifx 放大镜库（ES6 零依赖、同步多缩放、crosshair、click 触发；本项目仅作查看辅助）：https://agconsulting.altervista.org/basta-librerie-pesanti-come-zoommare-lo-stesso-punto-di-piu-immagini-con-magnifx/
- vue3-sketch-ruler（npm v3.1.6，MIT；页面级缩放标尺引擎，形态不符本项目不采用）：https://www.npmjs.com/package/vue3-sketch-ruler
- 微信小程序 AI 推理 `wx.createInferenceSession`（支持 ONNX；130MB 级模型须自管下载与缓存，故不进主线）：https://developers.weixin.qq.com/miniprogram/dev/api/ai/inference/wx.createInferenceSession.html

**三端三模式（§4.2，2026-09-18 并入）**
- MediaPipe Hand Landmarker（21 关键点/世界坐标，快速模式比例估算与实时追踪）：https://ai.google.dev/edge/mediapipe/solutions/vision/hand_landmarker
- ONNX Runtime Web（WASM/WebGPU 端侧推理能力与限制）：https://onnxruntime.ai/docs/tutorials/web/
- 微信小程序 VisionKit（VKSession 能力清单，手部关键点支持须按基础库版本验证）：https://developers.weixin.qq.com/miniprogram/dev/framework/visionkit/
