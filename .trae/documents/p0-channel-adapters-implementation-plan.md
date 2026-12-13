# P0 渠道适配器实施计划（微信支付 / 通知外发渠道 / 物流回调）

## Context

上轮对照两份规划文档的代码审查确认：交易管线（F06–F12）代码质量扎实，但"5 笔真实订单"门禁被三个 P0 工程缺口阻断：

1. **F07 支付仅 MOCK**——全仓无 wechatpay-java 依赖，验签/解密/收银台参数/真实退款整段缺失；
2. **F12 通知仅站内信**——`NotificationDispatcher.deliver()` 中 WECHAT_SUBSCRIBE/SMS 分支一律 `markDeliverySkipped`（代码内 TODO 明确要求接入）；
3. **F10 物流无外部回调入口**——`recordLogisticsEvent` 幂等入库已完备，但只面向管理端，无供应商验签回调端点。

本计划实现这三个适配器，原则：复用现有领域接缝（`PaymentProvider` SPI、outbox/claim/backoff、`recordLogisticsEvent`），不新增数据库迁移（已核实 V053/V058/V056 结构齐备），不修改 settle/ledger 管线与状态机。

## 已核实的关键设计约束（执行时不可违背）

| #   | 约束                                                                                                                                                                                                                                                                                | 依据                                                |
| --- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------- |
| 1   | **微信回调不能放 `/open/nail/**`**：`ConsumerWebConfiguration`（order -100）对 POST 强制 `X-Request-Id` + 消费者会话，回调两者皆无                                                                                                                                                  | ConsumerWebConfiguration.java:26-46（已读源码确认） |
| 2   | 回调放 **`/nail/**` + `@SaIgnore`**，照抄 `WecomChannelWebhookController` 先例（raw body + 自捕获异常 + 非 R 响应体）                                                                                                                                                               | reception 域已验证模式                              |
| 3   | `PaymentProvider` 接口必须扩参：JSAPI 下单需 `payer.openid`（PrepayCommand 加 consumerId）；微信退款需 `out_trade_no`+`amount.total`（RefundCommand 重构）；`cashierParams` 需 tenantId 选商户密钥；验签需携带 `Wechatpay-*` 头（改收 `ProviderNotification{rawPayload, headers}`） | 微信 API v3 契约                                    |
| 4   | 双 Provider Bean 后所有注入点走 `PaymentProviderRouter`（单类型注入会启动失败）；存量支付单的 refund/queryProvider 按支付单 `provider` 列路由，prepay 用 `activeProvider` 配置                                                                                                      | 架构正确性                                          |
| 5   | 通知重试**必须防重复发送**：outbox 重试重跑 `deliver()` 时，已 SENT 的 delivery 行必须跳过发送（见 WP2 修正）                                                                                                                                                                       | 部分成功+重试场景                                   |
| 6   | 物流回调复用 `FulfillmentService.recordLogisticsEvent` **一行不改**；route 配置服务端推导租户，绝不信任请求体                                                                                                                                                                       | `findByTracking` 精确匹配 carrier_code              |
| 7   | PII（手机号/openid）仅内存解密使用，严禁入日志；异常文本一律脱敏截断                                                                                                                                                                                                                | 合规红线                                            |

---

## WP1 WECHAT 支付 Provider（wechatpay-java 0.2.x）

### 1.1 第一步：接口泛化 + Router（MOCK-only 行为不变，可独立提交）

**修改** `payment/service/PaymentProvider.java`：

```java
record ProviderNotification(String rawPayload, Map<String, String> headers) {}  // headers 全小写
boolean verifyNotification(ProviderNotification notification);
ProviderEvent parseNotification(ProviderNotification notification);
record PrepayCommand(String tenantId, Long consumerId, String orderNo, long amountCents, String description) {}
record RefundCommand(String tenantId, String orderNo, String providerTxnId, String refundNo,
                     long refundCents, long totalCents, String reason) {}
default Map<String, Object> cashierParams(String tenantId, String prepayToken) { return Map.of(); }
```

**新增** `payment/service/PaymentProviderRouter.java`：注入 `List<PaymentProvider>` 按 `provider()` 建 map；`find(name)` / `require(name)`（缺失抛 `PAYMENT_PROVIDER_UNAVAILABLE`）。

**修改** `payment/service/PaymentService.java`（管线逻辑不动，只换装配）：

- 构造器 `PaymentProvider` → `PaymentProviderRouter` + `PaymentProperties`；
- `prepay()`：`providers.require(properties.getActiveProvider())`，PrepayCommand 带 `order.getConsumerId()`；
- `cashier()`：按支付单 provider 列反查（`findLatestOrder`）再调 `cashierParams(tenantId, prepayToken)`，消除 activeProvider 切换窗口错签；
- `createRefund()` / `queryProvider()` / `autoReconcile()`：按交易/支付单 provider 路由；`generateRecord` 加 providerName 参数；
- `handleNotification(tenantId, provider, ProviderNotification, notifyIdSource)`：verify/parse 传 notification。

**修改** `MockPaymentProvider`（headers 取 `x-mock-signature`）、`MockPaymentController`（注入 Router；markPaid 用 `router.require("MOCK") instanceof MockPaymentProvider`）、`NailPaymentAdminController`（reconcile 传 activeProvider）、`PaymentProperties`（加 `activeProvider="MOCK"`）、`PaymentConfiguration`（注册 Router Bean）。

### 1.2 第二步：微信实现

**依赖**：根 `pom.xml` dependencyManagement 加 `com.github.wechatpay-apiv3:wechatpay-java`（property 固定版本，执行时取 Maven Central 最新 0.2.x）；`ruoyi-nail/pom.xml` 引入。

**新增** `payment/config/WechatPayProperties.java`（`nail.payment.wechat`）：

```java
boolean enabled = false;
Map<String, Route> routes;   // routeKey -> {tenantId, mchId, merchantSerialNo,
                             //            privateKey(PKCS#8 PEM 全文), apiV3Key(32位), appId, notifyUrl}
```

**新增** `payment/service/PaymentPayerResolver.java` 接口 `{String openid(tenantId, consumerId, appId)}`。

**新增** `consumer/service/ConsumerContactLookup.java`（consumer 域，同时服务 WP2）：从 `nail_consumer_identity` 取 WECHAT_OPENID（按 appId 匹配）/ PHONE（appId 恒 "CN"）身份，经 `ConsumerDataCipher` 解密（purpose=`identity:<externalHash>`）。注册进 `ConsumerModuleConfiguration`。

**新增** `payment/service/WechatPaymentProvider.java`：

- 按 routeKey 懒建 `SdkBundle(RSAAutoCertificateConfig, JsapiServiceExtension, RefundService, NotificationParser)`（首次联网拉平台证书，失败→`PAYMENT_PROVIDER_UNAVAILABLE`；**勿在启动期构建**）；包级构造器/工厂缝注入预建 Bundle 供测试；
- `createPrepay`：route 按 tenantId 匹配 → resolver 取 openid（缺失→新错误码 `PAYMENT_PAYER_MISSING`）→ `PrepayRequest{appid, mchid, outTradeNo=orderNo, notifyUrl, amount.total, payer.openid}` → `PrepayResult(response.getPackageVal())`；
- `verifyNotification` / `parseNotification`：headers 取 `x-nail-route-key` + `wechatpay-timestamp/nonce/signature/serial`，按 `event_type` 选 `Transaction`/`RefundNotification` 解析；verify=try-parse 布尔（无状态双重解析，成本可忽略）；映射：TRANSACTION.SUCCESS→`ProviderEvent(id,"PAYMENT",outTradeNo, payerTotal??total, transactionId, true)`；REFUND→`ProviderEvent(refundId,"REFUND",...)`；
- `refund`：`CreateRequest{outTradeNo, outRefundNo=refundNo, amount{refund, total, CNY}}`；`SUCCESS/PROCESSING→success=true`（资金已受理），`ABNORMAL/CLOSED→false`；
- `queryOrder`：`SUCCESS→PAID / NOTPAY→NOT_PAID / CLOSED|REVOKED|PAYERROR→CLOSED`；
- `cashierParams`：route 商户私钥 `SHA256withRSA` 签 `"appId\ntimeStamp\nnonceStr\npackage\n"` → `{timeStamp, nonceStr, package, signType:"RSA", paySign}`；
- `queryDailyBill` 返回 null（log.warn，对账保持人工，P0 明确降级）。

**新增** `payment/controller/WechatPaymentCallbackController.java`：

```java
@SaIgnore @RestController @RequestMapping("/nail/payments/wechat")
// POST /{routeKey}/notify, consumes JSON, @RequestBody String payload
// routeKey → properties.routes → tenantId（服务端推导）→ providers.require("WECHAT")
//   → payments.handleNotification(tenantId, provider, notification, null)
// 响应：PROCESSED/DUPLICATED/RECEIVED → 200 {"code":"SUCCESS"}
//      路由缺失 → 401 {"code":"FAIL","message":"..."}；验签失败/业务异常 → 500 {"code":"FAIL","message":"<脱敏>"}
// 全部自捕获，绝不走 NailExceptionHandler 的 R 格式
```

**修改** `shared/exception/NailErrorCode.java` 尾部：`PAYMENT_PAYER_MISSING(422)`、`PAYMENT_ROUTE_INVALID(503)`。
**修改** `PaymentConfiguration`：`@EnableConfigurationProperties` 加 WechatPayProperties；`@ConditionalOnProperty(nail.payment.wechat.enabled=true)` 注册 wechatPaymentProvider Bean。
**修改** `docs/nail-execution/config/application-nail.example.yml`：追加配置示例（全部 `${NAIL_WECHAT_PAY_*:}` 环境变量模式，**不提交真实凭据**）。

### 1.3 WP1 测试

- **新增** `payment/WechatPaymentProviderTest`（纯 JUnit+Mockito）：
  1. 自生成 RSA 密钥对：`cashierParams` 签名可用公钥验回；
  2. prepay 请求映射（mock JsapiServiceExtension 捕获 PrepayRequest）；
  3. refund 状态映射（PROCESSING→true、ABNORMAL→false）；
  4. queryOrder 三态映射；
  5. **回调往返**：自生成"平台"证书 + apiV3Key，手工构造 AES-GCM 加密信封 + RSA 签名 → `RSAAutoCertificateConfig` 注入平台公钥 → verify=true、parse 字段正确；篡改签名 → verify=false。
- **新增** `payment/WechatPaymentCallbackControllerTest`：mock PaymentService——成功→200 SUCCESS；NailBusinessException→500 FAIL；路由缺失→401 FAIL。
- **修改** `PaymentMySqlTestSupport`：TestConfig 换 Router 装配、mockNotify 构造 ProviderNotification。
- **扩展** `PaymentMySqlTest`：路由解析、activeProvider 路由 prepay、按支付单 provider 路由 refund/query。

---

## WP2 通知外发渠道（SMS + 微信小程序订阅消息）

### 2.1 网关接缝

**新增** `notification/gateway/NotificationChannelGateway.java`：`{boolean supports(String channel); void send(NotificationSendCommand)}`；record `NotificationSendCommand(tenantId, notificationId, consumerId, templateCode, title, body, channel)`。
**新增** `notification/gateway/NotificationChannelGatewayRouter.java`：`find(channel)` **返回 null**（缺失=降级 SKIPPED，与 Touch 版 require 语义不同）。
**新增** `notification/gateway/NotificationSkipException.java`：受控跳过（无手机号/未订阅 43101），不重试。
**新增** `notification/config/NotificationChannelProperties.java`（`nail.notification.channels`）：`sms{enabled, configId, templateId, contentField="content"}`、`wechatSubscribe{enabled, templateId, page="pages/order/index/index", orderField, statusField}`。注册进 `NotificationConfiguration`。

### 2.2 Dispatcher / Mapper（含重复发送修正）

**修改** `notification/service/NotificationDispatcher.java` `deliver()`：

```java
// INAPP 逻辑不动；外部渠道：
for (String channel : List.of("WECHAT_SUBSCRIBE", "SMS")) {
    insertDelivery(tenantId, id, channel, "PENDING");          // DuplicateKey 已容忍
    NailNotificationDelivery row = notifications.findDelivery(tenantId, id, channel);
    if ("SENT".equals(row.getStatus())) continue;              // ★ 重试防重复发送（部分成功后重放）
    var gateway = channelGateways.find(channel);
    if (gateway == null) { notifications.markDeliverySkipped(...); continue; }  // 未启用：保持现状
    try { gateway.send(command); notifications.markDeliverySent(...); }
    catch (NotificationSkipException skip) { notifications.markDeliverySkipped(...); }
    catch (RuntimeException failure) {
        notifications.markDeliveryFailed(tenantId, id, channel, safeError(failure));
        throw failure;   // 驱动 outbox markFailed 退避；INAPP 天然幂等
    }
}
```

**修改** `notification/mapper/NailNotificationMapper.java`：

- 新增 `findDelivery(tenantId, notificationId, channel)`；
- 新增 `markDeliveryFailed(...)`（`WHERE status IN ('PENDING','FAILED')`，set FAILED + attempt+1 + last_error 脱敏≤300）；
- `markDeliverySent` WHERE 放宽为 `IN ('PENDING','FAILED')`；`markDeliverySkipped` WHERE 同样放宽为 `IN ('PENDING','FAILED')`（FAILED 后重试遇 43101 的落账）。

### 2.3 两个网关实现

**新增** `consumer/provider/WechatMiniProgramClient.java`（consumer 域，模板照 `WecomTokenService`）：

- `token(Site)`：`cgi-bin/token`，key=`appId:secret指纹` ConcurrentHashMap 缓存提前 300s 刷新；
- `sendSubscribe(Site, openid, templateId, page, dataFields)`：`cgi-bin/message/subscribe/send`，**返回 int errcode**（skip 语义由网关解释，避免 consumer→notification 反向依赖）；JDK HttpClient + 包级测试缝。

**新增** `notification/gateway/SmsNotificationGateway.java`（`@ConditionalOnProperty` sms.enabled + consumer.enabled）：`ConsumerContactLookup.phone()` 空→Skip；`SmsFactory.getSmsBlend(configId).sendMessage(phone, templateId, {contentField: body})`，失败抛 RuntimeException 重试；测试缝 `Function<String,SmsBlend>` 注入；异常消息不含手机号。

**新增** `notification/gateway/WechatSubscribeNotificationGateway.java`：tenantId 反查 Site（遍历 ConsumerProperties.sites 匹配）→ `ConsumerContactLookup.openid()` → client.sendSubscribe；`errcode==0` 完成；`43101/40003`→Skip；其余→RuntimeException。

### 2.4 WP2 测试

- **新增** `SmsNotificationGatewayTest` / `WechatSubscribeNotificationGatewayTest`：Skip 路径（无手机/无 site/无 openid/43101）、失败路径（异常不含 PII）、字段映射。
- **修改** `PaymentMySqlTestSupport.TestConfig` + `NotificationMySqlTest`：
  1. stub gateway 成功 → SMS=SENT、attempt=1、INAPP 不受影响、outbox DISPATCHED；
  2. gateway 失败 → delivery=FAILED+last_error、outbox PENDING+backoff；重试成功 → SENT 且 delivery 行数不变（uk 去重）、**短信/订阅只发一次**（stub 计数断言）；
  3. SkipException → SKIPPED；
  4. 无 gateway 回归（默认 enabled=false → 2 条 SKIPPED，现状不变）。

---

## WP3 物流回调验签接入

### 3.1 文件清单

**新增** `fulfillment/config/LogisticsCallbackProperties.java`（`nail.logistics.callback`）：

```java
Map<String, Route> routes;  // routeKey -> {tenantId, carrierCode, secret,
                            //            timestampTolerance=10m, enabled=true}
```

route 加载校验：carrierCode 必须与发货写入值逐字一致（DB 精确匹配），不一致 log.error。

**新增** `fulfillment/service/LogisticsCallbackVerifier.java` 接口 + `HmacLogisticsCallbackVerifier` 实现：

- 签名头 `x-signature`（`sha256=<hex>`）+ `x-timestamp`（epoch 秒，超出 tolerance 拒绝防重放）；
- `HmacSHA256(secret, rawBody 原文字节)`，`MessageDigest.isEqual` 常量时间比较；单一 `protected byte[] signedPayload(...)` 缝，未来具体物流商（G0-06 选定后）只覆盖拼接规则。

**新增** `fulfillment/controller/LogisticsCallbackController.java`：

```java
@SaIgnore @RestController @RequestMapping("/nail/logistics")
// POST /{routeKey}/callback, @RequestBody String payload（原文）
// route 校验(404) → verifier(401) → 解析 {trackingNo, eventTime, status, description?, eventId?}
// eventHash = SHA-256("provider|carrierCode|trackingNo|eventId|eventTime|status")
// requestId = "logistics-" + eventHash（确定性）
// → fulfillment.recordLogisticsEvent(...)   ★ 一行不改，复用既有幂等入库
// 成功 {"accepted":true,"duplicated":false}；重放 {"accepted":true,"duplicated":true}
// 未知运单(FULFILLMENT_LOGISTICS_INVALID) → 200 {"accepted":false,"reason":"UNKNOWN_TRACKING"}（让物流商停止重试）
// 全部自捕获，非 R 响应体
```

**修改** `NailErrorCode` 尾部：`LOGISTICS_CALLBACK_INVALID(401)`。
**修改** example yml：`nail.logistics.callback.routes.<key>` 示例（`${NAIL_LOGISTICS_*:}`）。

### 3.2 WP3 测试

- **新增** `HmacLogisticsCallbackVerifierTest`：正确签名/篡改 body/错 secret/过期时间戳/缺头/非 `sha256=` 前缀。
- **新增** `fulfillment/LogisticsCallbackMySqlTest` extends `FulfillmentMySqlTestSupport`：建单→ship→回调 IN_TRANSIT（shipment 仍 SHIPPED）→ DELIVERED 回调（shipment DELIVERED + 订单 RECEIVED + outbox）→ 同 eventId 重放 duplicated=true 事件仅 1 条 → 未知运单 accepted=false。

---

## 提交序列（每步可编译、dev 单测绿）

1. `refactor(nail-payment): generalize provider notification seam and add provider router`
2. `feat(nail-payment): wechat pay provider via wechatpay-java`
3. `feat(nail-payment): wechat pay callback endpoint`
4. `refactor(nail-notification): pluggable channel gateway seam`
5. `feat(nail-notification): sms and wechat subscribe gateways`
6. `feat(nail-fulfillment): hmac logistics callback ingestion`

## 验证方式

1. 全量单测：`mvn test -pl ruoyi-modules/ruoyi-nail -am`（从仓库根执行，禁止并行 mvn）；
2. MySQL 集成：Docker Desktop 启动后 `mvn test -pl ruoyi-modules/ruoyi-nail -am -Dnail.test.mysql=true -Dnail.test.mysql.localPort=33317`（本地 mysql:8 容器），确认 Payment/Notification/Fulfillment 新旧用例全绿；
3. dev 冒烟（MOCK 路径回归）：启动 RuoYiAIApplication（argfile + 工作目录 G:\desktop\meijia\ruoyi-ai-main），Mock 渠道下单→支付→通知→发货→物流回调全链路行为不变；
4. WECHAT 路径：单测覆盖签名/验签往返 + 回调控制器响应格式；真实商户联调留待凭据到位（G0-04）。

## 风险与边界

1. 微信验签失败的通知无法落账（解密前置依赖验签），靠 FAIL 应答让微信重试（~15 次/24h）；
2. 退款 PROCESSING 即记 SUCCESS：极端不一致靠 `nail_payment_notification` REFUND 落账 + 人工对账兜底（P0 接受，记录于代码注释）；
3. `RSAAutoCertificateConfig` 懒建，离线/防火墙快速失败为 503，不阻塞启动；
4. 订阅消息 43101 静默 SKIPPED——站内信仍是事实源；
5. queryDailyBill P0 返回 null，账单级对账列入 G0-04 后的跟进项；
6. 已知既有缺口（dispatcher 崩溃于 insertDelivery 与 markDispatched 之间的悬挂 PENDING）不修，注释标注，沿用现状。
