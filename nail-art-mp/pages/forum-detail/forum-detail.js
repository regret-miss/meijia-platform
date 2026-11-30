import { nailStore } from '../../utils/mockData.js'
import { UI_SVGS } from '../../utils/uiAssets.js'
import { nailApi, resolveMediaUrl, getFriendlyErrorMessage } from '../../utils/api.js'
import { getHeaderTopPx } from '../../utils/layout.js'
import { getCachedLocation } from '../../utils/location.js'
import { navigateSmart } from '../../utils/nailHelpers.js'

function calcTotalCommentCount(comments) {
  return (comments || []).reduce((sum, c) => sum + 1 + ((c.replies && c.replies.length) || 0), 0)
}

function formatTimeLabel(raw) {
  if (!raw || raw === '刚刚') return '刚刚'
  return String(raw).slice(0, 16).replace('T', ' ')
}

Page({
  data: {
    headerTopPx: getHeaderTopPx(),
    svg: UI_SVGS,
    post: null,
    totalCommentCount: 0,
    myAvatar: '/static/images/avatar-1.jpg',
    currentSlide: 0,
    slides: [],
    isFollowed: false,
    isLiked: false,
    isStarred: false,
    likeCount: 0,
    starCount: 0,
    // 按钮微特效状态
    followBurst: false,
    likeBurst: false,
    starBurst: false,
    // 吸键盘评论输入弹层状态
    composerVisible: false,
    composerFocus: false,
    keyboardHeight: 0,
    commentText: '',
    commentTextTrimmed: false,
    submittingComment: false,
    replyParentId: '0',
    replyTargetName: '',
    replyIsSub: false,
    commentSort: 'hot',
    selectedSkinTag: '黄一白 · M码',
    skinTags: ['黄一白 · M码', '冷白皮 · S码', '求拼单同款', '宽甲床友好'],
    hashtags: ['#非遗穿戴甲', '#美甲测评', '#显白猫眼', '#手工穿戴甲', '#LUMI美甲']
  },

  onLoad(options) {
    try {
      wx.showShareMenu({ withShareTicket: true, menus: ['shareAppMessage', 'shareTimeline'] })
    } catch (e) {}
    nailApi.getProfile()
      .then((p) => {
        if (!p) return
        const patch = {}
        if (p.avatarUrl) patch.myAvatar = resolveMediaUrl(p.avatarUrl)
        const shortSize = p.nailSize ? String(p.nailSize).split(' ')[0] : ''
        if (p.skinTone && shortSize) {
          const myTag = `${p.skinTone} · ${shortSize}`
          patch.selectedSkinTag = myTag
          if (!this.data.skinTags.includes(myTag)) {
            patch.skinTags = [myTag, ...this.data.skinTags.slice(0, 3)]
          }
        }
        if (Object.keys(patch).length) this.setData(patch)
      })
      .catch(() => {})
    const id = options && options.id
    if (id) {
      this._postId = String(id)
      this.loadDetail(id)
    } else {
      const idx = Number((options && options.index) || 0)
      const fallback = nailStore.posts[idx] || nailStore.posts[0]
      if (fallback && fallback.id) {
        this._postId = String(fallback.id)
        this.loadDetail(fallback.id)
      }
    }
  },

  onUnload() {
    ;[
      '_backTimer',
      '_focusTimer',
      '_likeBurstTimer',
      '_starBurstTimer',
      '_followBurstTimer',
      '_commentLikeTimer'
    ].forEach((k) => {
      if (this[k]) {
        clearTimeout(this[k])
        this[k] = null
      }
    })
  },

  async loadDetail(id) {
    try {
      const detail = await nailApi.getPostDetail(id)
      if (!detail || !detail.post) return
      const p = detail.post
      const comments = (detail.comments || []).map((c) => ({
        id: String(c.id),
        author: c.authorName || '美甲体验官',
        isAuthor: !!c.isAuthor,
        avatar: resolveMediaUrl(c.authorAvatar) || '/static/images/avatar-1.jpg',
        roleTag: c.roleTag || '',
        content: c.content || '',
        time: formatTimeLabel(c.createTime),
        rawTime: c.createTime || '',
        location: c.location || '湖南',
        likes: Number(c.likeCount || 0),
        liked: !!c.liked,
        justLiked: false,
        replies: (c.replies || []).map((r) => ({
          id: String(r.id),
          author: r.authorName || '美甲体验官',
          isAuthor: !!r.isAuthor,
          avatar: resolveMediaUrl(r.authorAvatar) || '/static/images/avatar-1.jpg',
          content: r.content || '',
          time: formatTimeLabel(r.createTime),
          location: r.location || '湖南'
        }))
      }))

      const sortedComments = this.sortCommentList(comments, this.data.commentSort)
      const totalCount = calcTotalCommentCount(sortedComments)

      const mapped = {
        id: String(p.id),
        title: p.title,
        content: p.content,
        topicTag: p.topicTag,
        author: p.authorName,
        avatar: resolveMediaUrl(p.authorAvatar) || '/static/images/avatar-1.jpg',
        time: formatTimeLabel(p.createTime),
        linkedProductId: p.linkedProductId,
        linkedProductName: p.linkedProductName,
        linkedProductPrice: Math.round((p.linkedProductPriceCent || 0) / 100),
        linkedProductThumb: resolveMediaUrl(p.linkedProductThumb),
        commentCount: totalCount,
        comments: sortedComments
      }
      const tags = [p.topicTag, '#非遗穿戴甲', '#美甲测评', '#显白猫眼', '#LUMI美甲'].filter(Boolean)
      const uniqueTags = Array.from(new Set(tags))
      const resolvedImgs = (p.images || []).map((u) => resolveMediaUrl(u)).filter(Boolean)

      this.setData({
        post: mapped,
        totalCommentCount: totalCount,
        hashtags: uniqueTags,
        slides: resolvedImgs.length ? resolvedImgs : [mapped.linkedProductThumb || '/static/images/nail-1.jpg'],
        isFollowed: !!p.followed,
        isLiked: !!p.liked,
        isStarred: !!p.starred,
        likeCount: p.likeCount || 0,
        starCount: p.starCount || 0
      })
    } catch (e) {
      wx.showToast({ title: '笔记加载失败', icon: 'none' })
    }
  },

  syncPostToStore(patch) {
    if (!this._postId || !Array.isArray(nailStore.posts)) return
    nailStore.posts = nailStore.posts.map((item) =>
      String(item.id) === String(this._postId) ? { ...item, ...patch } : item
    )
  },

  goBack() {
    wx.navigateBack({ fail: () => navigateSmart('/pages/forum/forum') })
  },

  onSlideChange(e) {
    this.setData({ currentSlide: e.detail.current || 0 })
  },

  onSwiperChange(e) {
    this.onSlideChange(e)
  },

  previewSlide(e) {
    const url = (e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.url) || this.data.slides[0]
    if (url && this.data.slides && this.data.slides.length) {
      wx.previewImage({ urls: this.data.slides, current: url })
    }
  },

  // ========== 吸键盘弹出输入层：每次点击 100% 稳定自动弹出键盘 ==========
  openComposer() {
    this.focusInputReliably()
  },

  focusInputReliably(extraPatch = {}) {
    if (this._focusTimer) {
      clearTimeout(this._focusTimer)
      this._focusTimer = null
    }
    // 先置 focus=false 再在下一帧置 true，保证微信 <input> 每次都能稳定拉起键盘
    this.setData(
      {
        ...extraPatch,
        composerVisible: true,
        composerFocus: false
      },
      () => {
        this._focusTimer = setTimeout(() => {
          this.setData({ composerFocus: true })
          this._focusTimer = null
        }, 40)
      }
    )
  },

  closeComposer() {
    if (this._focusTimer) {
      clearTimeout(this._focusTimer)
      this._focusTimer = null
    }
    this.setData({
      composerFocus: false,
      composerVisible: false,
      keyboardHeight: 0
    })
  },

  noop() {},

  onComposerFocus(e) {
    const h = (e && e.detail && Number(e.detail.height)) || 0
    if (h > 0) this.setData({ keyboardHeight: h })
  },

  onComposerBlur() {
    this.setData({ composerFocus: false, keyboardHeight: 0 })
  },

  onKeyboardHeightChange(e) {
    const h = (e && e.detail && Number(e.detail.height)) || 0
    this.setData({ keyboardHeight: h })
  },

  // 点击底部评论图标：先平滑滚到评论区，同时自动拉起输入弹层与键盘
  tapBottomComment() {
    try {
      wx.pageScrollTo({
        selector: '#comment-section',
        duration: 240
      })
    } catch (e) {}
    this.focusInputReliably()
  },

  triggerFocusInput() {
    this.openComposer()
  },

  cancelReplyTarget() {
    this.setData({
      replyParentId: '0',
      replyTargetName: '',
      replyIsSub: false
    })
    this.focusInputReliably()
  },

  pickQuickComment() {
    const presets = [
      '这也太显白了吧！已加入心愿单',
      '质感好绝，请问 M 码贴合度怎么样？',
      '非遗手工细节拉满，求拼单同款~',
      '日常通勤百搭，已经冲了同款！'
    ]
    wx.showActionSheet({
      itemList: presets,
      success: (res) => {
        const picked = presets[res.tapIndex]
        if (picked) {
          this.focusInputReliably({
            commentText: picked,
            commentTextTrimmed: true
          })
        }
      }
    })
  },

  // ========== 评论排序、标签、回复与真实提交 ==========
  sortCommentList(list, sortKey) {
    const arr = (list || []).slice()
    if (sortKey === 'latest') {
      arr.sort((a, b) => {
        const tDiff = String(b.rawTime || b.time || '').localeCompare(String(a.rawTime || a.time || ''))
        if (tDiff !== 0) return tDiff
        return Number(b.id || 0) - Number(a.id || 0)
      })
    } else {
      arr.sort((a, b) => {
        const scoreB = Number(b.likes || 0) * 2 + ((b.replies && b.replies.length) || 0)
        const scoreA = Number(a.likes || 0) * 2 + ((a.replies && a.replies.length) || 0)
        if (scoreB !== scoreA) return scoreB - scoreA
        return String(b.rawTime || b.time || '').localeCompare(String(a.rawTime || a.time || ''))
      })
    }
    return arr
  },

  switchCommentSort(e) {
    const sortKey = e.currentTarget.dataset.sort || 'hot'
    if (sortKey === this.data.commentSort) return
    const updates = { commentSort: sortKey }
    if (this.data.post && Array.isArray(this.data.post.comments)) {
      updates['post.comments'] = this.sortCommentList(this.data.post.comments, sortKey)
    }
    this.setData(updates)
  },

  selectSkinTag(e) {
    const tag = e.currentTarget.dataset.tag || ''
    // 支持再次点击取消选中标签
    const next = this.data.selectedSkinTag === tag ? '' : tag
    this.setData({ selectedSkinTag: next })
  },

  onCommentInput(e) {
    const val = e.detail.value || ''
    this.setData({
      commentText: val,
      commentTextTrimmed: val.trim().length > 0
    })
  },

  replyToComment(e) {
    const ds = (e && e.currentTarget && e.currentTarget.dataset) || {}
    const rootId = ds.rootId || ds.id || '0'
    const author = ds.author || ''
    const isSub = String(ds.isSub || '0') === '1'
    this.focusInputReliably({
      replyParentId: String(rootId),
      replyTargetName: author,
      replyIsSub: isSub
    })
  },

  replyComment(e) {
    this.replyToComment(e)
  },

  async submitComment() {
    const rawText = (this.data.commentText || '').trim()
    if (!rawText) {
      wx.showToast({ title: '请先输入评论内容', icon: 'none' })
      return
    }
    if (!this._postId || this.data.submittingComment) return

    const parentIdStr = this.data.replyParentId || '0'
    const parentIdNum = parentIdStr !== '0' ? Number(parentIdStr) : 0
    const isReply = parentIdNum > 0
    // 回复二级评论时自动补上 @被回复人，确保上下文清晰且挂在根评论下不丢数据
    const finalContent = (isReply && this.data.replyIsSub && this.data.replyTargetName && !rawText.startsWith(`@${this.data.replyTargetName}`))
      ? `回复 @${this.data.replyTargetName}：${rawText}`
      : rawText

    const cachedLoc = getCachedLocation()
    const locationCity = (cachedLoc && cachedLoc.city) || '湖南'

    this.setData({ submittingComment: true })
    try {
      const created = await nailApi.addComment(this._postId, {
        parentId: parentIdNum,
        content: finalContent,
        roleTag: this.data.selectedSkinTag || '',
        location: locationCity
      })

      const newNode = {
        id: String((created && created.id) || `local-${Date.now()}`),
        author: (created && created.authorName) || '我',
        isAuthor: !!(created && created.isAuthor),
        avatar: resolveMediaUrl(created && created.authorAvatar) || this.data.myAvatar,
        roleTag: (created && created.roleTag) || this.data.selectedSkinTag || '',
        content: (created && created.content) || finalContent,
        time: formatTimeLabel((created && created.createTime) || '刚刚'),
        rawTime: new Date().toISOString(),
        location: (created && created.location) || locationCity,
        likes: 0,
        liked: false,
        justLiked: false,
        isNew: true,
        replies: []
      }

      const currentComments = (this.data.post && this.data.post.comments ? this.data.post.comments : []).slice()
      let nextComments
      if (isReply) {
        let attached = false
        nextComments = currentComments.map((c) => {
          if (String(c.id) !== String(parentIdStr)) return c
          attached = true
          return {
            ...c,
            replies: [...(c.replies || []), newNode]
          }
        })
        if (!attached) nextComments = [newNode, ...currentComments]
      } else {
        // 新发表的主评置顶展示，即时反馈可见
        nextComments = [newNode, ...currentComments]
      }

      const nextTotal = calcTotalCommentCount(nextComments)
      this.setData({
        'post.comments': nextComments,
        'post.commentCount': nextTotal,
        totalCommentCount: nextTotal,
        commentText: '',
        commentTextTrimmed: false,
        replyParentId: '0',
        replyTargetName: '',
        replyIsSub: false,
        composerFocus: false,
        composerVisible: false,
        keyboardHeight: 0,
        submittingComment: false
      })
      this.syncPostToStore({ commentCount: nextTotal })
      wx.showToast({ title: isReply ? '回复成功' : '评论成功', icon: 'success' })
    } catch (e) {
      this.setData({ submittingComment: false })
      wx.showToast({ title: getFriendlyErrorMessage(e, '评论失败，请重试'), icon: 'none' })
    }
  },

  // 评论点赞：乐观更新 + 心动微弹特效 + 零整页重刷
  async toggleCommentLike(e) {
    const id = String((e && e.currentTarget && e.currentTarget.dataset && e.currentTarget.dataset.id) || '')
    if (!id || !this.data.post || !Array.isArray(this.data.post.comments)) return

    const prevList = this.data.post.comments
    const target = prevList.find((c) => String(c.id) === id)
    if (!target) return

    const optimisticLiked = !target.liked
    const optimisticLikes = Math.max(0, Number(target.likes || 0) + (optimisticLiked ? 1 : -1))
    const applyPatch = (list, liked, likes, justLiked) =>
      list.map((c) => (String(c.id) === id ? { ...c, liked, likes, justLiked } : c))

    this.setData({
      'post.comments': applyPatch(prevList, optimisticLiked, optimisticLikes, optimisticLiked)
    })

    if (optimisticLiked) {
      if (this._commentLikeTimer) clearTimeout(this._commentLikeTimer)
      this._commentLikeTimer = setTimeout(() => {
        if (!this.data.post || !this.data.post.comments) return
        const cleared = this.data.post.comments.map((c) => (c.justLiked ? { ...c, justLiked: false } : c))
        this.setData({ 'post.comments': cleared })
        this._commentLikeTimer = null
      }, 460)
    }

    try {
      const res = await nailApi.likeComment(id)
      const serverLiked = res && res.liked != null ? !!res.liked : optimisticLiked
      if (serverLiked !== optimisticLiked && this.data.post && this.data.post.comments) {
        const fixedLikes = Math.max(0, Number(target.likes || 0) + (serverLiked ? 1 : -1))
        this.setData({
          'post.comments': applyPatch(this.data.post.comments, serverLiked, fixedLikes, false)
        })
      }
    } catch (err) {
      // 失败回滚
      this.setData({ 'post.comments': prevList })
      wx.showToast({ title: '点赞失败', icon: 'none' })
    }
  },

  likeCommentItem(e) {
    this.toggleCommentLike(e)
  },

  // ========== 关注 / 点赞 / 收藏（带专属微动效 + 回写列表缓存） ==========
  async toggleFollow() {
    if (!this._postId) return
    try {
      const res = await nailApi.toggleFollowPostAuthor(this._postId)
      const followed = !!(res && res.followed)
      this.setData({ isFollowed: followed, followBurst: true })
      this.syncPostToStore({ followed })
      if (this._followBurstTimer) clearTimeout(this._followBurstTimer)
      this._followBurstTimer = setTimeout(() => {
        this.setData({ followBurst: false })
        this._followBurstTimer = null
      }, 360)
      wx.showToast({ title: followed ? '已关注作者' : '已取消关注', icon: 'none' })
    } catch (e) {
      wx.showToast({ title: '关注操作失败', icon: 'none' })
    }
  },

  async toggleLike() {
    if (!this._postId || this._reacting) return
    this._reacting = true
    try {
      const res = await nailApi.reactPost(this._postId, 'LIKE')
      const nowLiked = !!res.active
      this.setData({
        isLiked: nowLiked,
        likeCount: res.likeCount,
        likeBurst: nowLiked
      })
      this.syncPostToStore({ liked: nowLiked, likes: res.likeCount })
      if (nowLiked) {
        if (this._likeBurstTimer) clearTimeout(this._likeBurstTimer)
        this._likeBurstTimer = setTimeout(() => {
          this.setData({ likeBurst: false })
          this._likeBurstTimer = null
        }, 460)
      }
    } catch (e) {
      wx.showToast({ title: getFriendlyErrorMessage(e, '点赞失败'), icon: 'none' })
    } finally {
      this._reacting = false
    }
  },

  async toggleStar() {
    if (!this._postId || this._reacting) return
    this._reacting = true
    try {
      const res = await nailApi.reactPost(this._postId, 'STAR')
      const nowStarred = !!res.active
      this.setData({
        isStarred: nowStarred,
        starCount: res.starCount,
        starBurst: nowStarred
      })
      this.syncPostToStore({ starred: nowStarred })
      if (nowStarred) {
        if (this._starBurstTimer) clearTimeout(this._starBurstTimer)
        this._starBurstTimer = setTimeout(() => {
          this.setData({ starBurst: false })
          this._starBurstTimer = null
        }, 460)
      }
    } catch (e) {
      wx.showToast({ title: getFriendlyErrorMessage(e, '收藏失败'), icon: 'none' })
    } finally {
      this._reacting = false
    }
  },

  goSearchTopic(e) {
    const { topic, keyword } = (e && e.currentTarget && e.currentTarget.dataset) || {}
    const q = topic || keyword || ''
    if (q) {
      wx.navigateTo({ url: `/pages/forum-search/forum-search?q=${encodeURIComponent(q)}` })
    }
  },

  handleDislike() {
    if (this._postId) {
      if (!Array.isArray(nailStore.hiddenPostIds)) nailStore.hiddenPostIds = []
      if (!nailStore.hiddenPostIds.includes(String(this._postId))) {
        nailStore.hiddenPostIds.push(String(this._postId))
      }
      try {
        const prev = wx.getStorageSync('lumi_hidden_posts_v1')
        const merged = Array.from(new Set([...(Array.isArray(prev) ? prev : []), ...nailStore.hiddenPostIds]))
        wx.setStorageSync('lumi_hidden_posts_v1', merged)
      } catch (e) {}
    }
    wx.showToast({ title: '已隐藏并减少同类推荐', icon: 'none' })
    this._backTimer = setTimeout(() => this.goBack(), 450)
  },

  usePostAsAiRef() {
    const p = this.data.post
    const slides = this.data.slides || []
    const refUrl = slides[this.data.currentSlide] || slides[0] || ''
    nailStore.pendingAiDraft = {
      prompt: p && p.title ? `参考「${p.title}」的配色与质感，为我做一款更显白高级的穿戴甲改款` : '参考这篇实拍笔记的色彩与光泽质感，生成专属穿戴甲设计',
      refImage: refUrl,
      refSourceLabel: p && p.title ? `美甲墙：${p.title.slice(0, 12)}` : '美甲墙实拍参考图'
    }
    navigateSmart('/pages/ai/ai')
  },

  openLinkedProduct() {
    if (!this.data.post || !this.data.post.linkedProductId) return
    wx.navigateTo({ url: `/pages/product-detail/product-detail?id=${this.data.post.linkedProductId}` })
  },

  onShareAppMessage() {
    const p = this.data.post
    return {
      title: p ? `${p.title} · LUMI 美甲墙实拍` : 'LUMI 美甲墙实拍笔记',
      path: this._postId ? `/pages/forum-detail/forum-detail?id=${this._postId}` : '/pages/forum/forum',
      imageUrl: (this.data.slides && this.data.slides[0]) || undefined
    }
  },

  onShareTimeline() {
    const p = this.data.post
    return {
      title: p ? `${p.title} · LUMI 美甲墙` : 'LUMI 美甲墙实拍笔记',
      query: this._postId ? `id=${this._postId}` : '',
      imageUrl: (this.data.slides && this.data.slides[0]) || undefined
    }
  }
})
