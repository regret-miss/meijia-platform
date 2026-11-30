# 本机覆盖诊断

依据权威方案 §2.3 / §4 AR-2，仅用于诊断录制视频中的覆盖偏差。普通入口关闭，不接摄像头采集，不上传画面。

1. 构建并启动 Viewer，在已有测试入口额外加 `probe=1&coverage=1`，保留 `precision=rf` 与 `video=/test/hand-clip-VP80.webm`。
2. 初始化成功后点“采集下一次有效定位”，再点“下载配对诊断”。只保留一个本机 Blob；重新采集或退出会话会回收旧 URL，已经下载的文件由使用者管理。
3. 使用本机已有 Python/Pillow 分析：

```powershell
python tools/analyse-coverage.py --self-test
python tools/analyse-coverage.py C:/path/ar-coverage.json --output C:/path/coverage-result
```

记录包含：输入图像与其关键点/视频时间；选中 RF 轮廓和 Alpha；真正显示背景与关键点/视频时间；当前实际矩阵、同帧未经过位置/角度平滑的参考矩阵；叠加画布 PNG；实际模型网格、遮罩 UV、局部矩阵。模板几何仅导出，不修改。

分析输出：原 RF 轮廓、映射到完整平面的 Alpha、实际网格与 Alpha 交集、浏览器实际叠加 Alpha，以及捕获帧分阶段联系图和显示帧细节图。`summary.json` 的 recall/IoU 全部是相对于模型预测或软件参考投影，不能当作真实指甲精度。

软件栅格按像素中心、最近 Alpha 采样，几何取投影并集；它不模拟裁面、深度、mipmap、抗锯齿与完整 GLB 材质。实际叠加 PNG 的 Alpha>=128 单独比较，用来检查软件参考与真实画布的差异，不以像素相等作假承诺。PNG 编码和导出会增加耗时，本记录不能用于性能闸门。

`capture-stages.png` 绿色是 RF 预测、橙色为平面 Alpha、青色为真实模板与 Alpha 交集，红色是 RF 相对于最后一阶段的损失；这些阶段都回到同一捕获帧。`display-detail.png` 的绿线是传播到显示帧、未经过绝对位置/角度平滑的参考轮廓，底图与纹样是浏览器实际配对画面。

记录含本机手部图像，不应提交到公共仓库。工具不保存 URL、登录令牌或完整页面查询串。
