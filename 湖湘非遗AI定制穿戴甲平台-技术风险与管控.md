# 湖湘非遗 AI 定制穿戴甲平台 - 技术风险与管控

**版本：** V1.0
**编制日期：** 2026 年 9 月 16 日
**文档性质：** 风险登记册（Risk Register）+ 控制措施，覆盖 3D 展示、AR 实时试戴、指甲尺寸精准测量三条技术线，以及支撑它们的后端任务链、合规与部署环境
**上游依据：**
- 《3D 与 AR 代码开发设计》V2.1（阶段 0 已落地代码审查结论、五阶段路线图）
- 《AI 虚拟试戴可行性评估与实施计划》V1.0（风险 #1~#14、三大硬仗 §7.1~7.3）
- 《指甲尺寸精准测量方案评估》V2.0（RF-DETR-Seg 版，风险 R1~R6）
- `ruoyi-ai-main` 仓库既有工程约束（project memory：红线、迁移、环境）

---

## 1. 风险评估方法

**等级 = 可能性 × 影响**，各按 高/中/低 三档：

| | 影响：低 | 影响：中 | 影响：高 |
| --- | --- | --- | --- |
| **可能性：高** | 中 | 高 | 高 |
| **可能性：中** | 低 | 中 | 高 |
| **可能性：低** | 低 | 低 | 中 |

- **高**：必须有明确控制措施 + 阶段验收门槛，未落地控制不得进入对应阶段
- **中**：需有对策与监测指标，纳入迭代跟踪
- **低**：记录在案，出现征兆时按预案处理

**控制类型标注：** P=预防（Preventive）、D=检测（Detective）、C=纠正/应急（Corrective）。每条高风险至少一个 P + 一个 C。

---

## 2. 风险总览（Top 10）

| # | 风险 | 等级 | 所属域 |
| --- | --- | --- | --- |
| TR-01 | iOS 微信内置浏览器 `getUserMedia` 平台级不可用，而微信恰是主力入口 | **高** | 环境兼容 |
| TR-02 | Roboflow 免费额度（15k 推理/月）逐帧实时分割约 16 分钟耗尽 | **高** | 分割供给 |
| TR-03 | 视差决定测量精度上限，随手拍误差轻松 >1mm | **高** | 测量 |
| TR-04 | 测量/试戴结果触碰业务红线（AI 写操作、尺寸承诺） | **高** | 合规 |
| TR-05 | 手部照片 + 人体尺寸属敏感个人信息，泄露即合规事故 | **高** | 隐私 |
| TR-06 | 中低端手机实时 AR 帧率不达标（45~80ms/帧） | 中 | 性能 |
| TR-07 | 分割模型泛化差（深肤色/长甲/侧视角），演示翻车 | 中 | 模型 |
| TR-08 | ONNX Runtime Java 在 Windows + JDK 21 的 `UnsatisfiedLinkError` | 中 | 部署 |
| TR-09 | 第三方开源资产许可证未核实即魔改（chromaTip / Hiep25） | 中 | 许可 |
| TR-10 | Tripo Hero 计费路径重复扣费或外部服务不可用 | 中 | 后端 |

---

## 3. 风险登记册（按域）

### A. 3D 渲染与真实感（阶段 0/1/3）

| # | 风险 | 可能性 | 影响 | 等级 | 控制措施 |
| --- | --- | --- | --- | --- | --- |
| A1 | `iridescence` 是程序化光学近似，猫眼"一字高光"/镭射碎闪达不到照片级，用户预期落差 | 中 | 中 | 中 | **P**：阶段 1 按"演示级"交付并在产品文案明示边界；程序化 `anisotropy + anisotropyRotation`（标量方案，零素材成本）补一字高光。**C**：市场提出"照片级"诉求后启动轨道 B——实拍甲板交叉偏振采集 PBR 贴图集（素材任务，不阻塞排期） |
| A2 | `anisotropyMap` 通道语义误用（第三方指南"灰条纹贴图"是错误做法，方向向量解析为斜向） | 中 | 中 | 中 | **P**：首选不用贴图的标量方案；确需贴图时按官方语义填 R/G 方向、B 强度（中性=128 灰）。**D**：验收标准"转动模型高光沿甲片长轴收束"，方向异常即判失败 |
| A3 | 材质与 0 互跨（clearcoat/iridescence/anisotropy）改变着色器编译参数，切换预设闪烁/不生效 | 中 | 低 | 低 | **P**：`setFinishPreset` 中统一置 `needsUpdate=true`；代码评审检查项 |
| A4 | 底模无 TANGENT 属性时 anisotropy 依赖屏幕空间导数推导 TBN，UV 接缝处高光扭曲 | 低 | 中 | 低 | **D**：先直接渲染验证；异常则 Blender 导出勾选切线或 gltf-transform 补 tangent 再进管线 |
| A5 | Physical 材质逐像素开销高，低端机跌破可玩帧率 | 中 | 中 | 中 | **P**：LITE 档在 `load(manifest, quality)` 时直接不启用 clearcoat/iridescence（材质转换时判定，不进渲染循环）；中端机 ≥24fps 为阶段 1 验收门槛 |
| A6 | WebGL 上下文丢失（多上下文 + 移动端后台切换） | 低 | 中 | 中 | **P**：硬约束"最多两个上下文"（MediaPipe + Three.js，视频帧经 2D canvas 桥接）；**C**：NailViewer 已有上下文丢失兜底 + 页面隐藏暂停渲染，试戴页复用不重写 |
| A7 | 已审查出的展示级小缺陷（`preserveDrawingBuffer` 常开、GLB `JSON.parse` 无包裹、viewer.vue 吞错误原因、NailSurface 契约两处硬编码） | 高 | 低 | 中 | **P**：作为路线图第一步（半天）修复；契约字符串提取为共享常量，防前端与 Node 管线漂移 |

### B. AR 实时试戴：追踪、分割与性能（阶段 2/3）

| # | 风险 | 可能性 | 影响 | 等级 | 控制措施 |
| --- | --- | --- | --- | --- | --- |
| B1 | MediaPipe `detectForVideo()` 同步调用阻塞主线程，页面卡顿 | 中 | 中 | 中 | **P**：强制 `LIVE_STREAM` 异步模式 + `resultListener`（或 Web Worker），代码评审把关；CPU delegate 保稳定性 |
| B2 | **Roboflow 免费额度陷阱**：15 credits/月 ≈ 15k 推理，逐帧 15fps 约 16 分钟耗尽；服务定价/政策亦可能调整 | 高 | 高 | **高** | **P**：架构上禁止逐帧云调用——S1 低频关键帧（300~500ms）+ 关键点仿射传播 mask。**D**：月度配额表 + 80% 消耗告警 + 用户级 20 次/分钟限流。**C**：额度耗尽自动回退"纯关键点贴合"（零外部依赖），功能不崩；并行预研 S2 本地模型，达标后额度依赖归零 |
| B3 | FingernailSegment 仅 ~115 张训练图，复杂手型（深肤色/握拳/侧视角）泛化差 | 中 | 中 | 中 | **P**：失败帧回退纯关键点贴合，不中断体验。**C**：S2 用自有照片（覆盖难例各 ≥20 张）微调，自有测试集 Dice ≥0.85 为切换硬门槛 |
| B4 | mask 抖动导致甲片"漂浮感" | 中 | 中 | 中 | **P**：关键点与 mask 双侧 One Euro Filter（minCutoff≈1.0、beta≈0.007 起调）；验收标准"静止时甲片钉在指甲上" |
| B5 | 中低端手机帧率不足（MediaPipe 30~60ms + 渲染 8~16ms，合计 45~80ms/帧） | 高 | 中 | **高** | **P**：设备检测 + 运行时帧率监测自动切档。**C**：五级降级阶梯 L0 全功能 → L1 关 PBR 特性 → L2 定格模式 → L3 2D 静态 → L4 无手 3D 展示（已上线能力，永远可用） |
| B6 | 小程序端误引入 MediaPipe/ONNX 导致包体与运行不可行 | 低 | 中 | 低 | **P**：硬约束——uniapp 不跑 AR，试戴仅 H5，小程序 WebView 外链；评审检查依赖清单 |
| B7 | Hand3R/HaMeR 等 3D 手部重建"看起来很近"被临时拉入排期 | 低 | 中 | 低 | **P**：明确列为观察项不排期——浏览器端实时运行尚不成熟 |

### C. 浏览器与微信环境兼容（阶段 2 出门标准）

| # | 风险 | 可能性 | 影响 | 等级 | 控制措施 |
| --- | --- | --- | --- | --- | --- |
| C1 | **iOS 微信 WKWebView 未完整实现 `getUserMedia`**，实时 AR 在微信内平台级不可实现（polyfill/WebRTC 方案均已证伪），而试戴主力入口恰恰在微信内 | 高 | 高 | **高** | **P**：三通道设计——通道 P 零依赖 `<input type="file">` 拍照（全环境第一天可用，P0）；通道 J `wx.chooseImage` JSSDK 增强（P1，可选）；通道 R 实时 AR 仅非微信浏览器。**D**：UA 检测，iOS 微信内隐藏实时入口。**C**：安卓微信 getUserMedia 失败自动落通道 P；显示"在浏览器打开"引导遮罩。真机矩阵（iPhone Safari/iPhone 微信/Android 微信/Android Chrome）纳入阶段 2 验收 |
| C2 | WKWebView 陷阱：`display:none` 的 input + JS 合成 click 导致选完图 `change` 不触发 | 中 | 高 | **高** | **P**：input 只视觉隐藏（`position:fixed;left:-9999px;opacity:0`），必须真实用户手势直接触发，禁止合成 click/异步回调；四环境真机回归 |
| C3 | iOS 微信 JSSDK 签名 URL 用当前页 URL 必失败（须用入口 URL），SPA 路由跳转后签名失效 | 中 | 中 | 中 | **P**：入口处缓存 `sessionStorage` 入口 URL 供 iOS 签名；签名永远在后端生成（jsapi_ticket SHA1），前端不硬编码 |
| C4 | 通道 J 前置条件不满足（认证公众号 AppID、JS 安全域名 ≤5 个主域名 + ICP 备案 + 不带端口） | 中 | 低 | 低 | **P**：通道 J 设计为可选增强，域名/公众号未配置不阻塞发布；通道 P 始终兜底 |
| C5 | 混淆 `wx.chooseMedia`（小程序 API）与 `wx.chooseImage`（JSSDK API）照抄报错 | 低 | 低 | 低 | **P**：文档已修正；H5 只用 JSSDK `chooseImage` |
| C6 | 摄像头隐私：视频帧出浏览器引发用户疑虑 | 中 | 中 | 中 | **P**：架构上视频帧不出浏览器（S1 关键帧除外），页面明示"仅用于边缘对齐，不留存"；接入既有隐私合规口径（见 E1） |

### D. 尺寸精准测量（RF-DETR-Seg，阶段 6）

| # | 风险 | 可能性 | 影响 | 等级 | 控制措施 |
| --- | --- | --- | --- | --- | --- |
| D1 | **视差硬伤**：指甲面高于 A4 标定平面 10~15mm，透视校正无法消除，随手拍误差轻松 >1mm | 高 | 高 | **高** | **P**：工程目标定 ±1mm（穿戴甲码差 1~2mm，选码够用），"亚毫米"不对外承诺；拍摄协议硬约束（俯拍垂直、物距 ≥40cm、手指压平、指甲居中、A4 四角完整、光照均匀）。**D**：低置信度/标定失败返回重拍引导而非给数值。**C**：M0 PoC 止损——30 张固定机位实测 ≤±1mm 才投入后续，不达标退回"人工量甲宽 + 客服选码" |
| D2 | 312×312 低分辨率掩码边缘量化误差（≈0.67mm/像素）与视差叠加 | 中 | 中 | 中 | **D**：M1 用已知宽度物件实测总误差，作为继续投入的量化依据 |
| D3 | **延迟口径误用**：3.4ms 是 T4+TensorRT FP16 数字，ORT Java CPU FP32 实为 200~800ms，若被当作实时能力规划进试戴链路则全盘错 | 中 | 高 | **高** | **P**：测量按"上传照片→异步任务 + loading"设计（复用 experience 轮询模式）；试戴实时分割 S2 维持轻量 U-Net，不因本文档改选 RF-DETR。两条链路模型隔离写进契约 |
| D4 | 预处理与训练不一致（Letterbox vs squash-resize、归一化差异）导致精度崩塌；FP16 部署致 ViT 输出无界 | 中 | 高 | **高** | **P**：squash-resize（不保持宽高比）+ ImageNet mean/std 归一化写入 YAML 契约；Java 侧锁 FP32。**D**：阶段 3 数值一致性校验 PyTorch vs ONNX 误差 <1e-4 作为上线闸门 |
| D5 | DETR 系无 NMS，Java 后处理按 YOLO 思路实现（多做 NMS 或漏做 mask 上采样/二值化） | 中 | 中 | 中 | **P**：后处理固定为：逐 query argmax（跳背景位）→ sigmoid → 阈值过滤 → cxcywh→xyxy 反归一化 → mask 双线性上采样、0 阈值二值化；与 Python 参考实现对拍验收 |
| D6 | 方案文本两处过时错误被执行（`rfdetr==1.2.1` 装不上 SegNano；"输入被 14 整除"不准确） | 中 | 中 | 中 | **P**：锁 `rfdetr` ≥1.4（现 1.9.x）+ 显式 `augmentation_backend="torchvision"` 保可复现；导出直接用默认 312，自定义分辨率以导出期报错为准 |
| D7 | RTX 4060 8GB 微调 33.6M ViT OOM；标注工时超预期 | 中 | 中 | 中 | **P**：total batch=16 纪律（2×8，OOM 则 1×16）；先只标单类 nail（标注量减半），CVAT/SAM 预标注辅助；Colab T4 备选。**D**：首日显存实测 |
| D8 | NailsMachine 1.11k 数据集许可证/标注格式未核实即入训练集 | 中 | 中 | 中 | **P**：下载时核实许可与 COCO polygon 格式；许可未声明的数据（含 Hiep25 仓库附带 images/labels）仅作内部评估，不进生产训练集 |
| D9 | 双类（甲床）差分过早启动 | 低 | 中 | 低 | **P**：硬门槛——单类 Java 链路稳定 ≥2 周且尺码推荐与人工客服一致率 ≥90% 才启动第二类 |
| D10 | GPU 服务器（T4 ~1700 元/月）被当作必需项提前采购 | 低 | 低 | 低 | **P**：现有服务器 CPU FP32 起步（日活百级够用），QPS 触发后再评估——与零成本前提一致 |

### E. 后端任务链与资产管线（experience / Tripo / OSS）

| # | 风险 | 可能性 | 影响 | 等级 | 控制措施 |
| --- | --- | --- | --- | --- | --- |
| E1 | **手部照片隐私**：原始照片留存、被越权访问或用于非声明用途 | 中 | 高 | **高** | **P**：硬约束——原始手部照片提取尺寸数据后立即删除；敏感个人信息明示用途/留存策略/支持删除，沿用平台既有隐私合规口径。**D**：审计表（`nail_experience_3d_audit`）+ 隐私请求流程（consumer privacy 已上线）。**C**：隐私请求支持删除 |
| E2 | Tripo Hero 计费路径重复扣费（重试/并发场景） | 中 | 高 | **高** | **P**：已有 checkpointSubmit 防重复扣费检查点（同设计仅一次 Hero）；`tripo-enabled` 默认 false，演示期保持关闭。**D**：audit 表记录 credits。**C**：失败保留 Quick 资产（FIXED_FALLBACK），不阻塞用户 |
| E3 | Tripo 外部服务不可用 / 下载域名变更（SSRF 白名单失效） | 中 | 中 | 中 | **P**：SSRF 防护（HTTPS/443/主机白名单/私网过滤）；downloadHosts 可配置。**C**：状态机 FALLBACK_READY + retry ≤ max-retries；审核驳回不丢 Quick |
| E4 | 资产篡改/损坏（OSS 对象与 Manifest 不一致） | 低 | 高 | 中 | **P**：已有三重校验（sha256/大小/输出回读），服务端组装 Manifest 时才换短期签名 URL，前端不接触 objectKey。**D**：校验失败拒加载 |
| E5 | TRIPO_ORIGINAL/height/poster 上传后不在失败回滚清单（孤儿对象） | 中 | 低 | 低 | **P**：接受现状，靠存储生命周期规则清理（审查结论：可接受）；如上线后对象量异常再补回滚 |
| E6 | Worker 单点：1.5s 轮询 + 2 并发，任务积压或租约失效导致卡死 | 中 | 中 | 中 | **P**：已有租约认领（lease_until）+ next_run_at 调度。**D**：statistics 端点 + 超时（120s）计数告警。**C**：管理端 retry |
| E7 | 分割代理（roboflow/local-onnx）单 provider 故障拖垮功能 | 中 | 中 | 中 | **P**：§7.3 互为开关：local-onnx 连续 3 次失败熔断 5 分钟只走 roboflow；roboflow 402/403 额度耗尽永久切 local-onnx 直至下月。**C**：终极硬回退=纯关键点贴合，不依赖任何外部服务 |
| E8 | 定时任务/异步线程丢租户上下文导致多租户查询错乱 | 中 | 高 | **高** | **P**：项目既有硬约束——定时任务与多线程一律 `TenantHelper.dynamic` 包装；ExperienceWorker、测量异步任务、配额作业均适用，评审检查项 |
| E9 | 测量/试戴新表迁移在 dev 库漏执行（历史上 V060 曾缺失两周，库无版本记录表） | 中 | 中 | 中 | **P**：迁移文件保持 additive + 幂等（CREATE TABLE IF NOT EXISTS）；改值类变更走后续 UPDATE 迁移（V061 教训）。**D**：每次发版用 information_schema 抽样探测迁移状态，纳入发布检查清单 |

### F. 合规、许可与业务红线

| # | 风险 | 可能性 | 影响 | 等级 | 控制措施 |
| --- | --- | --- | --- | --- | --- |
| F1 | **AI 业务写入红线**：LangChain4j agent 工具越权创建任务/下单/改状态 | 低 | 高 | 中 | **P**：工具全部只读（查设计/查进度/推荐并返回链接），创建任务由用户点击；经 BuiltinToolRegistry 字符串注册，不 import nail 类避免循环依赖。**D**：阶段 4 代码评审确认无写工具。**C**：既有 emergency mode / handoff 机制兜底接待侧 |
| F2 | **尺寸承诺责任**：测量结果被当作物理尺寸承诺引发纠纷 | 中 | 高 | **高** | **P**：advisory-only 硬约束——结果只作"建议尺码"，写入订单/生产必须人工确认；免责声明"不代表实物尺寸"内置 Viewer Manifest 且前端必须展示；文案"建议尺码，下单前请与客服确认" |
| F3 | **AGPL-3.0 传染**（V1.0 头号风险） | — | — | 已解除 | 选型 RF-DETR-Seg（Apache 2.0）。**残留纪律**：只用 Seg Nano~Large，不引入 XL/2XL 检测模型（PML 1.0）；全程走开源 `rfdetr` 包，不绑定 Roboflow 付费平台；不引入任何 YOLOv8/11/26 权重进生产链路 |
| F4 | chromaTip"木兰许可免费商用"说法未从官方渠道核实，盲目魔改有合规风险 | 中 | 中 | 中 | **P**：魔改前必须查 Gitee 仓库 LICENSE 原文（前置任务）；优先复用本仓库 creation 图生图链路做 2D 静态试戴，JavaCV 传统叠加为最低成本兜底 |
| F5 | Hiep25/Nail-segmentation-pytorch 无 LICENSE 且不含权重，"下载直接用"不成立 | 低 | 中 | 低 | **P**：仅作架构参考（notebook 自训），其附带数据不进生产训练集；商用需邮件取得作者书面授权；Dice 自报 92.39% 必须在自有测试集复现后才可引用 |
| F6 | 真实密钥入库（历史教训：insert-deepseek-reception-model.sql 含未脱敏 sk- 密钥） | 中 | 高 | **高** | **P**：Roboflow Key、Tripo Key、JSSDK 签名密钥一律走环境变量/配置中心，仅存后端，前端不经手；沿用 .gitignore 覆盖 + 提交前检查（dev-code-review 清单） |
| F7 | 展示边界漂移：试戴/3D 被宣传为"定制生产依据" | 中 | 高 | **高** | **P**：产品口径固定"3D/试戴只产生视觉预览，不产生毫米尺寸承诺，不改变订单/支付/履约状态"；测量与订单域之间只经人工确认衔接（订单四态只能走 NailOrderStateService，AI 与展示链路不触碰） |

### G. 工程与部署环境

| # | 风险 | 可能性 | 影响 | 等级 | 控制措施 |
| --- | --- | --- | --- | --- | --- |
| G1 | **ORT 1.21+ Windows 原生库（VC 14.42+）与 JDK 自带旧 msvcp140.dll 冲突**，抛 `UnsatisfiedLinkError`（本项目 = Windows + JDK 21） | 中 | 高 | **高** | **P**：ORT 统一 1.25.0；集成首日先跑空 session 冒烟（`OrtEnvironment.getEnvironment()` + `env.getVersion()`，不加载模型）。**C**：三阶梯——失败换 Microsoft OpenJDK 21（社区验证 21.0.8）或 Temurin/Zulu → 仍失败装 VC++ Redistributable v14.44+ |
| G2 | JavaCV 引入 `javacv-platform` 导致多 GB 原生库膨胀 | 低 | 中 | 低 | **P**：只引 `opencv` + 目标平台 classifier；依赖评审检查项 |
| G3 | `@nail/experience-viewer` 从仓库外 `packages/nail-viewer` 解析（`workspace:*`），独立 checkout 无法 pnpm install | 中 | 中 | 中 | **P**：部署/CI 文档明示兄弟目录依赖；前端依赖一律 pnpm（npm 不支持 workspace 协议）；viewer 包与主仓版本联动发布 |
| G4 | 同模块并发跑两个 mvn 构建导致 target/ 损坏（曾造成 46 个幻影测试错误） | 低 | 中 | 低 | **P**：纪律——同一模块禁止并发构建；ruoyi-nail 测试从仓库根跑 `mvn test -pl ruoyi-modules/ruoyi-nail -am` |
| G5 | 工具/推理无超时导致 agent 循环或 Worker 被慢 Redis/DB 卡死 | 中 | 中 | 中 | **P**：既有硬约束——所有工具显式超时；segment 代理 timeout-ms=500、experience timeout-seconds=120；推理并发 Semaphore 限流 |
| G6 | 生产环境 KTX2/转码器缺失（`ktx2=false` 时 prod profile 启动即失败） | 低 | 中 | 低 | **P**：已有 ExperienceConfiguration 启动校验（prod 强制 KTX2 worker tooling）；发布检查清单含 basis 转码器安装验证 |
| G7 | 后端运行环境依赖（Docker Desktop 的 Redis 6379/Redis Stack 6380/MinIO 未启动；IDEA 命令行超长 error=206） | 中 | 低 | 低 | **P**：《启动与部署指南》既有口径：先启 Docker Desktop；IDEA 用 `@argfile (Java 9+)` 缩短命令行；RuoYiAIApplication 工作目录固定为 `ruoyi-ai-main` 仓库根（旧路径已失效） |
| G8 | embedding-3 `api_host` 配成带尾路径导致 langchain4j 追加路径后 404 | 低 | 低 | 低 | **P**：既有约束——`chat_model.api_host` 配 `https://open.bigmodel.cn`（无尾斜杠）；配置模板固化 |
| G9 | agent-loop 在预算/中断控制完善前被误开启 | 低 | 高 | 中 | **P**：既有硬约束——`agent-loop-enabled: false` 保持关闭，直到 deadline 中断与 step budget 落地；预算控制用新环境变量名（如 max-model-calls-override），不复用旧变量语义 |

---

## 4. 风险 × 阶段 出门门槛矩阵

控制措施是否"真落地"，以阶段出门门槛为准。未达门槛不得进入下一阶段。

| 阶段 | 关联风险 | 出门门槛（验收证据） |
| --- | --- | --- |
| 阶段 0→1（材质真实感） | A1~A5、A7 | 审查项 #1/#2/#3 已修；CAT_EYE 转动见一字高光、LASER 见碎闪；中端手机 ≥24fps；LITE 档不启用 PBR 特性 |
| 阶段 2（追踪 + 贴合 Demo） | B1、B5、C1~C6 | 桌面 30fps 不卡 UI（LIVE_STREAM 异步）；小球/甲片跟手延迟 <100ms；静止时甲片"钉住"（One Euro）；**四环境真机矩阵通过**（iPhone 微信内可完成拍照试戴） |
| 阶段 3（分割边缘） | B2、B3、E7 | 云调用不阻塞渲染；额度守护（配额表 + 限流 + 80% 告警）生效；额度耗尽自动降级不崩；S2 预研 Dice ≥0.85 才切主用 |
| 阶段 4（接口 + agent） | F1、F6、E8 | 分割代理 provider 开关 + 熔断联调通过；Key 不落前端；代码评审确认 agent 无写工具；异步/定时任务 TenantHelper 包装 |
| 阶段 5（2D 静态） | F4、F5 | chromaTip LICENSE 核实结论留档；复用 creation 链路评估结论 |
| 阶段 6（尺寸测量） | D1~D10、G1 | **M0 止损**：30 张固定机位 ≤±1mm 才继续；ORT 首日空 session 冒烟通过；数值一致性 <1e-4；advisory-only + 免责声明 + 人工确认闭环 |

---

## 5. 应急预案（已上线能力永远兜底）

任何阶段、任何外部服务故障，用户至少获得 L4 无手 3D 展示（已上线）。完整降级链：

```text
L0/L1 实时 AR（S2 本地模型 或 S1 云 API 精确边缘）
  ↓ 额度耗尽 / S2 熔断 / 云 API 故障 / 微信内不可实时
纯关键点贴合（无精确边缘，阶段 2 能力，零外部依赖）
  ↓ 设备帧率过低 / iOS 微信内
L2 3D 定格（拍照 → 单次分割；拍照走通道 P，微信内可用）
  ↓ 分割完全不可用
L3 2D 静态试戴（复用 creation 图生图 / JavaCV 传统叠加）
  ↓ 生成式/分割全不可用
L4 无手 3D 展示（NailViewer，已上线，永远可用）
```

测量链路独立应急：分割/标定失败或低置信度 → 返回重拍引导，不给数值；持续失败 → 退回"人工量甲宽 + 客服选码"，不阻断下单。

---

## 6. 残留风险与已知可接受边界

| 项 | 说明 | 处置 |
| --- | --- | --- |
| 猫眼/镭射"照片级真实" | 程序化近似有天花板，生产级依赖实拍素材任务 | 明示边界，轨道 B 按需启动，不阻塞主线 |
| 演示级 vs 试点级分割质量 | 一期接受"90 分边缘"，严丝合缝依赖 S1→S2 迭代 | 分阶段验收，不追求一步到位 |
| E5 孤儿 OSS 对象 | TRIPO_ORIGINAL/height/poster 失败回滚清单外 | 靠存储生命周期清理，对象量异常再补回滚 |
| 并发重放理论边界 | 资金确认前败者返回 PROCESSING（交易域既有结论） | 接受，不额外加固 |

---

## 7. 文档维护

- 本登记册随阶段推进更新：新增风险按域编号追加，控制措施落地后在门槛矩阵补验收证据链接。
- 上游三份文档若变更技术选型（尤其分割模型、微信通道策略、测量精度目标），须同步复核本表 A/B/C/D 四域。
- 等级为"高"的条目（TR-01~TR-05 及各域 **高** 项）纳入每次发布前 `dev-verif` / `Mock演练与发布检查清单` 核对。