# 消费者隐私、认证审计与文化授权基础验证

本记录不是整个平台完成报告。V031/V032尚未发布，未执行到业务数据库；管理端、消费者双端、订单与支付尚未完成。

后续更新：本文件保留当时失败证据，最新状态见 [文化后台与MySQL验证](culture-admin-mysql-2026-09-10.md)。独立MySQL8.0.43已恢复全部24项数据库测试，248项后端测试通过；管理端107条类型诊断已清零，typecheck与生产构建通过。下文76条诊断/Docker阻塞数据库的描述是历史结果。

## 已实现代码

- F02加密地址、默认地址唯一、乐观版本、写幂等、敏感读取审计。
- 隐私导出与删除持久工单，人工审批、域级保留阻断、事务清理、有限重试、短期导出与销户状态回执。
- 删除不再依赖生成个人数据导出；只保留资源数量和摘要。原始照片/对象生命周期待手档案域实现。
- 认证编排独立为ConsumerAuthenticationService；审计服务通过REQUIRES_NEW事务记录失败，避免被身份事务回滚。Controller消费已验证的principal，不接收客户端身份归属。
- 消费者响应契约和追踪统一，校验/内部异常不回显拒绝值、数据库异常或供应商响应。
- F03独立culture域，授权版本及使用证据关系表，UTC期限、分成基点、地域/渠道/用途策略。仅有底层与管理API；未实现消费者可售目录和业务接入。

## 实际测试结果

1. 历史 `nail-address-privacy-mysql.log`：新增地址/隐私10项与原身份5项数据库测试通过。这一结果早于销户与导出解耦、认证审计和V032，不能覆盖最新实现。
2. `nail-consumer-expanded-tests.log`：238项，0断言失败、3错误；三个Redis用例因独立服务未启动报错。
3. 改用相对配置路径启动Windows Redis（它按Cygwin路径解析绝对参数），绑定127.0.0.1:16389，禁用持久化；PING返回PONG。
4. `nail-consumer-recovery-tests.log`：Redis测试通过，但Docker引擎已停止，两个MySQL测试类的BeforeAll失败。
5. 最新 `nail-culture-foundation-tests.log`：编译成功；224个非MySQL测试方法通过，0断言失败；3个MySQL类在BeforeAll因Docker不可用失败。Surefire显示227项/3错误/0跳过，此数字包含3个类级初始化错误，并不是227个方法已执行。

最新消费者/文化通过项：AddressController 3、RedisVerificationCodeStore 3、WechatGateway 3、DataCipher 3、Sessions 4、WebConfiguration 9、AuthenticationService 6、IdentityService 6、SmsService 3、CultureLicensePolicy 4，共44；加原有180项为224项。

待运行数据库方法：ConsumerIdentityMySqlTest 6、ConsumerAddressPrivacyMySqlTest 12、CultureLicenseMySqlTest 6。覆盖真实迁移/租户插件/事务、并发授权幂等、不可变授权版本、使用与业务共同回滚、撤销后拒绝新使用。未启动不可记为通过。

## 环境障碍

Docker Desktop日志报告 `.../Docker/run/sailor-ingest.sock` 遗留运行时套接字不可访问，导致引擎未创建命名管道。应用自带 `docker desktop restart` 未恢复引擎。用户明确授权清理该套接字后重启，但同一清理命令仍被自动策略拒绝（仅返回 `blocked by policy`）；清理未执行，未重置Docker、未删除容器或数据盘。

## 管理端类型检查

继续使用工作区Node22.23.2和pnpm10.14.0。最新 `nail-admin-typecheck-recovery.log` 为76条TS诊断，较107条基线减少31条，尚未通过整体检查。

本次将4个知识库表单重复的模型选项读取集中到 `api/chat/model/index.ts` 的 `knowledgeModelOptions`，使用后端 `TableDataInfo` / 前端 `PageResult.rows` 的真实契约；去掉错误的records分支和any映射，修正错误模块路径。补齐后端KnowledgeInfoBo/Vo已有的similarityThreshold类型、空数组默认值保护以及相关未使用导入。未关闭严格检查、未排除文件，未改动用户已有登录/布局/仪表盘变更。

## 复验

先确认 `docker info` 成功、缓存MySQL镜像可用，且隔离Redis返回PONG。Redis可从工作区根目录使用 `redis-server .tools/nail-test-redis.conf` 启动，不能将Windows绝对路径直接交给此Cygwin构建。

后端根目录执行：

```powershell
$env:TESTCONTAINERS_RYUK_DISABLED = 'true' # 仅本机离线镜像场景；测试类负责stop临时容器
mvn -pl ruoyi-modules/ruoyi-nail -am test '-Dgroups=' '-DfailIfNoTests=false' '-DskipTests=false' '-Dnail.test.mysql=true' '-Dnail.test.mysql.image=mysql:8.0.33' '-Dnail.test.redis=redis://127.0.0.1:16389'
```

正常CI保留Ryuk。不连接或清空业务Redis，不访问应用数据库。必须查看XML中的测试方法和失败记录，不能把禁用DB参数的通过当全量验收。
