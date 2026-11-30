# viewer 站（ruoyi-viewer-web）生产镜像
#
 # 构建上下文必须是仓库根（g:\desktop\meijia）：viewer-web 通过 file:../packages/nail-viewer
 # 引用体验包，pnpm 装依赖时要读得到它。仓库根的 .dockerignore 用白名单把无关目录裁掉了。
 #
 # 构建（仓库根执行）：
 #   docker build -f ruoyi-viewer-web/deploy/Dockerfile -t ruoyi-ai-viewer:latest .
 #
 # 端侧分割模型（可选但建议）：训练产物不在本仓库，构建前拷到
 #   ruoyi-viewer-web/deploy/models/nail_unet.onnx
 # 没有它镜像也能构建，/tryon 会退回关键点贴合（页面行为已有降级分支）。
 #
 # 可选构建参数：微信内稳妥轨的 hand_landmarker.task 自托管地址（缺省走官方 CDN，国内可能不可达）
 #   --build-arg VITE_HAND_LANDMARKER_MODEL=/models/mediapipe/hand_landmarker.task

# ==================== 构建阶段 ====================
FROM node:22-alpine AS builder

RUN npm i -g corepack && corepack enable && \
    apk add --no-cache tzdata && \
    cp /usr/share/zoneinfo/Asia/Shanghai /etc/localtime && \
    echo "Asia/Shanghai" > /etc/timezone

# 稳妥轨模型地址是构建期变量（打进 JS 包），留空保持代码里的官方 CDN 缺省
ARG VITE_HAND_LANDMARKER_MODEL=""
ENV VITE_HAND_LANDMARKER_MODEL=${VITE_HAND_LANDMARKER_MODEL}

WORKDIR /app

# 先只拷依赖清单与 file: 依赖的完整源码，最大化 Docker 层缓存。
# 注意 nail-viewer 的 src 必须在 install 前就位：pnpm 对 file: 依赖做内容快照，
# 晚拷会让 node_modules 里的包缺 src，vue-tsc 直接 TS2307。
COPY ruoyi-viewer-web/package.json ruoyi-viewer-web/pnpm-lock.yaml ./ruoyi-viewer-web/
COPY packages/nail-viewer/package.json ./packages/nail-viewer/
COPY packages/nail-viewer/src ./packages/nail-viewer/src
WORKDIR /app/ruoyi-viewer-web
RUN pnpm install --frozen-lockfile

WORKDIR /app
COPY ruoyi-viewer-web/index.html ruoyi-viewer-web/vite.config.ts ruoyi-viewer-web/tsconfig.json ./ruoyi-viewer-web/
COPY ruoyi-viewer-web/src ./ruoyi-viewer-web/src
COPY ruoyi-viewer-web/public ./ruoyi-viewer-web/public
COPY ruoyi-viewer-web/scripts ./ruoyi-viewer-web/scripts

# U-Net 模型从上下文拷到固定路径，weights 脚本按 VITE_UNET_MODEL_PATH 取（缺失时只告警不失败）
COPY ruoyi-viewer-web/deploy/models/ /opt/models/
ENV VITE_UNET_MODEL_PATH=/opt/models/nail_unet.onnx

WORKDIR /app/ruoyi-viewer-web
# pnpm run build = copy-handpose-weights + copy-unet-model + vue-tsc + vite build
RUN pnpm run build

# ==================== 生产阶段 ====================
FROM nginx:stable-alpine AS production

RUN apk add --no-cache tzdata && \
    cp /usr/share/zoneinfo/Asia/Shanghai /etc/localtime && \
    echo "Asia/Shanghai" > /etc/timezone

# ORT Web 的 glue 文件是 .mjs，nginx 默认 MIME 表不带，必须显式声明（否则模块加载直接失败）。
# 只补 mjs：连 js 一起写会触发 duplicate extension 告警。
RUN echo "types { application/javascript mjs; }" > /etc/nginx/conf.d/mjs.conf \
    && rm -rf /etc/nginx/conf.d/default.conf

COPY --from=builder /app/ruoyi-viewer-web/dist /usr/share/nginx/html
# 注意不能用官方镜像的 /etc/nginx/templates/ 机制：那里渲染产物落在 conf.d/，
# 而本模板是完整 nginx.conf（含 events/http），嵌套会起不来。沿用 admin-web 的
# "自定义 entrypoint + envsubst → /etc/nginx/nginx.conf" 模式。
COPY ruoyi-viewer-web/deploy/nginx.conf.template /etc/nginx/nginx.conf.template
COPY ruoyi-viewer-web/deploy/docker-entrypoint.sh /docker-entrypoint.sh
RUN chmod +x /docker-entrypoint.sh

EXPOSE 5687

# 缺省指向同宿主机的后端；compose 里会被覆盖成容器网络地址
ENV UPSTREAM_HOST=127.0.0.1:6039

CMD ["/docker-entrypoint.sh"]
