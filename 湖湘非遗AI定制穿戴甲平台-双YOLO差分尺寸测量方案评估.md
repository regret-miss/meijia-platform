# 湖湘非遗 AI 定制穿戴甲平台 - 双 YOLO 差分尺寸测量方案评估

**版本：** V1.0
**编制日期：** 2026 年 9 月 16 日
**方案性质：** "双 YOLOv8 指甲分割 + 参照物标定"精准测量方案（A4 标定 → 双模型 → Java 推理 → 尺寸换算）的联网核实、可行性评估与落地修正
**关联文档：** 《AI 虚拟试戴可行性评估与实施计划》（共用 ONNX Runtime Java 运行时与 S2 分割能力，下称"试戴文档"）
**目标读者：** 后端、算法、产品
**约束前提：** 零授权成本起步、Java + Spring Boot、无 Python 微服务、结果服务穿戴甲选码/定制

---

## 1. 结论先行

| 判定 | 结论 |
| --- | --- |
| 方法论（双模型差分 + 参照物标定） | ✅ **成立**，有 IEEE 2026 论文背书（DSC 算法，MAE ±0.3mm） |
| "亚毫米级"精度 | ⚠️ **不可照搬**。±0.3mm 是论文受控采集条件下的数字；"随手拍 + A4 标定"存在视差硬伤（§4），**工程目标定为 ±1mm**（穿戴甲码差 1~2mm，选码够用） |
| 技术栈（Java + ORT + JavaCV，无 Python 微服务） | ✅ 成立，与试戴链路统一；三处细节需修正（§5） |
| ⚠️ **AGPL-3.0 合规** | ultralytics（YOLOv8/YOLO26）代码与官方权重为强传染许可，**商用闭源需购买企业许可或换 Apache-2.0 实现**（§6.1） |
| ⚠️ **业务红线** | 测量结果只能作**建议尺码（advisory）**，写入订单/生产必须人工确认；尺寸承诺需免责与人工复核（§6.2/6.3） |
| 排期建议 | 排在试戴主线之后作为**阶段 6**；M0 PoC（复用 S2 U-Net 测甲宽验证 ±1mm）失败即止损（§7） |

**一句话总评：方法学与架构是对的，先把"±1mm 工程目标 + AGPL 决断 + advisory-only"三件事定下来，再按 M0→M1→M2 投入。**

---

## 2. 原方案概述（评估对象）

1. **拍照引导与标定**：引导用户将手平放在标准 A4 纸上拍摄；后端 JavaCV 找 A4 最大轮廓（`findContours`）→ 四边形逼近取角点（`approxPolyDP`）→ 透视校正（`getPerspectiveTransform` + `warpPerspective`）→ `pixelsPerMM` = A4 像素宽 / 210mm。
2. **双 YOLOv8 训练与导出**：模型 A 分割整个指甲单元（含白色游离缘）、模型 B 分割甲床（粉色部分），差分分析；导出参数 `format="onnx", dynamic=True, opset=12, simplify=True, imgsz=640`。
3. **Java 推理**：Maven 引 `onnxruntime` 1.17.0 + `javacv-platform` 1.5.10；640×640 Letterbox（填充 114）预处理 → NCHW `FloatBuffer`；双 `OrtSession` 并行推理；Java 端实现 NMS 与掩码解码。
4. **尺寸换算**：掩码 → `findContours` → `minAreaRect` 像素宽高 → 除以 `pixelsPerMM` 得毫米值 → 存库关联用户与设计图，供下单流程使用；低置信度返回重拍引导。

---

## 3. 论文出处核实（数字属实，适用条件有限制）

- **出处属实**：IEEE AIEI 2026（2026-03-26~28 会议，2026-05-05 收录）"Accurate Measurement of Nail Overgrowth with Twin YOLOv8 Segmentation Models for Gamified Disease Prevention in Rural Schools"，提出 **DSC（Dual Segmentation Caliper）**算法：双 YOLOv8-seg 并行（模型 A 分割整个指甲单元、模型 B 分割粉色甲床/甲板），ROI 内差分坐标分析，mAP50 0.993，**MAE ±0.3mm（亚毫米）**。
- **适用差异三点**：
  1. 论文场景是儿童指甲修剪检测（Smart-Groom 游戏化应用），测量对象是**游离缘过度生长**；穿戴甲需要的是**甲床宽/长/形状**——测量对象不同，方法学可迁移；
  2. 论文的拍摄协议、ROI 定义与标定方式在 IEEE 付费墙内，**±0.3mm 不可直接照搬**；
  3. 论文数据集未公开，双模型的两类实例标注需自行生产（见 §7 成本提示）。

---

## 4. 几何硬伤：视差决定精度上限（原方案未提）

透视校正（A4 四角 `warpPerspective`）只能纠正**标定平面内**的形变；而指甲面在手指顶部，**比 A4 平面高 10~15mm**（手指厚度）。两平面不同高带来固有的比例误差，透视变换无法消除：

| 物距 H（俯拍） | 高差 d=12mm | 比例误差 ≈ d/(H−d) | 15mm 宽指甲的误差 |
| --- | --- | --- | --- |
| 300mm | 12mm | ~4.2% | ±0.6mm |
| 400mm | 12mm | ~3.1% | ±0.46mm |
| 600mm | 12mm | ~2.0% | ±0.31mm |

**结论与对策：**

- **工程目标定为 ±1mm**。穿戴甲尺码档位差通常 1~2mm，±1mm 对选码完全够用；"亚毫米"只在受控协议下追求，不作为对外承诺。
- **拍摄协议（引导页硬性要求）**：相机俯拍（近似垂直）、物距 ≥40cm、手指压平指甲朝上、指甲位于画面中心区域（规避手机主摄 1~3% 边缘畸变）、A4 四角完整可见、光照均匀无强阴影。
- 参照物：A4 纸（210×297mm）首选；标准银行卡（85.60×53.98mm）为备选——原方案尺寸数字均正确。
- 低置信度拒识（参照物被遮挡/非俯拍/轮廓不闭合）时**返回重拍引导而非给出数值**。

---

## 5. 工程修正清单（对原方案）

| 原方案 | 修正 | 依据 |
| --- | --- | --- |
| ONNX Runtime 1.17.0 | **统一用 1.25.0**（`com.microsoft.onnxruntime:onnxruntime:1.25.0`，2026-04 正式版），与试戴链路同一运行时；Windows 首日跑空 session 冒烟（VC 14.42 JDK 兼容坑，缓解阶梯：换 Microsoft OpenJDK 21 / Temurin → 装 VC++ Redistributable v14.44+） | 试戴文档 §7.3 已核实 |
| `javacv-platform` 1.5.10 | **不要用 `-platform` 全平台包**——会拉入所有平台的原生库（OpenCV/FFmpeg 等），依赖膨胀数 GB。只引 `opencv` + 目标平台 classifier（如 windows-x86_64 / linux-x86_64），或按部署平台拆分 profile | Maven 依赖树 |
| "必须重写 `_forward_once`，否则缺掩码分支" | **过时**：官方 `model.export(format="onnx", imgsz=640, simplify=True)` 对 seg 模型是标准支持（2024 年实战文章单命令导出成功）；IR 版本兼容问题在 ORT 1.25 下不存在。仅当自定义模型头时才需要改导出逻辑 | ultralytics 官方文档 + 实战 |
| `dynamic=True` | **建议固定 640**：动态尺寸使后处理形状校验复杂化，固定尺寸利于批处理与校验 | 官方导出参数 |
| opset=12 | 可保留（兼容性稳妥）；新版 ultralytics 导出还支持 `nms=None`（原始 one-to-many 输出，部署端 NMS）/ `nms=False`（NMS-free one-to-one 头） | 官方导出参数表 |
| Java 端 NMS + 掩码解码 / Letterbox 填充 114 / `OrtSession` 线程安全但 `Result` 每请求独立关闭 / Raster 直接操作像素 | **全部正确，保留**。掩码合成：`sigmoid(mask系数 × proto掩码)`；预处理按**通道平面填充**（R 面→G 面→B 面，每面行优先）构建 `FloatBuffer`，无需 Nd4j/OpenCV Mat 参与张量化 | ORT Java API |

---

## 6. ⚠️ 合规与业务红线（比技术更优先）

### 6.1 AGPL-3.0 传染（决策项）

- ultralytics（YOLOv8/YOLO26 及后续）的**代码与官方预训练权重均为 AGPL-3.0**，商用闭源服务存在强传染合规风险。
- 三选一：
  1. 购买 **Ultralytics Enterprise License**（付费，违背零成本前提）；
  2. 改用 **Apache-2.0** 的实例分割实现：MMDetection（Mask R-CNN/CondInst）、PaddleDetection（PP-YOLOE-seg）——CPU 推理更慢但许可干净；
  3. 仅内部试点使用（不对外商用），同步评估。
- 注意：**试戴链路的自训 U-Net 不受影响**（无 ultralytics 依赖）；本红线只在测量链路引入 YOLO 时成立。

### 6.2 AI 不做业务写入

- 测量结果只能作为**建议尺码（advisory）**返回给用户；写入订单/生产尺寸字段必须由**人工确认**完成——沿用平台既有红线。

### 6.3 尺寸承诺责任

- 现有 3D 展示 Manifest 免责声明"3D 模型仅用于视觉体验，不代表实物尺寸"仍然有效且必须保留；测量功能若要为"定制生产"供数，需增加**人工复核环节** + 免责文案（"建议尺码，下单前请与客服确认"），避免尺寸误差引发返工纠纷。

### 6.4 隐私

- 手部照片 + 人体尺寸属敏感个人信息：明示用途（仅用于尺码推荐）、留存策略、支持删除——沿用平台既有隐私合规口径。

---

## 7. 落地阶段（建议排在试戴主线之后，作为阶段 6）

| 子阶段 | 内容 | 验收 |
| --- | --- | --- |
| **M0 PoC（1 周，止损点）** | A4 四角标定（`findContours` → `approxPolyDP` → `warpPerspective` → `pixelsPerMM`）+ 复用试戴 S2 U-Net mask 测**甲宽**（单模型，不训新模型）；固定机位俯拍 30 张，用已知宽度物件标定验证 | 已知宽度物件实测误差 **≤±1mm**；不达标则止损，退回"引导用户人工量甲宽 + 客服选码"流程 |
| **M1 双模型（2~3 周）** | 标注两类实例（nail unit / nail bed）→ 训练（YOLO26n-seg，Colab 免费 T4 可跑小数据集）或 Apache-2.0 替代 → ONNX 固定 640 导出（数值误差 <1e-5 校验）→ Java 双 `OrtSession` 并行推理（官方 CPU 基准 YOLO26n-seg 640 ≈ 53ms，双模型 ~110ms，异步可接受） | 自有测试集各指宽度 MAE **≤±1mm** |
| **M2 集成（1 周）** | `POST /open/nail/tryon/measure`（复用试戴鉴权/限流/租户体系）；返回建议尺码 + 置信度；低置信度返回重拍引导；结果仅 advisory，供下单的尺寸走人工确认 | 尺码推荐与人工客服判断一致率 ≥90% |

**数据成本提示（"零成本"的真实边界）**：公开数据集（Roboflow Universe `FingernailSegment` 约 115 张、`DigiManiSeg` 等）均为**二值指甲 mask，不含"甲床 vs 指甲单元"两类实例标注**——双模型的两类标注是真实工时成本（自有照片需覆盖深肤色/长甲/侧视角/多甲型）；论文数据集未公开（IEEE 付费墙）。训练算力可用 Colab 免费 T4（时间受限但零成本）。

---

## 8. 风险清单

| # | 风险 | 等级 | 对策 |
| --- | --- | --- | --- |
| R1 | **ultralytics（YOLOv8/YOLO26）为 AGPL-3.0**，商用闭源服务有强传染合规风险 | 高 | 内部试点可用；商用前购买 Ultralytics 企业许可，或改用 Apache-2.0 实现（MMDetection Mask R-CNN、PP-YOLOE-seg）——见 §6.1 |
| R2 | 测量精度视差硬伤：指甲面高于 A4 平面 10~15mm，透视校正无法消除，随手拍误差轻松 >1mm | 高 | 工程目标定 ±1mm（选码够用）；拍摄协议强制俯拍 + 物距 ≥40cm + 手指压平 + 指甲居中——见 §4 |
| R3 | 测量结果写入订单/生产触碰"AI 不做业务写入"红线；尺寸承诺引发返工责任 | 高 | 测量仅返回**建议尺码（advisory）**；生产尺寸人工确认；保留"不代表实物尺寸"免责声明——见 §6.2/6.3 |
| R4 | M0 标定 PoC 达不到 ±1mm（光照/手抖/纸面反光等现实条件） | 中 | M0 为止损点：不达标即放弃自动测量，退回人工量甲宽 + 客服选码，不追加投入 |
| R5 | 双模型两类实例标注工时超预期 | 中 | 先用 Roboflow 免费标注工具 + SAM 辅助预标注；仅标注 M1 必需的最小集（≥300 张，覆盖 §7 要求） |

---

## 9. 参考资料

- Twin YOLOv8 差分测量论文（DSC 算法，mAP50 0.993、MAE ±0.3mm，IEEE AIEI 2026）：https://ieeexplore.ieee.org/document/11497387
- ultralytics 实例分割官方文档（导出/参数/YOLO26 基准，含 CPU ONNX 53.3ms）：https://docs.ultralytics.com/zh/tasks/segment/
- ultralytics AGPL-3.0 许可与商用授权说明：https://www.ultralytics.com/license
- YOLOv8-seg → ONNX 导出实战（opset=12 单命令成功，IR 版本兼容处理）：https://blog.csdn.net/kanef1/article/details/141711074
- ONNX Runtime Java 入门（OrtEnvironment/OrtSession/Result）：https://onnxruntime.ai/docs/get-started/with-java.html
- ONNX Runtime 发布路线图（1.25.0，2026-04 正式发布）：https://onnxruntime.ai/roadmap
- Windows VC 14.42 与 JDK 发行版 UnsatisfiedLinkError 备注（DJL 文档）：https://docs.djl.ai/master/engines/onnxruntime/onnxruntime-engine/index.html
- Roboflow Universe 指甲分割数据集（FingernailSegment，CC BY 4.0）：https://universe.roboflow.com/
- YOLOv8-seg 掩码几何量提取方法综述（最小外接圆/PCA 主轴/标定换算）：https://wenku.csdn.net/answer/2suctcvpkh91
