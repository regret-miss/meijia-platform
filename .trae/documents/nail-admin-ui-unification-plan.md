# 美甲管理端前端统一重构计划（对齐腾讯云控制台范式）

## 一、Skill 适用性判定（先说明，因为这决定整个方案走向）

用户指定 `design-taste-frontend`。该 skill 在 **§13 OUT OF SCOPE** 明确声明不适用于 **Dashboards / dense product UI / admin panels**，并建议改用 Fluent / Carbon / Atlassian / Polaris 等真实设计系统。本项目已有官方设计系统：**Ant Design Vue 5 + Vben Admin 5**。

**Design Read**：Reading this as: 内部运营管理后台（控制台）for 门店运营/客服/管理员，with a 密集数据、务实、低装饰的语言，leaning toward Ant Design Vue 5 + 项目自有 `--nail-*` 令牌 + 腾讯云控制台的信息架构与数据密度范式。

**采纳自 skill 的规则**：§11.B 审计先于改动、§11.C 不改信息架构/路由/字段名、§11.F 不改 URL slug / 导航标签 / 表单字段名 / 品牌 logo、§4.2 色彩一致性锁、§4.4 形状一致性锁、§6.C 暗色模式。

**不采纳**：该 skill 的落地页美学（三旋钮、`DESIGN_VARIANCE/MOTION_INTENSITY`、Awwwards 式排版等）—— 这些规则会直接把管理后台做坏。

---

## 二、背景

用户反馈：「有一些子页面和具体详情页面，内容重叠，布局不清晰」，要求参考腾讯云管理后台样式与数据展示页面统一改造。

范围：`ruoyi-admin-web/apps/web-antd/src/views/nail/` 下 **57 个 `.vue`、30 个页面入口 `index.vue`**。

---

## 三、现状审计（全部为只读证据，非推测）

### 3.1 外壳层：三类页面外壳并存（"布局不清晰"的直接原因）

| 类型                                                  | 页面数 | 写法                                                                                                            | 代表路径                                                                                                                          |
| ----------------------------------------------------- | ------ | --------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------- |
| A 类：已有统一外壳                                    | 10     | `<Page :auto-content-height><div class="nail-list-page">` + `<header>` + `<AForm layout="inline">` + `<ATable>` | [appointments/index.vue](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/appointments/index.vue#L334-L412) |
| B 类：`<Page title description>` + 临时 tailwind 容器 | 20     | `<Page title description><div class="rounded-lg bg-card p-5">` + `<Space>` 内裸 `<label>` + `<Select>`          | [orders/index.vue](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/orders/index.vue#L313-L383)             |

A 类的 10 个页面（`nail-list-page` / `asset-page` / `reception-page` / `dashboard-shell`）：
`appointments`、`customers`、`services`、`products`、`style-assets`、`waitlist`、`touch-tasks`、`knowledge`、`conversations`、`dashboard`。

B 类的 20 个页面：`orders`、`payments`、`aftersales`、`aftersale-rules`、`fulfillment`、`fulfillment-sla`、`artisans`、`assignments`、`design-reviews`、`hand-profiles`、`outbox-events`、`agreements`、`consumer-privacy`、`consumer-merges`、`culture`、`reception-governance`、`notification-templates`、`tenant-features`、`experience`、`creation`。

### 3.2 关键病因：外壳布局声明被复制成 10 份本地 `<style scoped>`

`nail-studio.css` 的 `.nail-list-page` 系列**只声明了 `gap` 与 `color`，没有 `display`**。真正让它成为栅格的是**每个页面本地的 scoped 样式**：

```css
/* appointments/index.vue L615-626 —— products/index.vue L673-684 几乎逐行重复 */
.nail-list-page {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 16px;
}
header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
h1 {
  font-size: 20px;
  font-weight: 650;
}
header p {
  margin-top: 4px;
  color: hsl(var(--muted-foreground));
  font-size: 13px;
}
```

问题：

- **同一份布局在 10 个文件里被复制、且与全局 `nail-studio.css` 冲突**：全局要求 `h1` 为 `clamp(22px, 2vw, 27px)` / `font-weight: 720`，本地写 `20px` / `650`；全局用 `var(--nail-text-muted)`，本地用 `hsl(var(--muted-foreground))`。**这是"布局不清晰"的根因——没有单一事实来源。**
- `.filter-form` 的移动端折叠规则同样在多个页面重复。

### 3.3 令牌层：tailwind 工具类与 `--nail-*` 令牌混用（"内容重叠"的观感来源）

`rounded-lg bg-card p-5`、`text-muted-foreground` 等工具类共 **421 处，横跨 40 个文件**。高密度文件：`fulfillment`(46)、`conversations/appointment-draft-panel`(28)、`aftersale-rules`(27)、`outbox-events`(26)、`aftersales`(25)、`fulfillment-sla`(25)。

`nail-studio.css`（在 [bootstrap.ts](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/bootstrap.ts#L19) 全局引入）**已提供完备 token 层**：单一玫瑰强调色 `--nail-accent: #a24663`、圆角三档 `--nail-radius-sm/md/lg`、`html.dark` 全量覆盖、`prefers-reduced-motion` 兜底、`max-width: 760px` 移动端折叠。**token 层无需重建，问题是页面级组合（composition）没走这套令牌。**

### 3.4 详情抽屉：只读信息与读写操作混在同一滚动区

以 [orders/index.vue](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/orders/index.vue#L385-L511) 为最典型：

- Tab「基本信息」内混装：`Descriptions`(15 项) → `<h3>订单明细</h3>` + `Table` → `<h3>冻结快照</h3>` + 4 段 `<pre>` JSON，**无分组语义，说明文字与数据同级**。
- Tab「订单消息」内混装：刷新消息（读）+ 消息列表（读）+ 发送 `Textarea` + 关闭会话 `Input` + 两个写按钮（写）。
- 列表页 [L337-340](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/orders/index.vue#L337-L340) 把 3 行长说明文字直接塞在筛选区与表格之间，挤压表格。

### 3.5 页面标题与导航菜单标签不一致

导航标签是数据库菜单表定义（权威来源，**不可改**）：[V006](file:///g:/desktop/meijia/ruoyi-ai-main/docs/script/sql/nail/V006__ruoyi_permissions_and_features.sql#L12-L19)、[V010](file:///g:/desktop/meijia/ruoyi-ai-main/docs/script/sql/nail/V010__reception_permissions.sql#L8-L9)、V011、V042、V044、V060、V064、V066、V067。

已确认的不一致：

| 页面路径                   | 导航标签（权威） | 当前页面标题                   | 处理                     |
| -------------------------- | ---------------- | ------------------------------ | ------------------------ |
| `nail/customers/index`     | 客户档案         | 客户与联系人                   | 页面标题改为「客户档案」 |
| `nail/appointments/index`  | 预约排班         | 预约与排班                     | 改为「预约排班」         |
| `nail/services/index`      | 服务价目         | 服务与价目                     | 改为「服务价目」         |
| `nail/waitlist/index`      | 候补队列         | 预约候补                       | 改为「候补队列」         |
| `nail/conversations/index` | 接待收件箱       | 接待工作台                     | 改为「接待收件箱」       |
| `nail/creation/index`      | AI创作           | 让灵感成为一套可落地的美甲设计 | 改为「AI创作」           |

其余页面标题基本已与菜单标签一致，实施时以菜单表为准逐页核对（完整对照见 §五 步骤 5）。

### 3.6 复用层现状（重构必须基于它们，不得重写）

- [nail-studio.css](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/styles/nail-studio.css)：409 行，token + 外壳 + 表格/分页/按钮/空态/Menu/Drawer 统一修饰。
- [_shared/use-paged-list.ts](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/_shared/use-paged-list.ts)：返回 `{ changePage, error, isEmpty, load, loading, pagination, query, reset, rows, search }`，已处理请求竞态（`activeRequest` 序号）与卸载守卫。
- [_shared/format.ts](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/_shared/format.ts)：`formatCent` / `formatDateTime` / `formatRate` / `statusLabel` / `statusColor` / `parseTags` / `safeJson` + 66 项状态映射表。
- [components/status-tag.vue](file:///g:/desktop/meijia/ruoyi-admin-web/apps/web-antd/src/views/nail/components/status-tag.vue)：**已有的共享组件先例**（被 12 个页面显式 import），新组件沿用 `views/nail/components/` + 显式 import 的约定。

---

## 四、目标范式（腾讯云控制台对齐）

### 4.1 统一页面外壳

所有 30 个 `index.vue` 统一为下列结构，`<header>` / `.ant-form-inline` / `.ant-table-wrapper` **必须是外壳 div 的直接子元素**（`nail-studio.css` 用 `>` 选择器约定）：

```
<Page :auto-content-height="true">
  <div class="nail-list-page [reception-page|dashboard-shell|asset-page]">
    <NailPageHeader title="与导航标签一致" description="一句话，≤60 字">
      <template #actions> …主操作按钮… </template>
    </NailPageHeader>
    <NailFilterBar :model="query" @search="search" @reset="reset">
      …AFormItem 筛选控件…
    </NailFilterBar>
    <ATable … :pagination="pagination" @change="changePage" />
  </div>
</Page>
```

- 外壳类名统一以 `nail-list-page` 为主，特化页面在其后**追加**修饰类（`nail-list-page reception-page`、`nail-list-page dashboard-shell`、`nail-list-page asset-page`），保留既有特化规则（消息气泡、`asset-grid` 卡片、等宽数字）不失效。
- `dashboard` 当前的 `.dashboard-header` 改用 `NailPageHeader`（渲染为 `<header>`），随后从 `nail-studio.css` 移除 `.dashboard-header` 相关选择器。

### 4.2 新增 4 个共享展示组件（放 `views/nail/components/`）

| 组件                 | 职责                                                                               | 关键实现约束                                                                                                                                             |
| -------------------- | ---------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `page-header.vue`    | `<h1>` + `<p>` + `#actions` 插槽                                                   | **单根节点 `<header>`**，保证 `.nail-list-page > header` 命中；props `title: string`、`description?: string`                                             |
| `filter-bar.vue`     | `<AForm class="filter-form" layout="inline" :model @finish>` + 固定「查询 / 重置」 | 根节点即 `<form class="ant-form ant-form-inline …">`，保证 `.nail-list-page > .ant-form-inline` 命中；`#default` 放 AFormItem，`@search` / `@reset` 事件 |
| `detail-section.vue` | 抽屉内分区容器：标题 + 可选 `#extra` + 内容                                        | 统一 `--nail-radius-md` 边框与 12px 间距，消除 `<h3>` 裸标题                                                                                             |
| `help-hint.vue`      | `<ATooltip>` + `QuestionCircleOutlined`                                            | 承接目前内联在页面里的长段口径说明                                                                                                                       |

### 4.3 详情抽屉分区规范

每个抽屉统一为：

```
概览    → NailDetailSection「概览」：状态 Tag + 关键金额/时间（首屏可见，不再需要滚动）
明细    → NailDetailSection「明细」：子表格/条目
快照    → NailDetailSection「快照」：JSON 折叠（默认收起）
时间线  → 独立 Tab
操作    → 独立 Tab 或 Drawer footer（写操作与只读区物理分离）
```

`orders/index.vue` 作为改造样板：`基本信息` Tab 拆为 `概览 / 明细 / 快照` 三个 `NailDetailSection`；`订单消息` Tab 的写操作（发送消息、关闭会话）移入 `Drawer` 的 `footer` 或独立 Tab。

### 4.4 样式单一事实来源

- 把外壳布局（`display: grid; grid-template-columns: minmax(0,1fr); gap: var(--nail-page-gap)`）与页头 flex（`display:flex; align-items:center; justify-content:space-between; gap:16px`）**上移到 `nail-studio.css`**，从 10 个页面的本地 `<style scoped>` 中删除重复声明。
- 本地 scoped 只保留页面专属规则（如 `products` 的 `.product-cover/.sku-summary`、`knowledge` 的 `.document-source-icon`、`conversations` 的 `.conversation-layout/.timeline-panel`、`experience` 的 `.experience-admin`）。
- 本地 `hsl(var(--muted-foreground))` 一律替换为 `var(--nail-text-muted)`；`border-radius: 8px` 替换为 `var(--nail-radius-md)`。
- 页面内部细微布局仍可用 tailwind 工具类；**页头 / 筛选 / 表格 / 分页 / 抽屉 / 卡片外壳必须走 `--nail-*` 令牌**。

---

## 五、实施步骤

先决条件（本机环境，见项目记忆）：

```
$env:Path="g:\desktop\meijia\.tools\node-v22.23.2-win-x64;g:\desktop\meijia\.tools\pnpm\node_modules\.bin;"+$env:Path
```

### 步骤 0 — 基线固化

在 `ruoyi-admin-web` 执行 `pnpm test:unit` 与 `pnpm -F @vben/web-antd run typecheck`，记录当前用例数与错误数作为对照基线。

### 步骤 1 — 基建（1 个 commit）

1. `nail-studio.css`：加入外壳 grid 与页头 flex 的**唯一声明**；移除 `.dashboard-header` 选择器；`8px` → `var(--nail-radius-md)`。
2. 新增 `views/nail/components/` 下 4 个组件（§4.2）。
3. 不改动任何页面。

### 步骤 2 — A 类 10 页对齐（1 个 commit）

`appointments`、`customers`、`services`、`products`、`style-assets`、`waitlist`、`touch-tasks`、`knowledge`、`conversations`、`dashboard`：

- 用 `NailPageHeader` 替换手写 `<header><h1><p>…`（dashboard 同时对齐根元素）。
- 用 `NailFilterBar` 替换手写 `<AForm class="filter-form" layout="inline">`，**保留原有 `@change="search"` 联动，行为不变**。
- 删除本地 `<style scoped>` 中与外壳重复的 `.nail-list-page`/`header`/`h1`/`p`/`.filter-form` 移动端声明。
- 修正标题：`预约排班`、`客户档案`、`服务价目`、`候补队列`、`接待收件箱`。

### 步骤 3 — B 类 20 页迁移（建议拆 2 个 commit：交易域 6 页 / 治理与配置域 14 页）

将 `<Page title description><div class="rounded-lg bg-card p-5">` 结构迁移为标准外壳：

- 解开临时 tailwind 容器，让筛选表单与表格成为外壳直接子元素（否则 `nail-studio.css` 的 `>` 规则不生效）。
- 裸 `<label>` + `<Select>` 改为 `NailFilterBar` 内的 `AFormItem label="…"`。
- 列表页的长说明文字迁入 `NailHelpHint`（Tooltip），释放表格空间。
- 补齐缺失的「查询 / 重置」按钮；保留页面既有的 `pagination` / `changePage` / `loading` 绑定。

### 步骤 4 — 详情抽屉分区重构（建议拆 2 个 commit）

以 `orders` 为样板完成后再批量套用：`payments`、`aftersales`、`fulfillment`、`design-reviews`、`hand-profiles`、`agreements`、`consumer-privacy`、`consumer-merges`、`culture`、`reception-governance`。

- 按 §4.3 分区；`Descriptions` 保留但归入 `NailDetailSection`。
- 写操作（发送/关闭/审批/派单等）与只读信息分区，放入独立 Tab 或 Drawer footer。
- **不删除任何 Tab、字段或按钮**。

### 步骤 5 — 标题与文案统一（1 个 commit）

1. 按 §3.5 表格修正 6 处标题，并逐页核对菜单表（V006/V010/V011/V042/V044/V060/V064/V066/V067）确保 30 页标题 == 导航标签。
2. 清理营销式文案：`creation/index.vue:72`（「让灵感成为一套可落地的美甲设计」）、`creation/composer.vue:161`（「今天想做什么样的指尖作品？」）、`creation/composer.vue:238`（「当季设计方向」）改为务实表述（如「AI 款式生成」「生成参数」「参考风格」）。
3. 描述统一为 `动词 + 对象 + 目的`，≤60 字，不复述表格列名。

---

## 六、安全边界（明确不做）

- **不改**路由 slug、路径、`name`；**不改**导航菜单标签（数据库菜单表是权威来源）。
- **不改** `_shared/` 下 `use-paged-list.ts`、`format.ts`、`ids.ts`、`options.ts`、`use-cursor-list.ts`、`use-latest-request.ts`、`request-ids.ts` 的导出契约。
- **不改** `#/api/nail/*` 的函数签名、请求参数与分页约定。
- **不改**表单字段名、字段顺序、`v-model` 绑定与校验规则。
- **不改** `v-access:code` 权限码。
- **不删除**任何页面、路由、Tab、按钮、字段。
- **不引入**新的 UI 依赖（Ant Design Vue 5 是唯一设计系统）。
- 11 个 `*.test.ts`（`tenant-features`、`outbox-events`、`orders`、`notification-templates`、`fulfillment-sla`、`dashboard`、`aftersales`、`aftersale-rules`、`_shared/use-latest-request`、`_shared/ids`、`_shared/use-cursor-list`）断言必须保持绿；若某断言与目标范式冲突，**先报告再决定**，不擅自改测试。

---

## 七、验证

每批完成后：

```powershell
# 类型检查（必须 0 error）
pnpm -F @vben/web-antd run typecheck

# 单测（用例数与步骤 0 基线一致，全绿）
pnpm test:unit
```

全部完成后（浏览器实测，dev server 端口 5666，代理 `/api` → 127.0.0.1:6039，登录 `admin/admin123`）：

| 检查项            | 断言                                                                                                          |
| ----------------- | ------------------------------------------------------------------------------------------------------------- |
| 页头一致性        | 任取 6 个页面，`<h1>` 字号/字重/间距/操作区位置完全一致；标题 == 左侧导航标签                                 |
| 外壳一致性        | 所有列表页「筛选框 → 表格 → 分页」的间距与边框完全一致，无嵌套卡片                                            |
| `orders` 详情抽屉 | 概览区首屏可见状态与金额；明细/快照各自成区；发消息与关闭会话不再与只读区混排                                 |
| 暗色模式          | 切换 `html.dark`，页头/表格/抽屉/状态 Tag 无对比度异常或残留亮色底                                            |
| 移动端            | 宽度 ≤760px 时筛选区折叠为单列，页头操作区换行不溢出                                                          |
| 行为回归          | `orders` 逾期筛选仍发送 `overdueUnshipped=true`；`appointments` 渲染 E2E 预约；`conversations` 分页 20+2 正常 |

---

## 八、决策与假设（请重点确认）

1. **判定 `design-taste-frontend` 不适用**（其 §13 自述），改用 Ant Design Vue 5 + 腾讯云控制台信息架构范式。
2. **统一外壳采用项目已有的 `.nail-list-page` 体系**（含 `nail-studio.css`），而不是改用 `<Page>` 内置页头——因为前者已经是腾讯云控制台观感（64px 页头高、`clamp(22px,2vw,27px)` 标题、玫瑰色令牌、暗色覆盖），且 10 个页面已在使用。
3. **保留 tailwind 工具类**用于页面内部细微布局，只强制页头/筛选/表格/分页/抽屉/卡片外壳走 `--nail-*` 令牌——避免 421 处全量替换带来的高风险。
4. **特化工作区只统一页头与令牌，不重构其主体布局**：`conversations`（会话列表+时间线+接管面板）、`creation`（任务轨道+生成器）、`experience`（3D 查看器）、`knowledge`（文档视图切换）、`dashboard`（指标卡+图表）的专属交互保持不变。
5. **分批提交**，每批一个 commit，便于回滚。
6. 假设 dev 环境可正常启动（Docker 提供 Redis/MinIO，MySQL 3306 本机）用于浏览器验证。
