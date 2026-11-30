# 手部追踪模型资产

`hand_landmarker_lite.task` 是本项目为已安装的 MediaPipe tasks-vision 1.0.1 制备的 bundle，并非 Google 发布的同名官方 Task 文件。推理用 CPU Worker，端侧不上传照片。

来源：

- 掌部模型保持官方 [HandLandmarker float16/v1](https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task) 的 `hand_detector.tflite` 原字节。
- 地标模型来自官方 [hand_landmark_lite.tflite](https://storage.googleapis.com/mediapipe-assets/hand_landmark_lite.tflite)，Google [模型目录](https://github.com/google-ai-edge/mediapipe/blob/master/docs/solutions/models.md) 和 [模型卡](https://storage.googleapis.com/mediapipe-assets/Model%20Card%20Hand%20Tracking%20%28Lite_Full%29%20with%20Fairness%20Oct%202021.pdf) 可核实来源与适用范围。
- 元数据按官方 [hand_landmark_cpu.pbtxt](https://github.com/google-ai-edge/mediapipe/blob/master/mediapipe/modules/hand_landmark/hand_landmark_cpu.pbtxt) 的 RGB/255 和四个输出张量口径补齐；分类标签文件沿用官方 Full 模型。

已核实：输入 `[1,224,224,3]` float32，输出依次 `[1,63]`、`[1,1]`、`[1,1]`、`[1,63]`。制备时逐个比对 Lite 原始权重 buffer，数值未改变。外层 ZIP 时间固定，制备产物可重复。

摘要：

- 官方 Full Task：`fbc2a30080c3c557093b5ddfc334698132eb341044ccee322ccf8bcf3607cde1`
- 官方 Lite 原始 TFLite：`d7fde8ac11f8ce03f8663775bfc323f4fc9f2a38062b4f4efa142874ef5b2a48`
- 本项目 bundle（4,411,829 bytes）：`3d65766ccf0b9a4918c8f465d14b62f694634ff97e03bc3c64195cf27ee1ced6`

Vite 通过 `?url` 打包此资产，运行期从本站加载；`VITE_HAND_LANDMARKER_MODEL` 仍可指定经过验证的替代模型。原 Full 模型由现有权重准备脚本按固定摘要自托管，用于比对和回退配置。

制备工具仅在离线资产准备阶段使用：TensorFlow Lite Support 0.4.4 生成的 schema、FlatBuffers、NumPy；没有安装新前端依赖，也没有引入 Python 服务。复现实验代码与原始对比记录保留于本步验收目录。

模型输出仍须结合指甲分割与输入质量判断；40 帧检出率是该片段的回归数据，不能替代真实摄像头、微信、iOS 或热节流验收。
