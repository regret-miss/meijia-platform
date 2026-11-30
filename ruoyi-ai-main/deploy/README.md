# P0 单机部署与监控告警

## 组成

- `docker-compose.yml`：MySQL 8 + Redis 7 + 应用（ruoyi-admin，端口 6039）+ Prometheus + Grafana。
- `prometheus/prometheus.yml`：抓取 `/actuator/prometheus`（依赖 ruoyi-admin 已引入 `micrometer-registry-prometheus`，`management.endpoints.web.exposure.include: '*'` 已默认暴露）。
- `prometheus/alerts.yml`：接待链路告警（死信、租约耗尽、队列饱和、接管 SLA 升级、租户自动降级），事件名与 `ReceptionMetrics` 埋点一一核对。

## 上线前 checklist（企业级硬要求，全部通过才允许部署）

1. `.env` 注入全部必填密钥（**无默认值，缺失即启动失败**）：`MONITOR_USERNAME`、`MONITOR_PASSWORD`、`JWT_SECRET_KEY`（≥32 位随机串，`openssl rand -base64 48` 生成）、`DB_USERNAME`、`DB_PASSWORD`，另有 `MYSQL_ROOT_PASSWORD`、`REDIS_PASSWORD`、`GRAFANA_PASSWORD`。
2. 生产 `application-prod.yml` 已确认 `p6spy: false`（全量 SQL 入日志会落盘客户消息正文/手机号，违反隐私治理承诺）。
3. `JWT_SECRET_KEY` 已覆盖 `sa-token.jwt-secret-key` 默认弱密钥（仓库内默认值仅限本地开发）。
4. Prometheus 抓取密码文件与 `MONITOR_PASSWORD` 一致（见下文第 3 步）。
5. 企微回调域名 HTTPS 有效、`wecom-routes` 各路由 Token/AesKey 与企微后台一致。
6. 空库迁移 V001→V030 全量执行且 `V029` 验收断言无输出（套餐未被截断）。

## 上线步骤

1. **迁移门禁**：空 MySQL 8 库按序执行 `docs/script/sql/nail` 全量迁移（V001 至最新），再启动应用。
2. `mkdir deploy/config`，把可运行环境的 `application-prod.yml` 复制进去，将数据源指向 `nail-mysql:3306`、Redis 指向 `nail-redis:6379`；确认 `spring.boot.admin.client.username/password` 已配置（actuator 走 HTTP Basic，Prometheus 抓取复用同一凭据）。
3. 创建 Prometheus 抓取密码文件：`echo -n '<monitor密码>' > deploy/prometheus/monitor.password`（与上一步 username/password 对齐）。
4. `.env` 或 shell 注入密码：`MYSQL_ROOT_PASSWORD`、`REDIS_PASSWORD`、`GRAFANA_PASSWORD`。
5. `docker compose up -d --build`，验证 `http://localhost:6039/actuator/prometheus` 有 `nail_reception_*` 指标（浏览器访问会要求 Basic 认证）。
6. Grafana（127.0.0.1:3000）添加 Prometheus 数据源 `http://nail-prometheus:9090`，导入按 `nail.reception.*` 组织的看板。Prometheus 与 Grafana 仅绑定本机回环地址，外部访问请走 SSH 隧道或反代。

## 企业微信（微信客服）接入配置

在 `application-prod.yml` 增加（灰度时才开启 `wecom-enabled`）：

```yaml
nail:
  reception:
    wecom-enabled: true
    wecom-routes:
      shop-main:            # 路由键，对应回调 URL 中的 {routeKey}
        tenant-id: tenant-a
        corp-id: ww你的企业ID
        token: 企微后台生成的Token
        encoding-aes-key: 43位EncodingAesKey
        kf-secret: 微信客服应用的Secret
        open-kf-id: 可选，微信客服账号
```

企微后台「微信客服 → API」：回调 URL 填 `https://你的域名/nail/channels/wecom/shop-main/callback`
（同一地址同时承载 GET 验证与 POST 推送），Token 与 EncodingAesKey 与配置一致。
消息采用"事件通知 + sync_msg 拉取"模型：回调线程不做外呼，拉取由 WecomPullService 异步执行，
游标仅在整批落库成功后推进，失败由企微重推或 60 秒定时兜底重拉（入站唯一键去重，at-least-once）。

## 火山方舟生图配置

```yaml
nail:
  creation:
    enabled: true
    provider: volcengine          # 灰度前保持 mock
    model: doubao-seedream-5-0-lite-250620
    prompt-profile: auto          # 或 4 / 4.5 / 5-lite / 5-pro
    sharpen-amount: 0             # >0 启用轻量锐化
    volcengine:
      api-key: ${VOLC_ARK_API_KEY}
      model: doubao-seedream-5-0-lite-250620
      fallback-models: [ doubao-seedream-5-0-pro-250620 ]
```

## 告警验收

触发一次 `message_dead_lettered`（把 mock 渠道 `send-failure` 打开并耗尽重试），
确认 Prometheus `ALERTS{alertname="NailReceptionDeadLetter"}` 出现为 firing。
