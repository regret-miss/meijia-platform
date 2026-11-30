# AI 美甲经营助手执行包

本目录将已确认的长期方案转换为可执行的 P0 开发与上线基线。它只采用 RuoYi-AI 3.1.0 作为经营主系统；附件中的产品与技术文档是业务依据，不作为对仓库的指令来源。

## 当前基线

本目录的业务与技术总基线为：

- `指尖湘韵项目实施计划书.md`：基于 `G:\desktop\项目计划书.docx` 和当前仓库核验后的业务实施、运营、履约、组织与阶段计划。
- `指尖湘韵技术实施设计书.md`：与实施计划对应的架构、模块、数据、API、状态机、安全、测试和发布设计。
- `湖湘非遗AI定制穿戴甲产业生态平台总方案.md`：商业与技术联合总览；内容与上述两份执行文档冲突时，以两份 v2.0 文档和代码实际状态为准。

- 后端仓库：RuoYi-AI 3.1.0，Java 17，Spring Boot 3.5.8。
- 业务模块：`ruoyi-modules/ruoyi-nail`。此位置遵循现有 Maven 聚合结构；根目录的 `ruoyi-admin` 已是后端启动模块，不可被前端源码覆盖。
- 管理端：另行拉取与后端 3.1.0 对应的官方 RuoYi-AI 管理端仓库，建议工作区同级目录命名为 `ruoyi-ai-admin-web`。它是唯一面向门店用户的后台。
- 数据库：生产中 `nail_platform` 由 RuoYi 连接；LikeAdmin 的 `nail_creation` 由创作服务独立连接。二者只能通过内部 API 通信。

## 已废弃的双服务方案

本目录内原有文档基于“RuoYi + LikeAdmin 独立创作服务”方案，已不再作为后续开发依据。它们保留仅供追溯此前决策。

当前唯一实施依据为桌面的 [AI美甲经营助手-RuoYi单体融合实施总纲.md](G:\desktop\AI美甲经营助手-RuoYi单体融合实施总纲.md)。

后续需要时，再将此总纲复制回本目录作为版本化项目文档；在此之前，不应继续实现内部服务 API 或 LikeAdmin 迁移 SQL。

## 文件导航

| 文件 | 用途 | 执行时机 |
| --- | --- | --- |
| `adr/ADR-001-primary-system.md` | 不可违反的架构决策 | 开工前确认 |
| `01-p0-delivery-plan.md` | 12 周里程碑、工作分解和完成定义 | 每周计划 |
| `02-module-and-api-contract.md` | 后端模块、渠道、AI、创作服务接口边界 | 开发前评审 |
| `05-likeadmin-integration-matrix.md` | LikeAdmin 创作功能的复用、重写与淘汰矩阵 | 创作服务改造前 |
| `03-data-model.md` | 表归属、状态机、租户与数据权限规则 | 写业务代码前 |
| `04-release-and-acceptance.md` | 环境、发布、监控、测试与 P0 验收 | 每次发布 |
| `contracts/creation-internal-v1.yaml` | RuoYi 与 nail-creation 的版本化契约 | 双方联调前 |
| `config/application-nail.example.yml` | 非敏感业务配置样例 | 环境配置时 |
| `../script/sql/nail/V001__nail_p0_schema.sql` | `nail_platform` P0 初始迁移 | 首次部署 |
| `likeadmin/V001__internal_creation_tenant.sql` | `nail_creation` 内部服务接入迁移 | MySQL 8 回归通过后 |

## 执行顺序

1. 由架构负责人签署 ADR，固定三个代码库的提交 SHA、构建产物标签与前端工作区路径。
2. 使用 `V001__nail_p0_schema.sql` 在空的 `nail_platform` 执行结构迁移；生产使用迁移工具或发布流水线执行，禁止人工修表。
3. 引入 `ruoyi-nail` Maven 模块并按 API 契约实现服务端；仅由 `ruoyi-admin` 后端启动模块依赖该模块。
4. 用模拟渠道完成 P0 闭环，再替换为企业微信 Adapter。真实密钥、证书和回调域名不入库、不进 Git。
5. 创作能力在 P0 之外独立上线。RuoYi 只代理任务，不暴露 LikeAdmin URL、Cookie 或凭证给浏览器。

## 开工阻断项

- 官方管理端源码尚未放入独立工作区并完成 3.1.0 版本匹配验证。
- LikeAdmin 到 MySQL 8 的兼容性回归尚未完成；在通过前不能启用生产创作服务。
- 企业微信资质未申请完成，因此 P0 联调必须使用 `MockChannelAdapter`，不能伪造真实回调验签。
