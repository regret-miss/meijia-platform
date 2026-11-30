# 文化授权后台与真实 MySQL 回归

本次交付是平台的一部分。F01身份合并、F03元素/素材/故事卡、消费者双端、交易履约与P1/P2仍待完成，不能标记全平台已完成。

## 实现

- 管理端原107条类型诊断全部修复，保持原有严格检查配置。集中修正API真实分页结构、知识库模型类型、组件属性、UUID类型包、工作流公开/后台组件查询分离。移除后端不接收的聊天计费编辑字段；节点编辑保留false禁用值，显示正确编辑标题。
- 新增文化IP登记、授权版本追加、条款详情、不可逆撤销原因表单、到期预警、业务使用记录。页面组件按职责拆分，API类型独立，所有文化ID为字符串。
- IP与授权版本列表有稳定游标；请求失效保护避免切换/刷新时旧结果覆盖新选择，错误重试保留已载入数据。
- V042新增文化菜单与四类权限；未执行业务库发布，也未自动扩大业务角色权限。
- `IsolatedMySqlDatabase`是共用测试夹具，默认使用Testcontainers；显式localPort可连接127.0.0.1的独立MySQL8.0实例。每类使用随机`nail_test_<uuid>`库，仅清理自己创建的库，从不读取应用数据源或业务密码。

## 测试证据

| 检查 | 结果 | 工作区根目录日志 |
|---|---|---|
| nail模块及依赖全量测试 | 248项，0失败、0错误、0跳过 | nail-mysql8-full-tests.log |
| 真实MySQL身份/地址隐私/授权 | 分别6/12/6项，已包含在248项内 | 上述日志与Surefire XML |
| 授权分页变更回归 | 6项通过，包含旧版本游标与非法游标断言 | nail-culture-pagination-tests.log |
| 管理端typecheck | 通过，0诊断 | nail-culture-admin-typecheck.log |
| 管理端build:prod | 通过 | nail-culture-admin-build.log |
| 前端游标组件测试 | 3项通过：慢旧响应、失败重试、重复点击/卸载 | nail-culture-cursor-tests.log |
| V042真实MySQL执行 | 对原始sys_menu DDL连续执行两次，4行/4个权限，无重复 | nail-culture-menu-migration.log |

构建仍提示Browserslist数据较旧；现有引导bundle约1.7MB（未压缩），不属于本轮阻塞，不等于性能验收。

## 浏览器交互验证范围

通过Browser工具操作实际新增Vue组件，使用`apps/web-antd/tests/culture-preview`独立内存API夹具；有醒目模拟标识，不读取后台会话，不连接业务数据库，不进入生产入口。

实际通过：初始列表、查看授权、全部用途默认关闭、空表单必填阻断、合同摘要填写、日期选择、渠道与用途选择、追加V2保留V1、未来版本待生效、撤销必须选原因、撤销后显示已撤销且隐藏撤销按钮、预警移除撤销版本、使用记录非法ID阻断/有效ID无记录空态。浏览器捕获的error日志为空；查看了窄窗口下表格横向滚动及固定操作列。

这不是正式后台登录/角色拦截/真实API浏览器联调，也不是商用材料验收。私有授权文件上传与素材审核仍待开发，当前表单只登记合同引用和已归档原件摘要。

运行预览（管理端apps/web-antd目录，使用Node22）：

```powershell
node tests/culture-preview/server.mjs
```

访问 `http://127.0.0.1:5666`，每次重新载入恢复模拟数据。

## 本机数据库测试恢复

Docker Desktop仍因运行时套接字异常无法启动。用户已授权清理，但清理操作被自动策略拒绝，未绕过执行。已安装的系统MySQL实际是9.7，因此没有使用其业务数据目录，也没有将9.7测试冒充8.0验收。

从MySQL官方HTTPS地址下载8.0.43 Windows归档：`https://cdn.mysql.com/archives/mysql-8.0/mysql-8.0.43-winx64.zip`，按同源`.md5`文件校验`823a523ec2da41a06830b90b17852b90`。归档与展开程序位于工作区`.tools`；独立数据目录`.tools/nail-test-mysql-data`，端口13389，仅监听127.0.0.1，禁用mysqlx及binlog。临时实例没有业务数据，root空密码仅用于此本地测试实例。

初次初始化（已有目录勿重复初始化）：

```powershell
& '.tools/mysql-8.0.43-winx64/bin/mysqld.exe' --no-defaults --initialize-insecure '--basedir=G:/desktop/ruoyi-ai-main/.tools/mysql-8.0.43-winx64' '--datadir=G:/desktop/ruoyi-ai-main/.tools/nail-test-mysql-data' --console
```

从工作区根目录启动（独立终端）：

```powershell
& '.tools/mysql-8.0.43-winx64/bin/mysqld.exe' --no-defaults '--basedir=G:/desktop/ruoyi-ai-main/.tools/mysql-8.0.43-winx64' '--datadir=G:/desktop/ruoyi-ai-main/.tools/nail-test-mysql-data' --bind-address=127.0.0.1 --port=13389 --mysqlx=OFF --skip-log-bin --console
redis-server .tools/nail-test-redis.conf
```

在后端根目录运行：

```powershell
mvn -pl ruoyi-modules/ruoyi-nail -am test '-Dgroups=' '-DfailIfNoTests=false' '-DskipTests=false' '-Dnail.test.mysql=true' '-Dnail.test.mysql.localPort=13389' '-Dnail.test.redis=redis://127.0.0.1:16389'
```

默认CI不设置localPort，仍使用Testcontainers。独立服务可以保留供后续开发测试；关闭MySQL用同目录mysqladmin，显式127.0.0.1:13389，勿停止系统MySQL服务。
