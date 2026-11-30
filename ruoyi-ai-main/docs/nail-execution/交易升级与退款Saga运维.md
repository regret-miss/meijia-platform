# 交易链路升级与退款 Saga 运维说明（V060–V063）

**适用范围**：2026-09-15/16 交付的交易管理端菜单（V060/V061/V063）与退款 Saga（V062 + 短事务重构）。
**适用对象**：部署/运维/值班工程师。任何环境升级前先读本页。

## 1. 迁移执行（手工顺序 SQL，无版本表，按序不可跳）

| 迁移 | 内容 | 幂等性 | 备注 |
|---|---|---|---|
| V060 | 交易管理端菜单 33 行（1500 段） | INSERT IGNORE | **必须用最新版执行**：早期版本的 3 行 perms 已被改写，旧版落库后需 V061 修正 |
| V061 | V060 三行 perms 改名的幂等 UPDATE | 按旧值守卫，新装 no-op | 已用最新 V060 的环境可跳过 |
| V062 | nail_refund_order 加 after_sale_id/attempt_count/next_attempt_time + idx_refund_applying + nail_refund_transition 审计表 | 非 IF NOT EXISTS，重复执行会报错；执行前探测列是否存在 | 退款 Saga 前置，未执行则退款接口 SQL 报错 |
| V063 | 33 个交易菜单绑定三角色（owner 33 / manager 28 / staff 4） | INSERT IGNORE | 缺失时非超管角色访问交易页面/操作一律 403 |

**执行前探测**（本项目无迁移版本表，只能抽样验证）：

```sql
-- V062 是否已执行（0=未执行）
SELECT COUNT(*) FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='nail_refund_order' AND column_name='after_sale_id';
-- V060/V063 是否已执行（0=未执行）
SELECT COUNT(*) FROM sys_menu WHERE menu_id BETWEEN 2061000000000001500 AND 2061000000000001599;
SELECT COUNT(*) FROM sys_role_menu rm JOIN sys_menu m ON rm.menu_id=m.menu_id
WHERE m.menu_id BETWEEN 2061000000000001500 AND 2061000000000001599;
```

**2026-09-16 已执行环境**：dev（ruoyi-ai@127.0.0.1:3306）。生产/测试环境升级时按上表顺序逐个执行并留档。

## 2. 退款 Saga 运行语义（值班须知）

- 正常路径：管理端退款/售后办结 → 退款单 APPLYING → 渠道提交 → SUCCESS/FAILED 同步返回。
- **UNKNOWN（传输超时/崩溃）≠ 失败**：退款单保持 APPLYING，订单停 REFUNDING，由恢复调度器（`RefundRecoveryJob`，默认 60s）**查单优先**收敛：渠道 SUCCESS→结算、PROCESSING→退避、NOT_FOUND→重提交（outRefundNo 幂等）、FAILED→终态失败并回退订单。
- 有界重试：`attempt_count ≥ refund-max-attempts(5)` → 终态 FAILED + ERROR 日志"转人工核查"。
- 售后联动：售后流程发起的退款（after_sale_id 非空）结算成功时自动办结售后；**收口失败不阻断结算**（钱已退），售后单停留原状态，按 ERROR 日志人工办结。
- 直接退款守卫：订单存在未办结售后单（APPLIED/PROCESSING/WAITING_CUSTOMER）时，管理端直接退款报 `NAIL_PAYMENT_AFTERSALE_OPEN`——请走售后流程，不要绕过。

## 3. 监控与告警建议

| 信号 | 来源 | 处置 |
|---|---|---|
| 退款审计轨迹 `FAIL` 行 | `nail_refund_transition WHERE to_status='FAILED'` | 查 detail（渠道拒绝/超限），人工重试或核实资金 |
| "转人工核查" ERROR 日志 | 应用日志 | 预算耗尽的退款单，核对渠道侧资金后决定重退或线下处理 |
| 指标 `nail.payment.refund.failed/reverted` | Micrometer | 突增说明渠道异常 |
| 指标 `nail.payment.refund.recovered` | Micrometer | >0 说明出现过崩溃/传输窗口，复盘网络质量 |
| `nail_payment_notification` 中 kind=REFUND 且 payload 失败 | 渠道回调落账 | 渠道异步失败证据，与 FAILED 行交叉核对 |
| 滞留 APPLYING | `SELECT * FROM nail_refund_order WHERE status='APPLYING' AND applied_time < NOW() - INTERVAL 1 DAY` | 调度器失效或预算耗尽，立即人工介入 |

## 4. 配置开关（全部有环境变量占位，见 application-nail.example.yml）

- `nail.payment.active-provider`：新支付单渠道（MOCK/WECHAT）；存量支付单按单上 provider 路由，切换不影响在途单。
- `nail.payment.refund-recovery-enabled / -delay / -batch-size`、`refund-max-attempts`、`refund-backoff-base-seconds`：恢复调度器。
- `nail.payment.wechat.enabled + routes.<key>.*`：微信商户凭据（全部环境变量注入，严禁入库/Git）。
- `nail.notification.channels.sms/wechat-subscribe.enabled`：通知外发（默认关）。
- `nail.logistics.callback.routes.<key>.*`：物流回调路由（carrier-code 必须与发货登记值逐字一致）。

## 5. 回滚

- V063：按文件尾 DELETE 语句回退角色绑定。
- V062：按文件尾 DROP 语句回退（仅限尚未产生 APPLYING/SUCCESS 退款数据时；有数据先人工结清）。
- 代码回滚到 Saga 前（< 5fc3e46）前必须先回滚 V062 之外的部分——新代码依赖 V062 列，旧代码不认识这些列但不受影响（INSERT 不含新列即兼容）。
