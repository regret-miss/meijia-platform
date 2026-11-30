# 消费者身份与同意基础验证（2026-09-10）

本记录只描述已经运行的基础模块测试，不是平台上线验收报告。

## 环境与执行

- Java 21.0.12 编译现有 Java 17 目标；沿用现有 Maven reactor。
- Redis 8.8.0 独立本机实例，绑定 `127.0.0.1:16389`，禁用持久化；不复用或清空业务 Redis。
- MySQL 8.0.33 临时 Testcontainers 容器，执行真实 V031 SQL，测试结束删除容器；不访问应用数据库。默认测试镜像为 8.0.43，本机使用已有 8.0.33 镜像。
- Docker Hub 下载 Ryuk 镜像失败；本次命令进程中临时设置 `TESTCONTAINERS_RYUK_DISABLED=true`，测试保留显式容器 stop 清理。未修改全局 Testcontainers 配置。
- Spring 事务代理、MyBatis SQL、Sa-Token 真实实现参与测试。微信网络和短信外部发送使用测试替身，未发送短信或调用真实登录凭证。

从后端根目录执行：

```powershell
$env:TESTCONTAINERS_RYUK_DISABLED = 'true' # 仅离线镜像场景；正常CI保留Ryuk
mvn -pl ruoyi-modules/ruoyi-nail -am test '-Dgroups=' '-DfailIfNoTests=false' '-DskipTests=false' '-Dnail.test.mysql=true' '-Dnail.test.mysql.image=mysql:8.0.33' '-Dnail.test.redis=redis://127.0.0.1:16389'
```

MySQL/Redis 集成测试默认不连接外部服务，必须显式设置上述测试参数。发布门禁必须运行这些集成测试，不能把跳过当通过。

## 已验证情景

| 测试集 | 数量 | 验证内容 |
|---|---:|---|
| ConsumerDataCipherTest | 3 | 随机密文、篡改/错误所有者拒绝、HMAC 域隔离、密钥校验 |
| ConsumerIdentityServiceTest | 6 | 跨入口同账户、手机号绑定、身份冲突拒绝、UnionID 命名空间、停用账号/租户 |
| ConsumerSmsServiceTest | 3 | 场景/站点/账号隔离、发送失败撤销、频率拦截 |
| WechatMiniIdentityGatewayTest | 3 | 微信响应验证、SessionKey 不出站、未配置开放平台不合并 UnionID |
| ConsumerWebConfigurationTest | 5 | 独立路由认证、后台认证跳过且消费者认证生效、匿名请求号、停用入口、忽略客户端所有者参数 |
| RedisVerificationCodeStoreTest | 3 | 20 次并发仅一次消费成功、五次错误失效、5 分钟TTL/发送冷却 |
| ConsumerSessionsTest | 4 | 不替换后台 StpLogic、各入口独立 Token/租户、许可立即撤销、刷新轮换、退出、错误请求头拒绝 |
| ConsumerIdentityMySqlTest | 5 | 16 次并发只建一个账户、绑定冲突事务回滚、末尾审计失败整事务回滚、同意/撤回/版本与幂等号冲突 |

新增合计 32 项通过；既有 nail 基线 180 项一起回归，合计 212 项。报告位于 `ruoyi-modules/ruoyi-nail/target/surefire-reports`，命令日志位于工作区 `nail-platform-foundation-tests.log`。

## 未验证或尚未实现

微信和短信真实配置/网络发送、消费者前端、完整启动应用的 HTTP 联调、人工身份合并工单、地址/导出/删除、商用协议文本、菜单权限分配、其他 P0/P1/P2 功能均不能据此宣称完成。V031 尚处于本地开发阶段，未对业务数据库执行。

管理端 Node 22.23.2 + pnpm 10.14.0 的类型检查产生107条已有诊断；日志为工作区 `nail-admin-node22-typecheck.log`。本次尚未通过管理端生产构建。
