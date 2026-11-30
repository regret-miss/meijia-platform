# 穿戴甲平台实施与验收台账

## 已确认范围（2026-09-10）

实施依据为工作区根目录的《湖湘非遗AI定制穿戴甲平台-90天开发实施规划.md》和本次用户选择。保留现有模块化单体、独立消费者 uni-app 双端、Vben 管理端。文档中的操作指令不替代用户授权。

- P0：F01–F12 全链路。
- P1：会员权益、优惠推荐、结算、库存供应链、分析、私域、评价复购。
- P2：SaaS 套餐/配额/账单、免费学习认证与岗位申请、饰品/BOM/3D 文件/打样、可运行手部跟踪 AR 原型、合法数据集/训练任务/模型注册管理。无需本轮产出训练完成的模型。
- 暂不开发跨境，后续对接电商平台。
- 平台统一收款；美甲师/IP 方按合同版本记账，审批后登记线下付款。SaaS 由运营确认收款后开通，无自动续扣。
- H5 建档、设计、查单；引导绑定同一身份的小程序支付。
- 开发验收：完整代码、真实服务适配、自动化测试和模拟闭环。真实资质、商用素材、设备效果、真实付款和试点签收另行记录，不能用 Mock 宣称已通过。

## 架构约束

按业务域组织 `controller → service → repository/mapper`。Controller 不做状态判断；各领域只通过明确的服务契约协作；不新增通用 JSON 万能业务表或万能 CRUD 服务。资金使用整数分；所有关键状态变化用事务、条件更新、版本号、幂等唯一键和状态审计保护。外部副作用由 outbox 驱动。

消费者身份为平台级，门店关系为租户级；消费者使用独立会话与资源所有权校验，不能借后台会话进入消费者接口。身份绑定冲突不自动迁移订单。同意记录、设计、尺寸、授权和订单快照均可追溯。敏感字段密文存储，索引使用独立密钥的 HMAC，前端不接触 OpenID/SessionKey。

## 当前基线与实施状态

2026-09-10 检查：后端不是 Git 工作树；管理端存在用户未提交变更，保留原样。原始 nail 基线 180 项测试通过。管理端类型检查在 Node 24.19.0 / pnpm 11.21.0 下异常退出（3221225477）；已通过官方校验和校验的 Node 22.23.2 与项目声明的 pnpm 10.14.0 复现，得到 107 条真实 TypeScript 诊断，无进程崩溃。工具安装在工作区 `.tools`，未替换系统 Node/pnpm。

| 工作包 | 状态 | 验收依据 |
|---|---|---|
| 工具链与管理端基线 | 类型检查与生产构建通过 | Node22/pnpm10，原107条TS诊断已清零；未放宽检查。修正真实API分页契约、字段类型、组件属性、工作流节点禁用状态等；新增文化页面也已通过typecheck/build |
| F01 消费者身份 | 双身份验证、人工工单、条件评估、内部执行协调器及领域守卫已实现，完整合并待完成 | 独立会话、登录/绑定、验证码原子消费、持久化会话代数、双新鲜证明、申请/撤销/驳回/过期、执行/回滚接口与管理页面已实现；地址/身份/门店关系迁移、原子执行、旧会话失效、历史隐私导出/擦除范围及受保护回滚已实现。订单/设计等业务域迁移契约、照片/订单贡献者、真实服务联调和正式上线迁移仍待完成 |
| F02 隐私/同意/地址 | 地址、同意、数据请求后端已实现，生命周期未完成 | 加密地址、脱敏、默认地址并发控制、敏感访问审计、短期私有导出、删除审批/重试/结果回执已实现；照片生命周期及后续订单/售后保留规则仍需各域接入 |
| F03 文化授权 | 授权底层、API和授权台账页面已实现并局部验收 | V032含IP、不可变授权版本、地域/渠道范围、命令审计、使用记录；4项策略测试+6项真实MySQL测试通过。IP登记、授权表单/条款/撤销、到期预警和使用查询页面已完成模拟交互验收。元素/素材/故事卡/私有授权文件、发布和订单接入、正式后台登录联调仍待实施 |
| F04–F05 档案/设计 | F04 V046 档案/照片/校准/确认已局部验证；F05 V047–V050 已实现幂等提交、提交后调度、站点文化授权、候选快照与双审核确认；改稿追加生成轮次且旧候选不能确认；19 项设计 MySQL（含实际 Mock Provider Worker 生成/失败/改稿/确认）+12 项创作回归通过 | 人工入口、租户预算和重试计费、隐私/身份迁移贡献者、双端与管理页面、真实付费 Provider 全链路仍未完成；最新改稿证据见 qa/design-revisions-2026-09-13.md |
| F06–F07 交易/支付 | 已实现并局部验收（含退款 Saga 与审计面） | V052–V053 + V062：报价/订单/四类快照/状态审计、支付单幂等预支付、回调对账去重、退款 Saga（受理态持久化→渠道调用在事务外→结算 CAS 收口）、恢复调度与对账记录；`GET /nail/payments/transactions`（收款流水）与 `GET /nail/payments/refunds`（退款审计）均有租户隔离/订单过滤/limit 夹取断言。真实微信商户号联调、结算对账人工闭环仍未完成 |
| F08–F12 履约/售后/运营 | 已实现并局部验收（含管理端审计面） | V054–V058：技师认证/技能/日产能、派单接单与过期回收、会话与结构化事件、图片附件（服务端组装 payload、对象键含 orderId）、制作/质检/发货与物流轨迹、售后全链路、outbox→通知→投递；管理端补齐投递记录与 `GET /nail/dashboard/trade-metrics`（8 项交易指标，比率随分子/分母下发）。V065 起补上承诺发货日期（`nail_order.promised_ship_time`），准时发货率已提供：分母只含有承诺时间的已发货订单，无承诺订单以 `uncoveredOrderCount` 单独下发；看板待办另有"逾期未发货"计数（原"全库无承诺发货日期字段、分母不可追溯"的结论已过期） |
| 消费者双端与管理端新增页面 | 文化授权台账及身份合并工单页面已实现，其他待实施 | 两类页面typecheck/build通过；工单模拟交互覆盖查询、详情、驳回和待审条件评估；消费者双端工程及浏览器真实 API 登录联调未完成 |
| P1 经营增强 | 待实施（评价复购按用户决定不做） | 权益/优惠/库存/结算守恒与完整 UI |
| P2 扩展 | 待实施 | 套餐账单、学习认证、BOM、AR、模型管理闭环 |

迁移从 V031 开始，P0 保留 V031–V042 分配；F03 内容版本、私有素材和故事卡追加 V045，F04 为 V046，F05 设计会话/双审核/生成轮次为 V047–V049。V050 修复通用生成结果表遗漏的 create_dept 审计列。后续领域从 V051 顺序追加。每步记录实际验证结果；任一未完成项均不代表全项目完成。

### 迁移与验证记录（2026-09-17 更新）

| 迁移 | 内容 | 落库状态 |
|---|---|---|
| V051–V053 | 设计 AI 预算/人工接管、交易订单快照、支付与退款、对账 | dev 已执行 |
| V054–V058 | 技师派单、订单会话、履约物流、售后、outbox 与通知 | dev 已执行 |
| V059–V063 | 接待评测结果、交易管理菜单、菜单权限改名、退款 Saga、交易角色绑定 | dev 已执行 |
| V064 | 治理类管理菜单（协议版本/非遗元素/素材审核/隐私工单/接待草稿与治理） | dev 已执行 |
| V065 | 通知模板表、售后规则表、履约承诺 SLA 表 + `nail_order.promised_ship_time/source` | dev 已执行 |
| V066 | 三组配置页菜单与角色绑定（1630 段，12 菜单 + 24 条角色绑定） | dev 已执行 |
| V067 | organization 租户功能开关的管理端入口：菜单 + `nail:tenant-feature:list/edit` 权限点与店主/店长绑定（1660 段，只动 `sys_menu`/`sys_role_menu`，不落开关数据；管理端页面 `nail/tenant-features/index` 已实现） | dev 已执行（2026-09-17 应用并二次执行验幂等：1660 段 2 菜单 + 4 条角色绑定） |
| V068 | `nail_after_sale_rule.evidence_required` 列默认值归零并清零存量行（机制改为运营显式开启，修 V065 默认值 1 与服务层默认关闭不一致） | dev 已执行（2026-09-17 应用并二次执行验幂等：列默认值 0、存量 1 行为 0） |

- 2026-09-17 dev 库补齐核对：菜单段 1200–1499 此前缺失（V029 角色模板、V042 P0 权限菜单、V044 3D 体验菜单），已按依赖顺序（V029→V042→V044）补执行并二次执行验幂等；现 dev 菜单段 0–1669 连续无缺口。生产库仍未执行任何 nail 迁移，上线需按同序执行并留档。
- 2026-09-17 dev 迁移执行记录（执行前未做库备份，如实留档）：
  - 本次实际执行：V029、V042、V044、V067、V068（每个脚本连跑两遍用于验幂等，第二次为 no-op）。
  - **V042 已逐条审阅**：只含两段 `INSERT IGNORE INTO sys_menu`，**不含任何 `sys_role_menu` 角色授权**、不含 DROP/DELETE/UPDATE；即"补菜单与权限点"而非"放开权限"，无需回滚授权。
  - 回滚方式：各脚本文件头部均带回滚注释（按精确 menu_id 先删角色关联、套餐关联再删 `sys_menu` 行）。V067 已在页面侧补齐 `nail/tenant-features/index`，无需回滚。
  - **V068 属"不可逆数据修正"**：它把 `evidence_required=1` 的历史行归零（旧值无法区分是否人为设置，注释已写明无回滚语义）；如需追溯只能依赖执行前的库备份，而本次没有备份。
  - 若后续要重放或回退，请先在 dev 做 `mysqldump`，再按上表顺序执行。

- 后端（历史基线，保持原记录）：`mvn -pl ruoyi-modules/ruoyi-nail -am test -Dnail.test.mysql=true -Dnail.test.mysql.localPort=33317` → **554 tests / 0 failures / 0 errors / 3 skipped / BUILD SUCCESS**（MySQL 组已启用，容器 `ruoyi-nail-mysql-test`）。
- 后端（2026-09-18 复验，含本轮分页/看板/售后机制/接待护栏/操作人传播/orders+outbox 分页/pageSize 全量兜底改动）：同一命令 → **685 tests / 0 failures / 0 errors / 3 skipped / BUILD SUCCESS**。环境注意：测试库实例须为 **UTC**（`docker run -d --name nail-test-mysql-tmp --publish 127.0.0.1:33317:3306 -e MYSQL_ALLOW_EMPTY_PASSWORD=yes -e TZ=UTC mysql:8.0.33`），否则 `IsolatedMySqlDatabase` 的 `serverTimezone=UTC` 连接与库会话时区不一致会让报价过期判定提前 8 小时（已用干净基线复现确认与业务改动无关）；用 Testcontainers 默认路径跑时，两个基于 `performance_schema.data_lock_waits` 的并发用例会因容器内 `test` 用户缺少该视图权限而报错。
- 分页缺省兜底已覆盖全部 22 个管理端分页端点（`org.ruoyi.nail.shared.NailPageQueries.withDefaultSize`），缺省或非正数 pageSize 回落到端点改造前的默认条数（20/50/100 三档），显式正数原样透传；未改 `ruoyi-common-mybatis` 的全局行为。
- 2026-09-18 接口级端到端验证（后端 `ruoyi-admin.jar` 以 dev profile 启动，`Started RuoYiAIApplication in 17.9s`）：消费者短信 dev 登录（`/open/nail/auth/sms/send|login`，验证码按 dev 配置回显）→ 目录 `/open/nail/products`、`/products/{id}` 200；**新增的售后规则预览 `/open/nail/aftersales/rule-preview` 返回 `{applyWindowDays:0,evidenceRequired:false}`**（阈值不下发、默认关闭）；订单列表 200、非本人订单详情 404；未带会话访问 `/nail/**` 被拒（body code=401）。消费端一笔订单创建因 `designVersionId/handProfileVersionId/addressId` 均为 `@NotNull` 而未完成（需先建设计版本/手型档案/地址），故订单详情新字段 `promisedShipTime/uncoveredReason` 目前只有单测证据。
- 管理端（店员侧）点击级联调（2026-09-19 已完成，见「店员侧 UI 级联调」；此前仅页面级 vitest 45 文件 / 309 用例全绿、`vue-tsc` 0 错误与 eslint 通过）。
- 已知未处理：Surefire 的 `Mockito is currently self-attaching` 警告（未来 JDK 会失效，需在 surefire `argLine` 加 mockito javaagent；因会与 BOM 版本管理重复、影响面为全仓库构建，本轮只记录不改）。
- 前端：`pnpm -F @vben/web-antd typecheck` 与消费者端 `pnpm type-check` 均 0 错误。
- 完成定义遵循：迁移 → 后端端点 + 集成测试 → 前端页面 → 两端类型检查 + 全量测试。
- dev 消费者模块已打开（`nail.consumer.enabled=true` + `nail.culture.sites` + 两个 dev 密钥，生产必须用环境变量覆盖）：`/nail/aftersales`、`/nail/agreements`、`/nail/consumer-privacy`、`/open/nail/agreements/current` 由 404 转为 401/405/授权响应；短信通道仍是占位凭据，短信登录依旧不可用（仅解除接口 404）。
- **通知文案可配置**：`nail_notification_template` 按 `template_code`（= outbox 事件类型）匹配，派发时"启用模板优先、缺行/停用/删除回退代码常量"，因此建表本身不改变任何存量文案；`${key}` 取自 payload 与 `orderNo/orderId/eventType`，未知占位原样保留。管理端 `/nail/notification-templates`（`nail:notification-template:*`）。
- **售后规则可配置**：`nail_after_sale_rule` 取"启用且已生效、生效时间最新"的一行，申请时校验申请窗口（从首次支付成功起算）、期望金额比例上限与举证要求，并把 `rulesVersion` 冻结到售后单；无生效行回退 V1（窗口与比例都不限制、不要求举证、不自动通过）。`evidence_required` 与 `auto_approve_amount_cent` **已生效**（不再是"落库不生效"），但默认关闭：V068 把列默认值与存量行归零，是否要求举证由运营在租户侧显式开启；自动通过金额只决定申请落库后是否把审核状态直接推进为"通过"，退款仍走既有退款 Saga 与人工路径，不等于自动出款。消费者侧规则预览只下发申请窗口与举证要求，**不下发自动通过阈值**（阈值公开等于把"哪些单会被自动通过"变成可套利信息）。管理端 `/nail/aftersale-rules`（`nail:aftersale-rule:*`，门控 `nail.trade`，消费者入口关闭时仍可用）。
- **承诺发货日期**：`nail_fulfillment_sla` 决定支付成功后 N 天为承诺发货时间；支付成功时（`markPaid` 同事务）首次写入订单、重放不后推、改规则不重算。管理端 `/nail/fulfillment-sla` 与订单级人工覆盖 `POST /nail/orders/{id}/promised-ship-time`（`nail:order:promise-override`，原因必填并写入 `nail_order_transition` 的 `PROMISE_SHIP_OVERRIDE` 审计行）。看板新增 `onTimeShipment`：分母只含有承诺时间的已发货订单，同期无承诺的订单以 `uncoveredOrderCount` 单独下发。消费者订单详情已下发顶层 `promisedShipTime` 与 `uncoveredReason`：人工覆盖时按"商家已调整发货时间：<原因>"拼装（覆盖原因因此**面向买家可见**，管理端填写处已加提示，要求不写内部信息），完全没有承诺时间时给统一说明；订单内部来源码（SLA/MANUAL）与审计 operation 码都不下发。
- 管理端三个配置台列表（`/nail/aftersale-rules`、`/nail/fulfillment-sla`、`/nail/notification-templates`）与履约队列（`/nail/fulfillment/tasks`）已分页化：统一走 `PageQuery`/`TableDataInfo`、返回 `{rows,total}`，后端不再有硬编码条数上限（改造前是 `limit` 参数，默认 50/50/100）；缺省页大小按改造前的默认值兜底：8 个分页端点在调用方省略 `pageSize` 时回落到改造前的默认条数（售后/履约/投递类 50、通知模板 100），显式传入的 `pageSize` 原样尊重、不夹取，兜底逻辑在 `org.ruoyi.nail.shared.NailPageQueries`（管理端 `usePagedList` 一直显式传 20/页）。看板待办新增"逾期未发货"（`overdueUnshippedCount`：已收款、未发货、`promised_ship_time` 严格早于库内 `NOW(3)`；订单管理页可用同口径筛选下钻到具体订单）。
- 上传媒体类型统一以字节魔数为准（`ImageMagic`）：会话附件、售后举证、手部照片/文化素材/创作审核（`StyleImageValidator`）不再因为客户端声明 `application/octet-stream` 而拒绝正常文件；文化素材的 PDF 归档分支也改为按内容分流。
- 附件对象的读写走 `PrivateObjectStore` 接缝，测试可注入内存实现，"上传→读回同一份字节"不再只有校验分支证据。
- 交易看板退款率改为同口径归因（按收款 `paid_time` 归属），现金口径的区间结算退款单独下发、不参与比率。
- 明确不做（按用户决定）：B4 评价域全链路（文档中属 P1）、小程序订阅消息与小程序 E2E、微信支付侧后续接入。
- 首版三项"配置化/承诺来源"均按"先给可运行骨架 + 可调参数、业务确认后再改语义"落地；其中售后规则的举证与自动通过**语义已生效**（默认关闭；V068 未执行前，列默认值与存量行仍是"要求举证"，启用前应先执行 V068），"先落库不生效"的旧表述已作废。下一步待业务确认：售后规则的举证/自动通过是否对具体租户开启、承诺天数是否按品类或档期区分、通知模板是否需要多语言与按渠道差异化。

## 身份与同意接口（当前落地部分）

`/open/nail` 使用 `X-Nail-Token`，不会接受后台 Authorization Token；写操作均要求符合既有 `NailRequestIds` 格式的 `X-Request-Id`。JSON响应统一为 `code/message/requestId/data`；读请求可自动生成追踪号，响应头与敏感访问审计共用该号。管理端仍使用 `R` 的 `code/msg/data`，二进制导出不包裹。所有对外消费者ID为字符串。

- `POST /auth/wechat-mini/login`：`siteKey/code`；后端固定微信官方端点换码，SessionKey 不存储、不返回。
- `POST /auth/sms/send`、`POST /auth/sms/login`：`siteKey/phone[/code]`；短信实际服务使用既有 SMS4J 配置，响应不返回验证码。
- `GET /me`、`POST /auth/refresh`、`POST /auth/logout`：会话绑定各自入口，不共享租户上下文；刷新轮换 Token，退出撤销 Redis 许可。
- `POST /me/identity-bindings/sms/send`、`POST /me/identity-bindings`：用当前会话和独立 BIND 验证码绑定手机号；已有另一消费者占用时拒绝，不迁移业务数据。
- `POST /me/identity-bindings/wechat-mini`：用微信服务端换码得到的身份绑定当前消费者。
- `GET /agreements/current`：匿名读取纯文本协议，无内部发布用户ID。
- `GET /consents`、`POST /consents`、`POST /consents/{type}/withdraw`：同意仅针对指定当前协议版本；撤回及同意均写不可变事件，重放旧请求不改变最新状态。
- 管理端 `GET /nail/agreements/{type}/versions`、`POST /nail/agreements`：分别要求 `nail:agreement:list/publish` 权限；协议发布版本不能覆盖。菜单/角色迁移和页面尚待实现。
- `GET/POST /addresses`、`GET/PUT/DELETE /addresses/{id}`：加密存储、本人读取、20条上限、默认地址唯一、版本校验与写幂等。
- `POST /privacy/export-requests`、`POST /privacy/deletion-requests`、`GET /privacy/requests/{id}`：持久化异步工单。
- `GET /privacy/requests/{id}/download`：本人会话下载短期有效的解密JSON，禁止缓存；令牌和文件密文不进入日志。
- `GET /privacy/receipts/{id}`：使用独立 `X-Nail-Privacy-Receipt` 查最小状态，销户后仍可追踪，不能下载个人数据。
- 管理端 `/nail/consumer-privacy`：按申请租户查看与审批，权限为 `nail:consumer-privacy:list/review`。批准需明确核验用户请求，各域保留阻断全部解除后才执行清理。

## F03 文化授权底层

`/nail/culture/ips` 登记与列表（afterId游标）；`/ips/{ipId}/licenses` 追加和查询授权版本（beforeVersion游标）；`/licenses/{id}` 详情；`/licenses/expiring?days=30` 到期预警查询；`/licenses/{id}/revoke` 带原因撤销；`/usage?subject=ORDER&subjectId=...` 历史证据查询。权限为 `nail:culture:list/edit/license/usage`。V042已添加对应菜单与权限，尚未发布；不自动向业务角色授予授权登记/撤销权限，管理员按职责分配。

管理端组件入口为 `apps/web-antd/src/views/nail/culture/index.vue`，表单、版本列表、撤销、详情和使用查询各自独立。API类型集中于 `src/api/nail/culture.ts`；通用游标读取负责竞态失效与失败重试，业务表单使用幂等请求号。授权文件目前仅登记合同引用和原件摘要，尚未交付文件上传/私有归档，不能据此宣称F03全部完成。

授权时间使用UTC并约定 `[validFrom, validUntil)`；金额分成为整数基点（0–10000）。显示、销售、AI改编、训练四种用途独立判断，精确验证渠道和地域。`CN`涵盖境内子区域，`CN-HN`不扩散到其他省份。跨境范围字段保留契约能力，跨境交易仍不在本次范围内。

`CultureLicenseService.recordUsage` 仅供实际业务服务调用，要求调用者已有事务；使用记录和真实业务提交/回滚一致，撤销与使用争用同一授权锁。历史条款与使用哈希保留，撤销后阻止新使用。不能仅调用这个底层服务便宣称已经完成报价、生成或下单拦截，仍需后续领域正式接入。

配置示例：`config/application-consumer.example.yml`。入口到租户的映射仅来自服务端配置，并校验 `sys_tenant` 的有效性。身份数据使用不同 AES-GCM/HMAC 密钥；变更密钥前必须设计迁移，不能直接轮换索引密钥导致身份重复。

## 当前验证与下一步

新增测试覆盖真实 Sa-Token 会话、Redis 原子脚本和MySQL迁移/事务。历史基础证据见 `qa/consumer-foundation-2026-09-10.md`、`qa/consumer-privacy-culture-2026-09-10.md`、`qa/culture-admin-mysql-2026-09-10.md`；最新证据见 `qa/consumer-merge-requests-2026-09-11.md`。独立MySQL8.0.43/Redis已恢复，执行协调器变更后完成依赖链clean test，穿戴甲模块全新报告314项通过，0失败/错误/跳过（含工作区独立更新的5项Experience测试）。依赖链编译恢复记录见上述QA文档。管理端最近一次身份合并条件评估变更后的typecheck/build通过；本次迁移组件和内部协调器没有前端改动。

继续顺序：F01 完整身份合并执行/回滚与历史数据隐私清理 → F03 元素/素材/故事卡及完整管理页面 → 消费者端账户/协议/建档纵向链路 → F04–F12 → P1/P2。照片和订单出现时同步接入隐私保留/清理贡献者，不能遗留漏删路径。Docker套接字清理虽获用户授权，仍被自动审批拒绝；独立实例已解除MySQL测试阻塞。

## dev 环境测试数据清理（2026-09-19）

按用户指示清理 dev 库（ruoyi-ai@127.0.0.1:3306）E2E/冒烟遗留数据，单事务提交并验证归零：
- 5 个测试消费者（4 个 139\* 手机号注册 + Smoke 消费者 9901）及其身份绑定/租户映射/地址/登录日志(16)/变更记录/通知(4+11 投递)
- 7 条报价单、3 笔订单（订单项 2、流转 3、分派 1、生产任务 1、质检 1、物流 1+事件 1、退款 1、支付单与流水各 2）、1 条售后
- 1 条设计会话链（版本/AI尝试/创作结果/创作任务各 1）与 1 条手型档案链（版本/测量/校准各 1）
- 删除按外键拓扑排序（售后→订单→设计→手型→消费者档案→合并链），以临时表锁定 ID 集合，验证查询全部为 0
- 后续 E2E 联调需重建测试数据；生产/种子数据未触碰

## 店员侧 API 级联调（2026-09-19）

Docker（Redis 6379/6380、MinIO）+ 本机 MySQL + dev 后端（6039，`NAIL_RECEPTION_AUTO_APPOINTMENT_ENABLED=true`）下完成：

- **预约草稿确认链路**：`PUT /nail/conversations/{id}/appointment-draft`（expectedVersion=0 建草稿，VO 下发 confirmationToken）→ `POST .../appointment-draft/confirm` → 200，草稿 BOOKED v4，预约 BOOKED，slot `booked_count=1`。
- **操作人跨线程传播（本轮新增机制）验证通过**：工具池线程创建的预约 `create_by=1/update_by=1`，两条 `nail_appointment_transition` 的 `operator_id=1`（店员=admin）。`ReceptionToolRegistry` 快照 → `NailOperatorContext.call` → `stampOperator` 链路成立。
- **联调暴露并修复 1 个真实缺陷**：新流程"工具只创建（REQUIRES_NEW，池线程）、服务层确认（外层事务）"存在跨事务可见性问题——外层 REPEATABLE_READ 读视图看不到内层后提交的预约行，误报 `APPOINTMENT_NOT_FOUND`，且确认失败异常穿过 REQUIRED 代理会把外层毒化成 `UnexpectedRollbackException`（店员看到 500 而非业务错误、BOOKING_FAILED/转人工全部回滚）。修复：`AppointmentService.confirmInNewTransaction`（REQUIRES_NEW 包装，重放幂等由 requestId 保证），并在 `AppointmentDraftService` catch 中补 WARN 日志（原 catch 静默吞栈）。相关单测 7 项通过。
- **分页/逾期筛选**：`GET /nail/conversations`（22 行）不带 pageSize 返回 20 行、`pageSize=-1` 返回 20 行（-1 旁路已修，不再"查全部"）、`pageSize=5` 原样透传；`GET /nail/orders?overdueUnshipped=true` 与 `overdueUnshipped+status` 组合均正常返回空页（dev 无已付款订单）。订单/售后规则列表接口健康（数据为 0）。
- **联调种子数据（dev，可清理）**：服务 9900001、价目 9900002、客户档案 9900003、时段 9900004（technician 9900005）；渠道用户 2099543029092671490 被置为 ACTIVE；会话 2099543029159780354 上的草稿/预约为联调产物。
- **工程环境教训**：`ruoyi-admin.jar` 曾被残留句柄（疑似 IDEA 索引）锁定，spring-boot repackage "替换成功"但磁盘文件不更新，导致两次构建产物静默过期（API 行为与代码不符）。可靠流程：停 java 进程 → 删除旧 jar → `mvn -pl ruoyi-modules/ruoyi-nail install -DskipTests` → `mvn -pl ruoyi-admin package -DskipTests`（不带 `-am` 时 repackage 从本地仓库取 nail，install 保证其最新）。验证手段：核对 `BOOT-INF/lib/ruoyi-nail-3.1.0.jar` 嵌套条目大小/时间，勿信构建日志。
- 尚余：`auto-appointment-enabled=false` 转人工分支的界面侧观察（该分支已有单测覆盖）。上述代码改动待提交。

### 店员侧 UI 级联调（2026-09-19，浏览器真实点击）

环境：管理端 dev server（5666，`pnpm -F @vben/web-antd dev`，代理 `UPSTREAM_HOST=127.0.0.1:6039`）+ dev 后端，浏览器以 `admin/admin123` 真实登录，全程通过页面点击并核对网络请求与渲染结果：

| 页面 | 操作 | 实测结果 |
|---|---|---|
| 预约排班 `/nail/appointments` | 打开列表 | 渲染联调预约 2101204343556841474（联调客户/技师 9900005/联调-基础美甲·联调-纯色款 ¥128.00/已确认/备注 E2E confirm v2），分页"共 1 条" |
| 接待收件箱 `/nail/conversations` | 翻页 + 打开预约草稿 | 第 1 页 20 行、"共 22 条"、页码 1\|2；第 2 页恰 2 行（22=20+2，与 API 分页一致）。选中首行会话 2099543029159780354 →「预约草稿」抽屉：状态"已确认"、乐观锁版本 4、正式预约 ID `2101204343556841474`、价格 ¥128.00、有效期/服务/技师/时段/客户均与 DB 一致；只读态下"确认预约""放弃草稿"置灰，"保存草稿"可用（与后端 `restart`=已预约/已放弃草稿可重新起草的语义一致） |
| 订单管理 `/nail/orders` | 切换"发货时效=仅看逾期未发货" | 请求参数随之变为 `overdueUnshipped=true&status=PENDING_PAYMENT&pageNum=1&pageSize=20`（默认"待支付"保留、页码回 1、缺省 pageSize 走 20 兜底），空数据显示"暂无数据"（dev 无已付款订单，与 API 空页一致） |
| 经营工作台 `/nail/dashboard` | 打开默认 30 天区间 | 全部指标来自真实后端（`/nail/dashboard/overview`、`/trade-metrics`）：咨询会话 22、30 秒内 AI 响应 95.5%(21/22)、咨询转预约 100%(1/1)、当前待办 19 项（人工接管 19）、逾期未发货 0、准时发货率分母说明与实现一致 |

- 备注：预约履约卡显示 0 个预约，是因为联调预约时间为 09-20（区间止于 09-19），属口径内排除而非缺陷；控制台除服务重启期间的历史断连（SSE `ERR_CONNECTION_REFUSED`）外无页面 JS 报错。
- 期间前后端进程曾被外部终止一次（java/node 均消失、5666/6039 拒连），按原命令重启后复测，结论不变。





