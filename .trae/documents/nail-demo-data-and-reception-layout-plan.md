# 接待治理布局优化 + 全站演示数据填充 计划

## Context

用户提出三件事：

1. 「接待治理为我优化布局使用 skill」
2. 「每个页面都为我填一点数据」
3. 「经营面板的金额给我填 1 万多」

现状事实（已核实）：

- **接待治理页** `/nail/reception-governance` 是 5 个 Tabs 面板拼装（[index.vue](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/reception-governance/index.vue#L33-L49)），每个面板各自用裸 `<div class="rounded-lg border p-4">` + `<h3>` 组织，没走全站统一的 `NailDetailSection`，只读看板与可写操作混在同一张卡片里，磁贴在卡片内又带一层边框。
- **本地 dev 库**（MySQL 127.0.0.1 / 库 `ruoyi-ai`）大量主表为空：`nail_order`、`nail_payment_transaction`、`nail_consume_log`、`nail_style_asset`、`nail_artisan`、`nail_waitlist`、`nail_notification_template`、`nail_after_sale_rule`、`nail_fulfillment_sla`、`nail_production_task`、`nail_design_review`、`nail_assignment_event`、`nail_hand_profile`、`nail_culture_*`、`nail_consumer_merge_*`、`nail_data_subject_request` 等均 0 行。
- **经营面板营业额**来自 `nail_consume_log` 按 `tenant_id` + `consumed_time` 区间聚合 `amount_cent`（[NailDashboardMapper.java](file:///g:/desktop/meijia/ruoyi-ai-main/ruoyi-modules/ruoyi-nail/src/main/java/org/ruoyi/nail/dashboard/mapper/NailDashboardMapper.java#L139-L149)），该表 0 行，所以显示 0。
- 已有数据的页面（无需造数）：接待收件箱 22 条会话、接待治理 22 条运行、知识库 3 文档 4 条目、预约 1、服务 1、商品 2、功能开关 6、事件队列 5、协议 3。

Skill 边界说明：`design-taste-frontend` 第 13 节明确把 dashboards / admin panels 列为 OUT OF SCOPE。本次只采纳其可迁移的部分 —— §11.B 审计先行、§4.2 颜色一致性锁、§4.4 形状一致性锁与「卡片只用于表达真实层级」、§4.7 布局纪律（标题层级、单行不折、间距成体系）、§11.F 不改路由与字段名。不套用其落地页美学规则。

---

## 一、接待治理布局优化

### 问题清单（审计结论）

| #   | 位置                                                                                                                                         | 问题                                                                                         |
| --- | -------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------- |
| 1   | [quality-panel.vue](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/reception-governance/quality-panel.vue#L117-L171) | 「质量看板」用裸 `rounded-lg border p-4` + `h3`，与全站 `NailDetailSection` 标题样式不一致   |
| 2   | 同上 L124-L142                                                                                                                               | 日期筛选用裸 `<label>` + `Space`，未用 `NailFilterBar`，时间窗口控件与磁贴区挤在一张卡片     |
| 3   | 同上 L157-L166                                                                                                                               | 磁贴 `min-w-36 flex-1 rounded-lg border p-4` 在卡片内又画一圈边框，双层边框噪音（§4.4 违反） |
| 4   | 同上 L173-L280                                                                                                                               | 「运行审计」把查询工具条、`Descriptions` 只读摘要、`执行步骤` 表格混在同一个滚动区，缺分区   |
| 5   | [eval-panel.vue](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/reception-governance/eval-panel.vue#L89-L181)        | 同样裸卡片 + `h3`；「立即评测」写操作与「最近结果」只读表格同区                              |
| 6   | index.vue L33-L49                                                                                                                            | 5 个面板间距靠各自 `mt-4`，与全局 `nail-panel-stack` 的 gap 不一致                           |

### 改造方案

对 5 个面板（quality / feedback / eval / mode / privacy）统一为下面的分区范式，**展示顺序与文案不变**：

1. **面板 = 1-2 个 `NailDetailSection`**，标题用中文短语（如「质量看板」「运行审计」），刷新/查询按钮移入 `#extra` 插槽。
2. **筛选控件收进 `NailFilterBar`**：质量面板的起止日期、回归评测的条数选择改为 `NailFilterBar` + `AFormItem`，获得与全站一致的筛选卡片。
3. **磁贴去掉自身边框**：改为无边框网格（`grid` + 稀疏分隔线），只保留数字层级，符合 §4.4「卡片只用于表达真实层级」。
4. **只读与可写分离**：运行时序（`Descriptions`）与「执行步骤」表格拆成两个 `NailDetailSection`；回归评测的「立即评测」与「最近结果」同理。
5. **表格类分区容器改为 `nail-panel-stack`**，让 `ant-table-wrapper` 自动获得白底卡片，和订单、会话等页一致。
6. 新增样式只写入 [nail-studio.css](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/styles/nail-studio.css)（单一事实来源），全部走 `--nail-*` 令牌以自动支持暗色。

### 安全边界（不得触碰）

- 不改 Tabs 的 `key` 与「运行质量/人工修正/回归评测/接待模式/隐私与留存」文案
- 不改任何 `v-access:code`、接口调用、表单字段名与校验
- 不删任何字段、按钮、表格列
- 保留 `help-hint` 提示与 `Alert` 文案

---

## 二、演示数据填充

### 原则

- 目标租户 `tenant_id = '000000'`，`del_flag = '0'`，审计字段写 `create_dept=103`、`create_by=1`、`create_time=now()`
- 只作用于 dev 库；脚本落在 `ruoyi-ai-main/docs/script/sql/nail/demo/seed-demo-data.sql`（**不参与 V0xx 编号链**，避免带到测试/生产）
- 用固定 id 段（`8100000000000001xx`/`8100000000000002xx`）配合 `INSERT ... ON DUPLICATE KEY UPDATE`，保证可重复执行
- 每页目标：列表能看到 1-3 行，且页面无报错

### 需要造数的页面（按依赖复杂度分档）

**A 档：单表 1-2 行即可**

| 页面         | 主表                                                            | 行数 |
| ------------ | --------------------------------------------------------------- | ---- |
| 款式资产     | `nail_style_asset`                                              | 3    |
| 美甲师管理   | `nail_artisan` + `nail_artisan_skill` + `nail_artisan_capacity` | 3    |
| 候补队列     | `nail_waitlist`                                                 | 3    |
| 通知模板配置 | `nail_notification_template`                                    | 3    |
| 售后规则配置 | `nail_after_sale_rule`                                          | 3    |
| 履约承诺配置 | `nail_fulfillment_sla`                                          | 3    |
| 派单中心     | `nail_assignment_event`                                         | 3    |
| 服务价目     | `nail_service_variant`                                          | 2    |

**B 档：主表 + 子表**

| 页面           | 表链                                                                        | 行数 |
| -------------- | --------------------------------------------------------------------------- | ---- |
| 订单管理       | `nail_order` → `nail_order_item` → `nail_order_transition`                  | 3    |
| 支付与对账     | `nail_payment_transaction` → `nail_payment_order`                           | 3    |
| 售后管理       | `nail_after_sale` → `nail_after_sale_item` → `nail_after_sale_action`       | 2    |
| 设计审核       | `nail_creation_task` → `nail_design_version` → `nail_design_review`         | 2    |
| 履约管理       | `nail_production_task` → `nail_production_progress`                         | 2    |
| 手部校准       | `nail_hand_profile` → `nail_hand_profile_version` → `nail_hand_measurement` | 2    |
| 身份合并申请   | `nail_consumer_merge_request` → `nail_consumer_merge_proof`                 | 2    |
| 隐私工单       | `nail_data_subject_request` → `nail_consumer_privacy_action`                | 2    |
| 文化 IP 与授权 | `nail_culture_asset` → `nail_culture_license`                               | 2    |
| AI 创作        | `nail_creation_task` → `nail_creation_result`                               | 2    |
| 客户触达       | `nail_touch_task`（已有 1）                                                 | +2   |

**C 档：只补经营面板金额**

| 页面       | 表                 | 说明                                                                                            |
| ---------- | ------------------ | ----------------------------------------------------------------------------------------------- |
| 经营工作台 | `nail_consume_log` | 4 行，`amount_cent` 合计 ≈ 1,100,000 分（¥11,000 左右），`consumed_time` 落在页面默认日期窗口内 |

执行前先确认两件事：前端 dashboard 默认日期区间（决定 `consumed_time` 取值）；`experience-3d`（立体体验）页的真实数据源表。

**无需造数**：接待收件箱、接待治理、知识库、预约排班、协议版本管理、功能开关配置、事件队列、零售商品（已有数据）。

### 执行方式

先用 `information_schema` 精确 `count(*)` 复核每张表实际行数，再逐档执行；每执行完一档用浏览器核验对应页面。

---

## 三、验证

1. `pnpm -F @vben/web-antd run typecheck` 与 `pnpm test:unit`（当前基线 45 files 全绿）必须保持通过
2. 浏览器逐页核验：接待治理 5 个 Tab 全开一遍；改造涉及面板与造数页面检查「表格有数据 / 无 error 提示 / 无横向溢出」
3. 接待治理页额外核验暗色模式与 700px 窄屏
4. 按既有流程拼接带标签长图，发飞书返图

---

## 四、待确认

1. 造数脚本是否入库到 `docs/script/sql/nail/demo/`（建议入库，便于重放与环境对齐）；若不入库则只在本机执行一次
2. 磁贴去掉自身边框属于可见的视觉调整，是否接受
