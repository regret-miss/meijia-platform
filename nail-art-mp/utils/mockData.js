export function createNailArtPoster({
  style = 'cat-eye'
} = {}) {
  const photoMap = {
    'cat-eye': '/static/images/nail-1.jpg',
    'aurora': '/static/images/nail-2.jpg',
    'floral': '/static/images/nail-3.jpg',
    'chrome': '/static/images/nail-4.jpg',
    'french': '/static/images/nail-5.jpg'
  }
  return photoMap[style] || photoMap['cat-eye']
}

const INITIAL_PRODUCTS = [
  {
    id: 'prod-1',
    name: '青提冰萃 · 玻璃珠猫眼穿戴甲',
    subtitle: '清透草木绿渐变 + 高密瓷白晶石猫眼，显白不挑皮',
    price: 128,
    originalPrice: 188,
    sales: '2.4k 人已入手',
    rating: 4.9,
    category: 'cat-eye',
    categoryLabel: '晶石猫眼',
    tag: '春日销冠',
    shape: '杏仁甲',
    lengthLabel: '中长款 (16mm)',
    duration: '可反复佩戴 · 赠果冻胶工具包',
    swatchColors: ['#A9E38B', '#E5F7DC', '#57B832'],
    image: '/static/images/nail-1.jpg',
    wantCount: 1420,
    commentCount: 86
  },
  {
    id: 'prod-2',
    name: '月光海盐 · 极光腮红冰透法式',
    subtitle: '裸粉果冻底色叠加月光白极光粉，温柔通勤天花板',
    price: 108,
    originalPrice: 158,
    sales: '1.9k 人已入手',
    rating: 4.9,
    category: 'aurora',
    categoryLabel: '冰透极光',
    tag: '显白神仙款',
    shape: '短方圆',
    lengthLabel: '日常短款 (13mm)',
    duration: '办公打字零负担 · 纯手工定制',
    swatchColors: ['#F9DCE3', '#E8F3F1', '#D4A5B5'],
    image: '/static/images/nail-2.jpg',
    wantCount: 1180,
    commentCount: 64
  },
  {
    id: 'prod-3',
    name: '山茶花之恋 · 浮雕蕾丝轻婚甲',
    subtitle: '立体微雕白山茶 + 施家微锆钻，拍照出片率 100%',
    price: 168,
    originalPrice: 238,
    sales: '1.5k 人已入手',
    rating: 5.0,
    category: 'wedding',
    categoryLabel: '浮雕婚甲',
    tag: '出片王炸',
    shape: '芭蕾甲',
    lengthLabel: '修长T型 (18mm)',
    duration: '婚礼/旅拍/生日宴高定',
    swatchColors: ['#FFF9F5', '#E8DCD1', '#C8B29E'],
    image: '/static/images/nail-3.jpg',
    wantCount: 965,
    commentCount: 53
  },
  {
    id: 'prod-4',
    name: '薄荷星轨 · 液态银Y2K千禧蝴蝶',
    subtitle: '镜面铬银立体金属线条 + 冰透薄荷绿，甜酷辣妹必入',
    price: 148,
    originalPrice: 218,
    sales: '1.2k 人已入手',
    rating: 4.8,
    category: 'y2k',
    categoryLabel: '千禧辣妹',
    tag: '设计师联名',
    shape: '水滴甲',
    lengthLabel: '中长款 (17mm)',
    duration: '音乐节/看展吸睛神器',
    swatchColors: ['#9CE6C8', '#D8DFE5', '#42B88E'],
    image: '/static/images/nail-4.jpg',
    wantCount: 830,
    commentCount: 47
  },
  {
    id: 'prod-5',
    name: '焦糖玛奇朵 · 琥珀玳瑁金箔法式',
    subtitle: '秋冬复古琥珀晕染 + 24K金箔碎钻，富家千金既视感',
    price: 138,
    originalPrice: 198,
    sales: '1.7k 人已入手',
    rating: 4.9,
    category: 'french',
    categoryLabel: '法式腮红',
    tag: '复古高定',
    shape: '中长椭圆',
    lengthLabel: '中款 (15mm)',
    duration: '四季百搭 · 越看越耐看',
    swatchColors: ['#D99B66', '#F5E4D3', '#8C522B'],
    image: '/static/images/nail-5.jpg',
    wantCount: 910,
    commentCount: 58
  },
  {
    id: 'prod-6',
    name: '雨后森林 · 抹茶酪酪微雕小花',
    subtitle: '低饱和豆乳抹茶跳色 + 手绘奶油立体小雏菊',
    price: 118,
    originalPrice: 168,
    sales: '2.1k 人已入手',
    rating: 4.9,
    category: 'cat-eye',
    categoryLabel: '晶石猫眼',
    tag: '森系治愈',
    shape: '短方圆',
    lengthLabel: '短款 (12.5mm)',
    duration: '春日野餐/校园出游首选',
    swatchColors: ['#88C46E', '#F7F5E8', '#528F3B'],
    image: '/static/images/nail-6.jpg',
    wantCount: 1340,
    commentCount: 79
  }
]

const INITIAL_HOT_TOPICS = [
  {
    rank: 1,
    title: '春日青提猫眼实测',
    views: '12.6w 浏览',
    thumb: INITIAL_PRODUCTS[0].image,
    linkedProductId: 'prod-1'
  },
  {
    rank: 2,
    title: '显白穿戴甲新品测评',
    views: '8.3w 浏览',
    thumb: INITIAL_PRODUCTS[1].image,
    linkedProductId: 'prod-2'
  },
  {
    rank: 3,
    title: '美甲自然光拍照机位',
    views: '6.9w 浏览',
    thumb: INITIAL_PRODUCTS[2].image,
    linkedProductId: 'prod-3'
  },
  {
    rank: 4,
    title: '拼单搭子集合帖',
    views: '5.2w 浏览',
    thumb: INITIAL_PRODUCTS[3].image,
    linkedProductId: 'prod-4'
  }
]

const INITIAL_POSTS = [
  {
    id: 'post-1',
    type: 'photo',
    title: '春天的青提猫眼也太好看了，推荐自然光拍摄机位',
    content: '在窗边自然光下拍的上手图，这种清透的草木青提绿完全不会显手黑！',
    topicTag: '#青提猫眼',
    category: 'daily',
    author: '风也温柔',
    avatar: '/static/images/avatar-1.jpg',
    time: '3小时前',
    likes: 126,
    commentCount: 32,
    linkedProductId: 'prod-1',
    linkedProductName: '青提冰萃 · 玻璃珠猫眼穿戴甲',
    linkedProductPrice: 128,
    linkedProductThumb: INITIAL_PRODUCTS[0].image,
    comments: [
      {
        id: 'c-101',
        author: '抹茶三分糖',
        avatar: '/static/images/avatar-2.jpg',
        roleTag: '黄一白 · M码',
        content: '我也特别想要这款青提冰萃！自然光下那个绿光太清透了，准备今晚下单 M 码杏仁甲！',
        time: '2小时前',
        location: '上海',
        likes: 28,
        liked: false,
        replies: [
          {
            id: 'r-101-1',
            author: '风也温柔',
            isAuthor: true,
            avatar: '/static/images/avatar-1.jpg',
            content: '黄一白闭眼冲！16mm 杏仁甲上手超级显手指细长～',
            time: '1小时前',
            location: '浙江'
          }
        ]
      },
      {
        id: 'c-102',
        author: '小鹿美甲控',
        avatar: '/static/images/avatar-3.jpg',
        roleTag: '已入同款',
        content: '已经收到货了，赠的果冻胶贴上很牢固，阳光下玻璃珠猫眼追光绝美，在公司被三个同事要链接！',
        time: '1小时前',
        location: '江苏',
        likes: 19,
        liked: true,
        replies: []
      },
      {
        id: 'c-103',
        author: '白桃乌龙茶',
        avatar: '/static/images/avatar-4.jpg',
        roleTag: '宽甲床 · S码',
        content: '请问这款食指的水滴凝露立体感强吗？日常敲键盘会不会勾头发呀？',
        time: '42分钟前',
        location: '广东',
        likes: 11,
        liked: false,
        replies: []
      }
    ]
  },
  {
    id: 'post-2',
    type: 'quote',
    title: '有没有一起拼单这款极光美甲的姐妹？周六下午，有空一起呀～',
    content: '特别想要这款月光海盐短方圆，找个同频姐妹一起凑单评论选尺码～',
    topicTag: '# 找搭子',
    category: 'match',
    author: '芝士奶盖',
    avatar: '/static/images/avatar-4.jpg',
    time: '5小时前',
    likes: 86,
    commentCount: 42,
    linkedProductId: 'prod-2',
    linkedProductName: '月光海盐 · 极光腮红冰透法式',
    linkedProductPrice: 108,
    linkedProductThumb: INITIAL_PRODUCTS[1].image,
    comments: [
      {
        id: 'c-201',
        author: '橘子汽水',
        avatar: '/static/images/avatar-2.jpg',
        roleTag: '求拼单搭子',
        content: '算我一个！我正好想要这款月光海盐的 S 码，短方圆日常通勤太温柔了！',
        time: '4小时前',
        location: '上海',
        likes: 15,
        liked: false,
        replies: []
      }
    ]
  },
  {
    id: 'post-3',
    type: 'photo',
    title: '山茶花立体雕花真的是手残党能贴好的吗请问',
    content: '一眼相中【山茶花之恋】的立体雕花，想听听买过的姐妹评论建议选什么尺码？',
    topicTag: '#选款问答',
    category: 'qa',
    author: '甜酷小梨',
    avatar: '/static/images/avatar-3.jpg',
    time: '6小时前',
    likes: 94,
    commentCount: 28,
    linkedProductId: 'prod-3',
    linkedProductName: '山茶花之恋 · 浮雕蕾丝轻婚甲',
    linkedProductPrice: 168,
    linkedProductThumb: INITIAL_PRODUCTS[2].image,
    comments: [
      {
        id: 'c-301',
        author: 'LUMI美甲师',
        avatar: '/static/images/avatar-1.jpg',
        roleTag: '官方主理人',
        content: '扇形甲床推荐选芭蕾甲或杏仁甲，前端收窄的设计在视觉上非常显手指细长～',
        time: '5小时前',
        location: '上海',
        likes: 34,
        liked: true,
        replies: []
      }
    ]
  },
  {
    id: 'post-4',
    type: 'photo',
    title: '用AI生成的薄荷星轨参考图，居然在商城找到了同款！',
    content: '输入了冰透薄荷绿+液态银生成的预览图，已经下单坐等收货啦！',
    topicTag: '#AI晒单',
    category: 'review',
    author: '星河漫游者',
    avatar: '/static/images/avatar-2.jpg',
    time: '昨天',
    likes: 152,
    commentCount: 39,
    linkedProductId: 'prod-4',
    linkedProductName: '薄荷星轨 · 液态银Y2K千禧蝴蝶',
    linkedProductPrice: 148,
    linkedProductThumb: INITIAL_PRODUCTS[3].image,
    comments: []
  }
]

export const nailStore = {
  userProfile: {
    nickname: '小甲',
    avatar: '/static/images/avatar-1.jpg',
    gender: '女',
    nailSize: 'M码 (16/12/13/12/9mm)',
    preferredShape: '杏仁甲',
    skinTone: '冷一白',
    phone: '138****6688',
    address: '上海市徐汇区淮海中路 999 号环贸 iAPM',
    bio: '收集每一副在阳光下发光的玻璃珠猫眼 ✨'
  },
  products: INITIAL_PRODUCTS,
  hotTopics: INITIAL_HOT_TOPICS,
  posts: INITIAL_POSTS,
  wishlistIds: ['prod-1', 'prod-2'],
  searchQuery: '',
  forumFilterProductId: '',
  currentDetailProductId: 'prod-1',
  cart: [
    {
      productId: 'prod-1',
      name: '青提冰萃 · 玻璃珠猫眼',
      spec: 'M码 · 杏仁甲 (10片装)',
      price: 128.0,
      qty: 1,
      checked: true,
      image: INITIAL_PRODUCTS[0].image
    },
    {
      productId: 'prod-2',
      name: '月光海盐 · 极光腮红甲',
      spec: 'S码 · 短方圆 (10片装)',
      price: 108.0,
      qty: 1,
      checked: true,
      image: INITIAL_PRODUCTS[1].image
    }
  ],
  aiArtworks: [
    {
      id: 'ai-init-1',
      prompt: '清透青提冰萃绿 + 瓷白高密玻璃珠猫眼',
      resultImage: INITIAL_PRODUCTS[0].image
    }
  ],
  getCartCount() {
    return this.cart.reduce((sum, item) => sum + item.qty, 0)
  },
  addToCart(product, qty = 1) {
    const existing = this.cart.find((c) => c.productId === product.id)
    if (existing) {
      existing.qty += qty
    } else {
      this.cart.push({
        productId: product.id,
        name: product.name.split(' · ')[0] || product.name,
        spec: `M码 · ${product.shape} (10片装)`,
        price: product.price,
        qty,
        checked: true,
        image: product.image
      })
    }
  }
}
