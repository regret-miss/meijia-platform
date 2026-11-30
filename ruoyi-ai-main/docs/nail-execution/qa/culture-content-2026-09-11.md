# F03 文化内容版本与私有素材验证（2026-09-11）

## 实现

- V045 新增稳定文化元素、不可变版本、故事卡、私有原件/派生图元数据和发布索引。
- `CultureContentService` 用 `DRAFT → REVIEW → PUBLISHED/REJECTED → RETIRED` 状态机；发布时锁定元素与授权、记录 `ELEMENT/SELL` 使用证据，并以授权状态和有效期过滤消费者目录。
- `CultureAssetService` 校验图片魔数/MIME/尺寸、PDF 文件头和 10MB 上限；原件及派生图写入私有存储，独立审核且上传者不能自审；事务回滚会清理对象。
- 公共目录由服务端站点映射确定租户、地域和渠道，响应不包含合同、原件对象键或运营者字段。

## 自动化证据

命令：

```powershell
$env:MAVEN_OPTS='-XX:TieredStopAtLevel=1'
mvn -pl ruoyi-modules/ruoyi-nail test '-Dtest=CultureContentMySqlTest' '-Dgroups=' '-Dnail.test.mysql=true' '-Dnail.test.mysql.localPort=13389' -q
```

`CultureContentMySqlTest`：**9 项通过，0 失败，0 错误**。

覆盖：发布证据与派生图、展示授权拒绝、未审核素材拒绝、撤销/过期下架、并发发布幂等、旧版本下架及故事保留、事务回滚、独立审核、跨租户访问、对象清理、伪造图片拒绝、原件下载审计。

## 未完成

尚未完成消费者端页面、正式 MinIO 环境联调、发布页面交互、订单/设计服务调用 `recordUsage` 的正式业务接入，以及 F04–F12、P1/P2。

