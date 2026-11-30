# B 端方案页素材 —— 唯一维护人:lqy
# 命名规范:business-{区块}-{描述}.webp
#
# 当前状态:data.ts 里的图片暂用 AI 生成图 URL(内容匹配,便于直接预览)。
# 替换为正式素材时,把 data.ts 里对应的 AI(...) 改为 asset('business/xxx.webp'),
# 并按下列命名上传同名文件即可自动生效:
#   business-banner-enterprise.webp            区块 1 Hero 主视觉
#   business-tier-enterprise.webp              区块 2 集团企业方案
#   business-tier-ecommerce.webp               区块 2 电商虚拟试甲组件
#   business-tier-smb.webp                     区块 2 中小品牌与门店轻量方案
#   business-capability-patterns.webp          区块 3 湖湘非遗纹样库
#   business-capability-ai.webp                区块 3 AI 智能设计引擎
#   business-capability-tryon.webp             区块 3 手部建档 · AR 试甲 · 微米级智造
#   business-story-design.webp                 区块 5 案例:设计工作室
#   business-story-chain.webp                  区块 5 案例:区域美业连锁
#   business-story-brand.webp                  区块 5 案例:文创合作品牌
#   business-news-01.webp                      区块 6 新闻 1
#   business-news-02.webp                      区块 6 新闻 2
#   business-news-03.webp                      区块 6 新闻 3
#
# 说明:素材缺失时 asset() 返回空串,LazyImage 会显示 shimmer 占位,不会破版。
# 区块 5/6 的图当前为页面私有副本(views/business/data.ts),不跨页引用。