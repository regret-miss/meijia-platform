function svgUri(svg) {
  return `data:image/svg+xml;utf8,${encodeURIComponent(svg)}`
}

export const UI_SVGS = {
  // 1. 顶部白色铃铛
  bellWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="white">
    <path d="M12 22c1.1 0 2-.9 2-2h-4a2 2 0 0 0 2 2zm6-6v-5c0-3.07-1.64-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5s-1.5.67-1.5 1.5v.68C7.63 5.36 6 7.92 6 11v5l-2 2v1h16v-1l-2-2z"/>
  </svg>`),

  // 2. 顶部白色定位水滴
  pinWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="white">
    <path d="M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5a2.5 2.5 0 0 1 0-5 2.5 2.5 0 0 1 0 5z"/>
  </svg>`),

  // 3. 搜索框放大镜
  searchGray: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#B0B8BF" stroke-width="2.2" stroke-linecap="round">
    <circle cx="11" cy="11" r="7"/>
    <line x1="20" y1="20" x2="16.2" y2="16.2"/>
  </svg>`),

  // 4. 搜索框右侧四宫格图标 (3方+1圆)
  gridFour: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1E2328" stroke-width="2" stroke-linejoin="round">
    <rect x="4" y="4" width="6.5" height="6.5" rx="1.5"/>
    <rect x="13.5" y="4" width="6.5" height="6.5" rx="1.5"/>
    <rect x="4" y="13.5" width="6.5" height="6.5" rx="1.5"/>
    <circle cx="16.8" cy="16.8" r="3.3"/>
  </svg>`),

  // 5. 五宫格图标 1：课表/款式表 (圆角日历 + 顶部两个环 + 绿色底线)
  icon1Calendar: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <rect x="5" y="7" width="22" height="20" rx="5" stroke="#1E2328" stroke-width="2.2"/>
    <path d="M11 4.5v4.5M21 4.5v4.5" stroke="#1E2328" stroke-width="2.2" stroke-linecap="round"/>
    <line x1="5.5" y1="13" x2="26.5" y2="13" stroke="#1E2328" stroke-width="2"/>
    <line x1="11" y1="18" x2="21" y2="18" stroke="#1E2328" stroke-width="2.2" stroke-linecap="round"/>
    <line x1="12" y1="22.5" x2="20" y2="22.5" stroke="#7ACC4D" stroke-width="2.4" stroke-linecap="round"/>
  </svg>`),

  // 6. 五宫格图标 2：美甲墙 (圆形对话气泡 + 三点 + 内部浅灰弧线)
  icon2Wall: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <path d="M16 5C9.925 5 5 9.477 5 15c0 2.38.916 4.566 2.444 6.283L6.2 26l4.945-1.57A11.79 11.79 0 0 0 16 25c6.075 0 11-4.477 11-10S22.075 5 16 5z" stroke="#1E2328" stroke-width="2.2" stroke-linejoin="round"/>
    <path d="M9.5 11.5C11 9.5 13.3 8.5 16 8.5" stroke="#D5DCE2" stroke-width="1.8" stroke-linecap="round"/>
    <circle cx="11.5" cy="15.5" r="1.4" fill="#1E2328"/>
    <circle cx="16" cy="15.5" r="1.4" fill="#1E2328"/>
    <circle cx="20.5" cy="15.5" r="1.4" fill="#1E2328"/>
  </svg>`),

  // 7. 五宫格图标 3：穿戴甲/闲置立体包装盒 (3D 黑色线条立方体 + 胶带折口)
  icon3Box: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <path d="M16 4.5L5.5 10v12L16 27.5 26.5 22V10L16 4.5z" stroke="#1E2328" stroke-width="2.2" stroke-linejoin="round"/>
    <path d="M5.5 10L16 15.5 26.5 10" stroke="#1E2328" stroke-width="2.2" stroke-linejoin="round"/>
    <line x1="16" y1="15.5" x2="16" y2="27.5" stroke="#1E2328" stroke-width="2.2"/>
    <path d="M10.8 7.2L21.2 12.8v3.6" stroke="#1E2328" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>
  </svg>`),

  // 8. 五宫格图标 4：活动小黄旗 (倾斜黑旗杆 + 飘动黄旗面)
  icon4Flag: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <path d="M10.5 6.5C14 5 17.5 8 21 6.8c2-.7 3.5-1 4.5-.5l-2.2 10.5c-1-.5-2.5-.2-4.5.5-3.5 1.2-7-1.8-10.5-.3L10.5 6.5z" fill="#FAD346"/>
    <line x1="10.8" y1="5" x2="7.5" y2="26.5" stroke="#1E2328" stroke-width="2.4" stroke-linecap="round"/>
  </svg>`),

  // 9. 五宫格图标 5：AI生成/放大镜 (浅蓝填充镜面 + 白色高光弧 + 黑边手柄)
  icon5Lens: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <circle cx="14.5" cy="14.5" r="8.5" fill="#9BC8FA" stroke="#1E2328" stroke-width="2.2"/>
    <path d="M10.5 11.5A5 5 0 0 1 15 9" stroke="white" stroke-width="2" stroke-linecap="round"/>
    <line x1="20.8" y1="20.8" x2="26.2" y2="26.2" stroke="#1E2328" stroke-width="2.5" stroke-linecap="round"/>
  </svg>`),

  // 10. 美甲墙右上角：手绘回旋虚线 + 折纸飞机 (1:1 图一)
  paperPlaneDoodle: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 42" fill="none">
    <path d="M4 34 C18 36, 30 26, 26 19 C22 13, 12 20, 18 27 C24 34, 44 26, 62 18" stroke="#6E7780" stroke-width="1.3" stroke-dasharray="2.5 2.5" stroke-linecap="round"/>
    <path d="M62 13 L112 7 L80 31 L74 20 L62 13 Z" fill="white" stroke="#22272A" stroke-width="1.5" stroke-linejoin="round"/>
    <path d="M74 20 L112 7" stroke="#22272A" stroke-width="1.3"/>
    <path d="M74 20 L77 29 L83 24" stroke="#22272A" stroke-width="1.3" stroke-linejoin="round"/>
  </svg>`),

  // 11. 活动左卡：完整插画 (浅蓝云朵底 + 立体日历 28 + 绿色弯箭头 + Nice! + 白色立体展馆建筑 + 绿树)
  campusActivityArt: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 160" fill="none">
    <!-- 浅蓝云朵波浪背板 -->
    <path d="M35 160 C35 118, 65 95, 92 98 C105 62, 148 52, 178 72 C202 58, 228 72, 240 95 L240 160 Z" fill="#D4EAFF"/>
    <path d="M55 160 C65 125, 95 108, 125 112 C145 80, 185 75, 240 105 L240 160 Z" fill="#E3F2FF" opacity="0.7"/>
    <!-- 绿色上扬弯箭头 -->
    <path d="M68 100 Q88 76 112 78" stroke="#53B663" stroke-width="2.4" stroke-linecap="round" fill="none"/>
    <path d="M105 72 L114 78 L106 84" stroke="#53B663" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none"/>
    <!-- 手写 Nice! -->
    <text x="144" y="64" transform="rotate(-18 144 64)" font-family="Georgia, serif" font-style="italic" font-weight="bold" font-size="22" fill="#1F4E78">Nice!</text>
    <!-- 建筑透视立柱与屋顶 -->
    <g transform="translate(125, 58)">
      <polygon points="0,42 82,2 115,24 30,68" fill="#DCE6F0"/>
      <polygon points="0,42 82,2 82,12 0,52" fill="#F5F8FA"/>
      <rect x="14" y="48" width="12" height="55" transform="skewY(-22)" fill="#FFFFFF"/>
      <rect x="26" y="42" width="6" height="55" transform="skewY(-22)" fill="#CBD6E2"/>
      <rect x="44" y="33" width="12" height="55" transform="skewY(-22)" fill="#FFFFFF"/>
      <rect x="56" y="27" width="6" height="55" transform="skewY(-22)" fill="#CBD6E2"/>
      <rect x="74" y="18" width="12" height="55" transform="skewY(-22)" fill="#FFFFFF"/>
      <!-- 右下角绿植树冠 -->
      <circle cx="95" cy="86" r="18" fill="#68B836"/>
      <circle cx="110" cy="80" r="20" fill="#82CC4B"/>
      <circle cx="82" cy="96" r="14" fill="#549F27"/>
    </g>
    <!-- 左下倾斜立体日历 28 -->
    <g transform="translate(36, 98) rotate(-12)">
      <rect x="0" y="4" width="62" height="58" rx="12" fill="#B8D8FA"/>
      <rect x="0" y="0" width="62" height="56" rx="12" fill="#FFFFFF"/>
      <path d="M0 12 a12 12 0 0 1 12 -12 h38 a12 12 0 0 1 12 12 v6 h-62 z" fill="#9DC8F8"/>
      <circle cx="16" cy="7" r="3" fill="#FFFFFF"/>
      <circle cx="46" cy="7" r="3" fill="#FFFFFF"/>
      <text x="31" y="44" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="900" font-size="25" fill="#1E2328">28</text>
    </g>
  </svg>`),

  // 12. 活动左卡左下角小日历图标
  miniCalBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none">
    <rect x="4" y="6" width="20" height="18" rx="4" stroke="#1E2328" stroke-width="2.2"/>
    <path d="M9 3.5v4M19 3.5v4" stroke="#1E2328" stroke-width="2.2" stroke-linecap="round"/>
    <line x1="9" y1="13" x2="19" y2="13" stroke="#1E2328" stroke-width="2" stroke-linecap="round"/>
    <line x1="9" y1="17.5" x2="15" y2="17.5" stroke="#1E2328" stroke-width="2" stroke-linecap="round"/>
  </svg>`),

  // 13. 右卡「社团/AI灵感库」右下角完整插画 (3D 蓝色伙伴小人 + 绿色植物叶子 + 名片卡 + 三枚圆形徽章)
  clubOrgArt: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 160" fill="none">
    <!-- 右下柔和浅绿浅蓝底弧 -->
    <path d="M115 160 C115 110, 150 75, 200 72 C218 70, 232 78, 240 88 L240 160 Z" fill="#E2F4E8"/>
    <!-- 装饰绿叶 -->
    <path d="M135 95 C125 82, 130 68, 142 78 C148 84, 142 95, 135 95 Z" fill="#7CD45C"/>
    <path d="M222 142 C232 132, 238 140, 230 152 Z" fill="#64C448"/>
    <!-- 3D 蓝色玻璃质感双人像 -->
    <g transform="translate(152, 68)">
      <!-- 后排浅蓝伙伴 -->
      <circle cx="20" cy="22" r="11" fill="#8CC2FF"/>
      <path d="M4 52 C4 39, 12 34, 20 34 C28 34, 36 39, 36 52 Z" fill="#A6D1FF"/>
      <circle cx="58" cy="20" r="10" fill="#8CC2FF"/>
      <path d="M44 50 C44 38, 50 33, 58 33 C66 33, 72 38, 72 50 Z" fill="#A6D1FF"/>
      <!-- 前排主蓝伙伴 -->
      <circle cx="40" cy="27" r="13" fill="#4B96FF"/>
      <path d="M19 64 C19 48, 28 42, 40 42 C52 42, 61 48, 61 64 Z" fill="#3B82F6"/>
    </g>
    <!-- 前景倾斜名片小卡片 -->
    <g transform="translate(128, 118) rotate(10)">
      <rect x="0" y="0" width="54" height="34" rx="8" fill="#FFFFFF" stroke="#D0E8FF" stroke-width="1.5"/>
      <circle cx="15" cy="17" r="7" fill="#7CC0FF"/>
      <line x1="27" y1="13" x2="44" y2="13" stroke="#9AC9F8" stroke-width="3" stroke-linecap="round"/>
      <line x1="27" y1="21" x2="39" y2="21" stroke="#C5E0FC" stroke-width="3" stroke-linecap="round"/>
    </g>
    <!-- 左侧三枚圆形彩色兴趣徽章 (黄底粉花 / 紫底调色盘 / 蓝底吉他美甲笔) -->
    <g transform="translate(16, 108)">
      <circle cx="20" cy="20" r="18" fill="#FFF0B8"/>
      <circle cx="20" cy="20" r="7" fill="#FF85A2"/>
      <circle cx="20" cy="20" r="2.5" fill="#FFE066"/>

      <circle cx="48" cy="20" r="18" fill="#E8E4FF" stroke="#FFFFFF" stroke-width="2"/>
      <path d="M41 22 C41 16, 47 13, 53 16 C56 18, 55 24, 50 25 C47 26, 41 25, 41 22 Z" fill="#8B78E6"/>
      <circle cx="46" cy="18" r="1.8" fill="#FFD43B"/>
      <circle cx="51" cy="19" r="1.8" fill="#FF6B6B"/>

      <circle cx="76" cy="20" r="18" fill="#D2F2FA" stroke="#FFFFFF" stroke-width="2"/>
      <line x1="70" y1="26" x2="82" y2="14" stroke="#B45309" stroke-width="3" stroke-linecap="round"/>
      <circle cx="73" cy="23" r="4.5" fill="#D97706"/>
    </g>
  </svg>`),

  // 14. 今日校园小卡 2：3D 蓝色半透明博士帽/灵感帽 (1:1 图一中间小卡图标)
  gradCap3D: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64" fill="none">
    <ellipse cx="32" cy="48" rx="18" ry="6" fill="#D6ECFF"/>
    <path d="M18 32 v11 c0 4 6.3 7 14 7 s14-3 14-7 V32" fill="#70B8FF"/>
    <polygon points="32,14 6,26 32,38 58,26" fill="#3B96FF"/>
    <polygon points="32,16 10,26 32,36 54,26" fill="#63B0FF"/>
    <path d="M50 29 v13" stroke="#38BDF8" stroke-width="2.5" stroke-linecap="round"/>
    <circle cx="50" cy="43" r="2.5" fill="#0284C7"/>
  </svg>`),

  // 15. 今日校园小卡 3：3D 蓝色快递盒 + 右下角浅蓝对勾圆章 (1:1 图一右侧小卡图标)
  parcelBox3D: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 64 64" fill="none">
    <polygon points="32,10 10,21 32,32 54,21" fill="#6EB4FF"/>
    <polygon points="10,21 10,45 32,56 32,32" fill="#3B82F6"/>
    <polygon points="54,21 54,45 32,56 32,32" fill="#2563EB"/>
    <polygon points="21,15.5 43,26.5 43,34 37,37 37,29.5 15,18.5" fill="#BAE0FF" opacity="0.85"/>
    <circle cx="48" cy="46" r="10" fill="#93C5FD"/>
    <path d="M44 46 l3 3 l5.5 -5.5" stroke="#FFFFFF" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/>
  </svg>`),

  // 16. 扇形拍立得照片 1：清透青提猫眼上手实拍照片
  fanPhoto1: '/static/images/nail-1.jpg',

  // 17. 扇形拍立得照片 2：樱花粉极光腮红美甲实拍照片
  fanPhoto2: '/static/images/nail-2.jpg',

  // 18. 扇形拍立得照片 3：山茶花轻奢美甲实拍照片
  fanPhoto3: '/static/images/nail-3.jpg',

  // 19. 顶部 Banner 背景图：复古灰石墙 + 铁艺栏杆 + 树影质感 (1:1 图一顶部石墙色调)
  stoneWallHero: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 750 460">
    <defs>
      <linearGradient id="wallGrad" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0%" stop-color="#8A928E"/>
        <stop offset="45%" stop-color="#6B706B"/>
        <stop offset="82%" stop-color="#9EA39E"/>
        <stop offset="100%" stop-color="#F5F6F8"/>
      </linearGradient>
    </defs>
    <rect width="750" height="460" fill="url(#wallGrad)"/>
    <!-- 顶部浅青绿栏杆纹理 -->
    <rect x="0" y="0" width="750" height="72" fill="#A8B5AE" opacity="0.55"/>
    <g stroke="#CBD5D0" stroke-width="3" opacity="0.65">
      <line x1="60" y1="0" x2="60" y2="70"/>
      <line x1="120" y1="0" x2="120" y2="70"/>
      <line x1="180" y1="0" x2="180" y2="70"/>
      <line x1="240" y1="0" x2="240" y2="70"/>
      <line x1="300" y1="0" x2="300" y2="70"/>
      <line x1="360" y1="0" x2="360" y2="70"/>
      <line x1="420" y1="0" x2="420" y2="70"/>
      <line x1="480" y1="0" x2="480" y2="70"/>
      <line x1="540" y1="0" x2="540" y2="70"/>
      <line x1="600" y1="0" x2="600" y2="70"/>
      <line x1="660" y1="0" x2="660" y2="70"/>
    </g>
    <!-- 复古岩石墙纹理块 -->
    <g fill="#575C57" opacity="0.35">
      <polygon points="40,110 130,105 140,165 50,170"/>
      <polygon points="155,100 260,112 245,175 150,168"/>
      <polygon points="280,108 390,98 400,168 275,172"/>
      <polygon points="415,102 530,110 520,175 410,166"/>
      <polygon points="550,108 680,100 670,170 545,172"/>
      <polygon points="80,185 210,180 220,255 75,250"/>
      <polygon points="240,182 360,188 350,260 230,252"/>
      <polygon points="380,180 510,185 500,258 375,250"/>
      <polygon points="530,185 660,178 650,255 525,248"/>
    </g>
    <!-- 三位青春白衬衫女生背影剪影氛围 -->
    <g transform="translate(185, 135)">
      <circle cx="55" cy="40" r="24" fill="#232020"/>
      <path d="M22 155 L35 68 L75 68 L88 155 Z" fill="#F7F9F8"/>
      <path d="M35 42 Q25 85 32 115" stroke="#232020" stroke-width="18" stroke-linecap="round"/>
    </g>
    <g transform="translate(335, 148)">
      <circle cx="50" cy="38" r="23" fill="#232020"/>
      <path d="M18 150 L30 65 L70 65 L82 150 Z" fill="#F7F9F8"/>
    </g>
    <g transform="translate(475, 132)">
      <circle cx="48" cy="38" r="23" fill="#232020"/>
      <path d="M20 155 L32 66 L68 66 L80 155 Z" fill="#F7F9F8"/>
    </g>
  </svg>`),

  // =========================================================================
  // 图一（校园墙 / 美甲墙论坛页）全套 1:1 精细矢量与实景素材
  // =========================================================================

  // 20. 顶部左侧返回箭头 '<'
  chevronLeftBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1E2328" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">
    <polyline points="15 19 8 12 15 5"/>
  </svg>`),

  // 深色星空头部用：白色返回箭头
  chevronLeftWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FFFFFF" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round">
    <polyline points="15 19 8 12 15 5"/>
  </svg>`),

  // 深色星空头部用：白色描边铃铛(带橙色未读点)
  bellOutlineDotWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none">
    <path d="M14 24a2.2 2.2 0 0 0 2.2-2h-4.4A2.2 2.2 0 0 0 14 24zm6.5-6v-5c0-3.3-1.8-6-4.8-6.7V5.5a1.7 1.7 0 1 0-3.4 0v.8C9.3 7 7.5 9.7 7.5 13v5L5.5 20v1h17v-1l-2-2z" stroke="#FFFFFF" stroke-width="2" stroke-linejoin="round"/>
    <circle cx="20.5" cy="7.5" r="3.5" fill="#F07B3F"/>
  </svg>`),

  // 21. 标题右上角三道绿色放射小光芒线
  titleGreenSparks: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 24" fill="none" stroke="#5ED164" stroke-width="2.8" stroke-linecap="round">
    <line x1="4" y1="15" x2="8" y2="3"/>
    <line x1="11" y1="17" x2="19" y2="8"/>
    <line x1="15" y1="21" x2="25" y2="17"/>
  </svg>`),

  // 22. 发布按钮内的线性纸飞机图标
  publishPaperPlane: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1E2328" stroke-width="1.9" stroke-linejoin="round" stroke-linecap="round">
    <polygon points="21 3 14.5 21 10.5 13.5 3 9.5 21 3"/>
    <line x1="21" y1="3" x2="10.5" y2="13.5"/>
  </svg>`),

  // 23. 热门话题的红色双焰火苗图标 (1:1 原图带右侧小火舌)
  flameRed: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none">
    <path d="M15.2 2.5C15.2 2.5 8 8.2 8 15.2c0 4.8 3.6 8.8 8.2 8.8 4.6 0 7.8-3.8 7.8-8.2 0-3.2-1.8-6.2-3.5-7.6 0 0 .4 2.6-1.4 3.8-.8-3.5-3.9-9.5-3.9-9.5z" fill="#FF3B30"/>
    <path d="M13 15.5c0 2.5 1.6 4.5 3.6 4.5s3.4-1.8 3.4-4c0-1.8-1.2-3.6-2.4-4.6-.4 1.8-1.6 2.5-2.2 2.5-.6 0-2.4-.6-2.4 1.6z" fill="#FF7A45"/>
  </svg>`),

  // 24. 热议胶囊内的纯白火苗图标
  flameWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="white">
    <path d="M13.5 2C13.5 2 7 7.2 7 13.5c0 4.2 3.1 7.5 7 7.5s6.8-3.2 6.8-7c0-2.8-1.5-5.3-3-6.5 0 0 .3 2.2-1.2 3.2-.7-3-3.1-8.7-3.1-8.7z"/>
  </svg>`),

  // 25. 图片数量角标内的白色小相框图标
  galleryIconWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="white" stroke-width="1.6" stroke-linejoin="round">
    <rect x="2.5" y="3.5" width="15" height="13" rx="2.5"/>
    <circle cx="7" cy="8" r="1.3" fill="white"/>
    <path d="M3.5 14.5l4.2-4 3.3 3 3-2.5 3.5 3.5"/>
  </svg>`),

  // 26. 右上卡片：翠绿色立体回形针 (1:1 图一右上角斜插回形针)
  greenPaperclip: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 44 44" fill="none">
    <g transform="rotate(32 22 22)">
      <path d="M16 14v15a6 6 0 0 0 12 0V11a4 4 0 0 0-8 0v16a2 2 0 0 0 4 0V14" stroke="#53C351" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>
    </g>
  </svg>`),

  // 27. 右上卡片：翠绿色双引号 “
  greenQuoteMark: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 24" fill="#7BD572">
    <path d="M9.5 4C5.8 6.5 3.5 10.2 3.5 14.5c0 3 2 5 4.5 5 2.4 0 4.2-1.7 4.2-4 0-2.2-1.6-3.8-3.6-3.8-.5 0-1 .1-1.3.2.5-2.4 2.2-4.6 4.5-6.2L9.5 4zm13 0c-3.7 2.5-6 6.2-6 10.5 0 3 2 5 4.5 5 2.4 0 4.2-1.7 4.2-4 0-2.2-1.6-3.8-3.6-3.8-.5 0-1 .1-1.3.2.5-2.4 2.2-4.6 4.5-6.2L22.5 4z"/>
  </svg>`),

  // 28. 右上卡片：绿色微弯弧线 + 右侧翠绿笑脸圆章 (1:1 图一含可爱的弯眉眼与酒窝微笑)
  quoteArcAndSmiley: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 68" fill="none">
    <!-- 左侧翠绿微弯手绘弧线 -->
    <path d="M6 42 Q76 35 146 42" stroke="#7AD66C" stroke-width="3.2" stroke-linecap="round"/>
    <!-- 右侧翠绿圆脸图标 -->
    <g transform="translate(232, 6)">
      <circle cx="28" cy="28" r="25" fill="#F2FBF2" stroke="#5BC658" stroke-width="2.6"/>
      <!-- 眉毛与圆眼睛 -->
      <path d="M16 20 Q20 17 23 20" stroke="#5BC658" stroke-width="2.2" stroke-linecap="round"/>
      <path d="M33 20 Q36 17 40 20" stroke="#5BC658" stroke-width="2.2" stroke-linecap="round"/>
      <circle cx="20" cy="25" r="2.3" fill="#5BC658"/>
      <circle cx="36" cy="25" r="2.3" fill="#5BC658"/>
      <!-- 微笑嘴角与小腮红括弧 -->
      <path d="M21 33 Q28 39 35 33" stroke="#5BC658" stroke-width="2.4" stroke-linecap="round"/>
      <path d="M15 30 Q13 33 16 35" stroke="#5BC658" stroke-width="2" stroke-linecap="round"/>
      <path d="M41 30 Q43 33 40 35" stroke="#5BC658" stroke-width="2" stroke-linecap="round"/>
    </g>
  </svg>`),

  // 29. 卡片底部点赞空心桃心 SVG
  heartGray: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9AA3AB" stroke-width="1.9" stroke-linejoin="round">
    <path d="M12 20.5s-7.5-4.6-9.3-9C1.3 8 3.6 4.5 7.2 4.5c2.1 0 3.7 1.1 4.8 2.6 1.1-1.5 2.7-2.6 4.8-2.6 3.6 0 5.9 3.5 4.5 7-1.8 4.4-9.3 9-9.3 9z"/>
  </svg>`),

  // 30. 卡片底部评论气泡(带两点) SVG
  commentBubbleGray: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9AA3AB" stroke-width="1.9" stroke-linejoin="round">
    <path d="M20 11.5a8.5 8.5 0 0 1-12.5 7.4L3 20l1.3-4.1A8.5 8.5 0 1 1 20 11.5z"/>
    <circle cx="9.5" cy="11.5" r="1" fill="#9AA3AB"/>
    <circle cx="14.5" cy="11.5" r="1" fill="#9AA3AB"/>
  </svg>`),

  // 31. 专题叠卡主图：高清真实美甲实拍
  debateCampusPhoto: '/static/images/story-community.jpg',

  // 32. 瀑布流左列卡 1 上图：高清自然光美甲实拍
  collageTopPhoto: '/static/images/nail-1.jpg',

  // 33. 瀑布流左列卡 1 下图：高清极光腮红美甲实拍
  collageBottomPhoto: '/static/images/nail-2.jpg',

  // 34. 瀑布流左列卡 2：高清山茶花婚甲实拍
  catMathPhoto: '/static/images/story-heritage.jpg',

  // 35. 瀑布流右列卡 2：高清琥珀法式美甲实拍
  warmHallPhoto: '/static/images/story-ai.jpg',

  // 36. 热门话题 1-4 小缩略图 (全部使用高清真实美甲摄影图)
  topicThumb1: '/static/images/nail-1.jpg',
  topicThumb2: '/static/images/nail-2.jpg',
  topicThumb3: '/static/images/nail-3.jpg',
  topicThumb4: '/static/images/nail-4.jpg',

  // =========================================================================
  // 商品展示 (01) / 商品详情 (02) / 购物车 (03) 全套图一风格矢量素材
  // =========================================================================

  // 37. 绿色实心定位水滴图标 (商品页顶部 & 详情页 & 购物车)
  pinGreen: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#1F5C3A">
    <path d="M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5a2.5 2.5 0 0 1 0-5 2.5 2.5 0 0 1 0 5z"/>
  </svg>`),

  // 38. 线性定位水滴图标 (详情页 & 购物车配送栏)
  pinOutlineGreen: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#235E3C" stroke-width="2">
    <path d="M12 21s-6-5.2-6-11a6 6 0 1 1 12 0c0 5.8-6 11-6 11z"/>
    <circle cx="12" cy="10" r="2.2"/>
  </svg>`),

  // 39. 线性配送小货车图标 (详情页 & 购物车配送栏)
  truckGreen: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#235E3C" stroke-width="1.9" stroke-linejoin="round" stroke-linecap="round">
    <rect x="2" y="6" width="13" height="10" rx="1.5"/>
    <path d="M15 9h4l3 3.5V16h-7V9z"/>
    <circle cx="6.5" cy="17.5" r="2"/>
    <circle cx="18" cy="17.5" r="2"/>
  </svg>`),

  // 40. 商品页右上角黑色线性铃铛 + 橙色提醒点
  bellOutlineDot: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none">
    <path d="M14 24a2.2 2.2 0 0 0 2.2-2h-4.4A2.2 2.2 0 0 0 14 24zm6.5-6v-5c0-3.3-1.8-6-4.8-6.7V5.5a1.7 1.7 0 1 0-3.4 0v.8C9.3 7 7.5 9.7 7.5 13v5L5.5 20v1h17v-1l-2-2z" stroke="#1E2328" stroke-width="2" stroke-linejoin="round"/>
    <circle cx="20.5" cy="7.5" r="3.5" fill="#F07B3F"/>
  </svg>`),

  // 41. 商品页主推绿色渐变 Banner 右侧高清美甲摄影图（浅色调清透美甲，与左侧浅绿背景柔和融合）
  shopHeroBanner: '/static/images/banner-shop.jpg',

  // 42. 商品页 5 个分类图标 (统一为图二首页同款「2.2px粗黑描边 + 局部高亮撞色」极简图标风格)
  // 42-1. 晶石猫眼 (圆角黑边甲片 + 浅绿猫眼光带 + 顶部星芒)
  catIcon1: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <rect x="8.5" y="4.5" width="15" height="23" rx="7.5" stroke="#1E2328" stroke-width="2.2"/>
    <path d="M12.5 22.5L19.5 9.5" stroke="#7ACC4D" stroke-width="3.2" stroke-linecap="round"/>
    <path d="M16 9l1 2.2 2.2 1-2.2 1-1 2.2-1-2.2-2.2-1 2.2-1 1-2.2z" fill="#1E2328"/>
  </svg>`),
  // 42-2. 冰透极光 (黑边晶钻切面 + 内部浅蓝高光面)
  catIcon2: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <polygon points="16,4.5 26.5,12 16,27.5 5.5,12" fill="#DCEEFF" stroke="#1E2328" stroke-width="2.2" stroke-linejoin="round"/>
    <polyline points="5.5,12 16,14.5 26.5,12" stroke="#1E2328" stroke-width="2" stroke-linejoin="round"/>
    <line x1="16" y1="4.5" x2="16" y2="27.5" stroke="#1E2328" stroke-width="2"/>
  </svg>`),
  // 42-3. 轻奢婚甲 (黑边皇冠钻戒 + 顶部暖黄宝石点缀)
  catIcon3: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <polygon points="16,4.5 21,9 16,13.5 11,9" fill="#FAD346" stroke="#1E2328" stroke-width="2.1" stroke-linejoin="round"/>
    <circle cx="16" cy="20" r="7.5" stroke="#1E2328" stroke-width="2.2"/>
  </svg>`),
  // 42-4. 法式腮红 (黑边圆角甲片 + 法式微笑月牙线 + 腮红圆晕)
  catIcon4: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <circle cx="16" cy="17.5" r="4.5" fill="#FFD8E4"/>
    <rect x="8.5" y="4.5" width="15" height="23" rx="7.5" stroke="#1E2328" stroke-width="2.2"/>
    <path d="M9.2 11.5Q16 15.5 22.8 11.5" stroke="#1E2328" stroke-width="2.1" stroke-linecap="round"/>
  </svg>`),
  // 42-5. 千禧辣妹 (黑边蝴蝶双翼 + 局部浅蓝与翠绿点缀)
  catIcon5: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <path d="M16 14C11 7 5 8 5.5 14c.4 4.5 5.5 5 10.5 3z" fill="#9BC8FA" stroke="#1E2328" stroke-width="2.2" stroke-linejoin="round"/>
    <path d="M16 14c5-7 11-6 10.5 0-.4 4.5-5.5 5-10.5 3z" fill="#9BC8FA" stroke="#1E2328" stroke-width="2.2" stroke-linejoin="round"/>
    <path d="M16 17c-4.5 1.5-8 4.5-6.5 8 1.2 2.8 5 1 6.5-3.5 1.5 4.5 5.3 6.3 6.5 3.5 1.5-3.5-2-6.5-6.5-8z" stroke="#1E2328" stroke-width="2.2" stroke-linejoin="round"/>
    <line x1="16" y1="8.5" x2="16" y2="25.5" stroke="#1E2328" stroke-width="2.2" stroke-linecap="round"/>
  </svg>`),

  // 43. 详情页顶部三枚悬浮圆按钮图标：返回 / 分享 / 收藏心形
  detailShareIcon: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1E2328" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <path d="M4 12v7a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-7"/>
    <polyline points="16 6 12 2 8 6"/>
    <line x1="12" y1="2" x2="12" y2="15"/>
  </svg>`),
  detailHeartOutline: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1E2328" stroke-width="2" stroke-linejoin="round">
    <path d="M12 20.5s-7.5-4.6-9.3-9C1.3 8 3.6 4.5 7.2 4.5c2.1 0 3.7 1.1 4.8 2.6 1.1-1.5 2.7-2.6 4.8-2.6 3.6 0 5.9 3.5 4.5 7-1.8 4.4-9.3 9-9.3 9z"/>
  </svg>`),
  detailHeartFilled: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#E03131" stroke="#E03131" stroke-width="1.5">
    <path d="M12 20.5s-7.5-4.6-9.3-9C1.3 8 3.6 4.5 7.2 4.5c2.1 0 3.7 1.1 4.8 2.6 1.1-1.5 2.7-2.6 4.8-2.6 3.6 0 5.9 3.5 4.5 7-1.8 4.4-9.3 9-9.3 9z"/>
  </svg>`),

  // 44. 详情页 3 个浅绿保障标签小图标：手工纯制(叶片) / 植物环保胶(烧杯) / 独立工坊直发(定位)
  badgeLeafGreen: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#235E3C" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M16 4C9 4 4 8 4 15c7 0 11-5 12-11z"/>
    <path d="M4 15l6-6"/>
  </svg>`),
  badgeFlaskGreen: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#235E3C" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M8 3h4M9 3v4.5L4.5 15a1.5 1.5 0 0 0 1.3 2.2h8.4a1.5 1.5 0 0 0 1.3-2.2L11 7.5V3"/>
    <line x1="6.5" y1="12.5" x2="13.5" y2="12.5"/>
  </svg>`),

  // 黑底保障条用：白色描边版本
  badgeLeafWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M16 4C9 4 4 8 4 15c7 0 11-5 12-11z"/>
    <path d="M4 15l6-6"/>
  </svg>`),
  badgeFlaskWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M8 3h4M9 3v4.5L4.5 15a1.5 1.5 0 0 0 1.3 2.2h8.4a1.5 1.5 0 0 0 1.3-2.2L11 7.5V3"/>
    <line x1="6.5" y1="12.5" x2="13.5" y2="12.5"/>
  </svg>`),
  pinOutlineWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#FFFFFF" stroke-width="2">
    <path d="M12 21s-6-5.2-6-11a6 6 0 1 1 12 0c0 5.8-6 11-6 11z"/>
    <circle cx="12" cy="10" r="2.2"/>
  </svg>`),

  // 45. 白色购物车图标 (详情页底部绿色大按钮 & 悬浮购物车角标)
  cartWhite: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="white" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <circle cx="9" cy="20" r="1.6"/>
    <circle cx="18" cy="20" r="1.6"/>
    <path d="M2.5 4h3l2.2 11.2a1.8 1.8 0 0 0 1.8 1.4h8.8a1.8 1.8 0 0 0 1.7-1.3L21.5 7H6.2"/>
  </svg>`),

  // 46. 购物车右上角清空垃圾桶图标
  trashOutline: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1E2328" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
    <polyline points="3 6 5 6 21 6"/>
    <path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6m3 0V4a1.5 1.5 0 0 1 1.5-1.5h5A1.5 1.5 0 0 1 16 4v2"/>
    <line x1="10" y1="11" x2="10" y2="17"/>
    <line x1="14" y1="11" x2="14" y2="17"/>
  </svg>`),

  // =========================================================================
  // 「我的」页面 1:1 复刻参考图全套矢量图标
  // =========================================================================

  // 47. 顶部搜索框左侧绿底小气泡圆标
  profileGreenLogo: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28">
    <circle cx="14" cy="14" r="13" fill="#23C972"/>
    <circle cx="14" cy="14" r="7" fill="#FFFFFF"/>
    <circle cx="12" cy="13.5" r="1.5" fill="#23C972"/>
    <circle cx="16.5" cy="13.5" r="1.5" fill="#23C972"/>
  </svg>`),

  // 48. 顶部右侧4图标之一：「免」圆圈图标
  topIconFree: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none">
    <circle cx="14" cy="14" r="10.5" stroke="#1E2328" stroke-width="1.8"/>
    <text x="14" y="18" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="800" font-size="12" fill="#1E2328">免</text>
  </svg>`),

  // 49. 顶部右侧4图标之二：签到日历打勾图标
  topIconCheckCal: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none" stroke="#1E2328" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <rect x="4.5" y="6" width="19" height="17.5" rx="4.5"/>
    <line x1="9.5" y1="3.5" x2="9.5" y2="7.5"/>
    <line x1="18.5" y1="3.5" x2="18.5" y2="7.5"/>
    <polyline points="10 15 13 18 18.5 12"/>
  </svg>`),

  // 50. 顶部右侧4图标之三：个性装扮 T恤+星光图标
  topIconShirt: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none" stroke="#1E2328" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <path d="M9 5.5L4 9.5l2.5 3.5 2.5-2v12h10V11l2.5 2L24 9.5l-5-4c-.8 1.8-2.5 2.8-5 2.8s-4.2-1-5-2.8z"/>
    <path d="M18.5 11.5l1-2 1 2 2 1-2 1-1 2-1-2-2-1 2-1z" fill="#1E2328" stroke="none"/>
  </svg>`),

  // 51. 顶部右侧4图标之四：三横线菜单 + 右上角数字 5
  topIconMenu5: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none">
    <line x1="4" y1="9" x2="19" y2="9" stroke="#1E2328" stroke-width="2" stroke-linecap="round"/>
    <line x1="4" y1="15" x2="23" y2="15" stroke="#1E2328" stroke-width="2" stroke-linecap="round"/>
    <line x1="4" y1="21" x2="23" y2="21" stroke="#1E2328" stroke-width="2" stroke-linecap="round"/>
    <text x="23" y="11" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="800" font-size="10" fill="#1E2328">5</text>
  </svg>`),

  // 52. 用户名右侧导出/状态小方框箭头图标
  userShareBox: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#B4BCC4" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round">
    <path d="M11 4H5.5A2.5 2.5 0 0 0 3 6.5v7A2.5 2.5 0 0 0 5.5 16H11"/>
    <polyline points="13 7 16.5 10 13 13"/>
    <line x1="8" y1="10" x2="16" y2="10"/>
  </svg>`),

  // 53. 整组徽章行或者单个高清徽章 SVG：
  // 53a. 左侧灰银钻石+胶囊「续费¥1 ›」一体式精致图标 (1:1 还原参考图左侧突出的银色大钻石与右侧斜角灰底胶囊)
  vipRenewBadgeSvg: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 134 36" fill="none">
    <!-- 右侧圆角深灰银胶囊 -->
    <rect x="14" y="5" width="118" height="26" rx="13" fill="#B5BAC0"/>
    <!-- 左侧大号立体六边形银钻底托 -->
    <polygon points="18,1 35,9 35,27 18,35 1,27 1,9" fill="#CED3D9" stroke="#FFFFFF" stroke-width="1.5"/>
    <polygon points="18,4 32,11 32,25 18,32 4,25 4,11" fill="#C0C6CC"/>
    <!-- 银钻中央纯白闪电 -->
    <polygon points="19.5,8 12,19 17.5,19 16,28 24,17 18.5,17" fill="#FFFFFF"/>
    <!-- 胶囊内文字 续费¥1 › -->
    <text x="76" y="22.5" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="800" font-size="14" fill="#FFFFFF">续费¥1 ›</text>
  </svg>`),

  // 53b. 中间灰银翻开书本/双翼 V 字徽章 (1:1 还原参考图中间顶部带V字凹口的灰色书本徽章)
  vipBookVBadgeSvg: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 38 34" fill="none">
    <path d="M3 8 C3 5, 6 4, 11 5 L19 8 L27 5 C32 4, 35 5, 35 8 L35 25 C35 28, 32 29, 27 28 L19 31 L11 28 C6 29, 3 28, 3 25 Z" fill="#C4C9CF"/>
    <path d="M13.5 12 L19 23 L24.5 12" stroke="#FFFFFF" stroke-width="3.2" stroke-linecap="round" stroke-linejoin="round"/>
  </svg>`),

  // 53c. 粉色圆角六边形勋章 (内嵌白圈与粉星，1:1 参考图)
  pinkHexMedal: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 34 34" fill="none">
    <path d="M17 2 L30 9.5 L30 24.5 L17 32 L4 24.5 L4 9.5 Z" fill="#F06595" stroke="#F783AC" stroke-width="1.2" stroke-linejoin="round"/>
    <circle cx="17" cy="17" r="8.5" fill="#FFFFFF"/>
    <polygon points="17,10.5 18.9,14.4 23.2,15 20.1,18 20.8,22.3 17,20.3 13.2,22.3 13.9,18 10.8,15 15.1,14.4" fill="#F06595"/>
  </svg>`),

  // 54. 金色圆币 ¥ 图标 (300 ¥ 领津贴)
  goldCoinYen: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">
    <circle cx="12" cy="12" r="10.5" fill="#F59F00"/>
    <text x="12" y="16.5" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="900" font-size="13" fill="#FFFFFF">¥</text>
  </svg>`),

  // 55. 中部四金刚黑色实心图标 1：实心黑心形 (收藏 316)
  quickHeartBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="#181C1F">
    <path d="M16 27.5s-10-6.2-12.4-12C1.7 10.8 4.8 6 9.6 6c2.8 0 5 1.5 6.4 3.5C17.4 7.5 19.6 6 22.4 6c4.8 0 7.9 4.8 6 9.5-2.4 5.8-12.4 12-12.4 12z"/>
  </svg>`),

  // 56. 中部四金刚黑色实心图标 2：实心黑圆下箭头 + 右上珊瑚红点 (试戴历史 3)
  quickHistoryBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 36 32" fill="none">
    <circle cx="16" cy="16" r="11" fill="#181C1F"/>
    <path d="M16 11v9M12 16.5l4 4 4-4" stroke="#FFFFFF" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>
    <circle cx="28.5" cy="6.5" r="3.5" fill="#F06543"/>
  </svg>`),

  // 57. 中部四金刚黑色实心图标 3：实心黑色灵感胶囊麦克风风格图标 (AI作品 3)
  quickAiMicBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <rect x="10.5" y="5" width="11" height="16" rx="5.5" fill="#181C1F"/>
    <line x1="13.5" y1="11" x2="18.5" y2="11" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>
    <line x1="13.5" y1="15" x2="18.5" y2="15" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>
    <path d="M7.5 14.5a8.5 8.5 0 0 0 17 0" stroke="#181C1F" stroke-width="2.2" stroke-linecap="round"/>
    <line x1="12" y1="26" x2="20" y2="26" stroke="#181C1F" stroke-width="2.2" stroke-linecap="round"/>
  </svg>`),

  // 58. 中部四金刚黑色实心图标 4：实心黑购物袋 (已购)
  quickBagBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32" fill="none">
    <path d="M11.5 10V8.5a4.5 4.5 0 0 1 9 0V10" stroke="#181C1F" stroke-width="2.2" stroke-linecap="round"/>
    <rect x="6.5" y="10" width="19" height="17" rx="4" fill="#181C1F"/>
    <path d="M12 15a4 4 0 0 0 8 0" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>
  </svg>`),

  // 59. 绿色菱形闪电会员小标 (底部浅蓝悬浮推广条)
  greenDiamondBolt: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24">
    <polygon points="12,2 22,10 12,22 2,10" fill="#23C972"/>
    <polygon points="13,6 8.5,12.5 12,12.5 11,18 15.5,11.5 12,11.5" fill="#FFE066"/>
  </svg>`),

  // 60. 底部迷你悬浮栏右侧：空心心形 + 实心黑三角播放 + 列表三横线
  barPlayBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#181C1F">
    <polygon points="6,4 20,12 6,20"/>
  </svg>`),
  barPlaylistBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#181C1F" stroke-width="2" stroke-linecap="round">
    <line x1="4" y1="6" x2="20" y2="6"/>
    <line x1="4" y1="12" x2="20" y2="12"/>
    <line x1="4" y1="18" x2="14" y2="18"/>
    <polygon points="17,15.5 21,18 17,20.5" fill="#181C1F" stroke="none"/>
  </svg>`),

  // 61. 头像右下角微信小绿标 (带双气泡与眼睛点，1:1 参考图头像角标)
  wechatMiniGreenBadge: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32">
    <circle cx="16" cy="16" r="15" fill="#23C972" stroke="#FFFFFF" stroke-width="2"/>
    <ellipse cx="14" cy="14.5" rx="7.5" ry="6" fill="#FFFFFF"/>
    <ellipse cx="19.5" cy="18.5" rx="5.5" ry="4.5" fill="#FFFFFF"/>
    <circle cx="11.5" cy="13.5" r="1.2" fill="#23C972"/>
    <circle cx="16" cy="13.5" r="1.2" fill="#23C972"/>
  </svg>`),

  // =========================================================================
  // 小红书笔记详情页 (图二、图三) 1:1 矢量素材
  // =========================================================================

  // 62. 顶部右上角弯箭头转发图标 (1:1 图二右上角)
  xhsShareArrow: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 28 28" fill="none" stroke="#22272A" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <path d="M16 6l8 7-8 7v-4.5C9 15.5 5.5 18 4 22c1-7 5-11.5 12-11.5V6z"/>
  </svg>`),

  // 63. 笔记展示主海报 (1:1 复刻图二粉色小红花作品集排版：左上小红花 + 大标题「高定穿戴甲测评 Nail Art Design」+ 左右双手机卡片对比展示)
  xhsShowcaseSlide1: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 750 820">
    <rect width="750" height="820" fill="#FCE8EC"/>
    <!-- 左上角小红花 + 3道放射线 -->
    <g transform="translate(56, 28)">
      <circle cx="28" cy="14" r="10" fill="#D93829"/>
      <circle cx="40" cy="22" r="10" fill="#D93829"/>
      <circle cx="36" cy="36" r="10" fill="#D93829"/>
      <circle cx="20" cy="36" r="10" fill="#D93829"/>
      <circle cx="16" cy="22" r="10" fill="#D93829"/>
      <circle cx="28" cy="26" r="6.5" fill="#F7C942"/>
      <line x1="8" y1="8" x2="2" y2="3" stroke="#E5989B" stroke-width="2.5" stroke-linecap="round"/>
      <line x1="48" y1="8" x2="54" y2="3" stroke="#E5989B" stroke-width="2.5" stroke-linecap="round"/>
      <line x1="52" y1="36" x2="58" y2="40" stroke="#E5989B" stroke-width="2.5" stroke-linecap="round"/>
    </g>
    <!-- 主标题与英文副标 -->
    <text x="52" y="128" font-family="PingFang SC, sans-serif" font-weight="900" font-size="44" fill="#3D2C2E">高定美甲实测</text>
    <text x="336" y="128" font-family="Georgia, serif" font-weight="700" font-size="24" fill="#9E7B80">Nail Studio Design</text>

    <!-- 左列：自然光上手 -home / 右列：尺码定制单 -->
    <text x="150" y="192" font-family="PingFang SC, sans-serif" font-weight="800" font-size="24" fill="#222">上手实拍</text>
    <text x="260" y="192" font-family="Georgia, serif" font-style="italic" font-size="26" fill="#C94A4A">-light</text>
    <text x="530" y="192" font-family="PingFang SC, sans-serif" font-weight="800" font-size="24" fill="#222">尺码定制页</text>

    <!-- 左侧圆角展示卡 -->
    <g transform="translate(42, 214)">
      <rect width="318" height="560" rx="26" fill="#FFFDFD" stroke="#F5D0D8" stroke-width="2"/>
      <rect x="0" y="0" width="318" height="110" rx="26" fill="#FAD4DC"/>
      <text x="159" y="58" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="900" font-size="22" fill="#3D2C2E">点亮每一寸指尖光泽</text>
      <text x="159" y="84" text-anchor="middle" font-family="PingFang SC, sans-serif" font-size="13" fill="#7A5C61">今日已定制 12,345 副 · 累计好评 89,765 位姐妹</text>

      <!-- 6张彩色便签色卡网格 (1:1 图二左手机6宫格色块) -->
      <rect x="18" y="156" width="88" height="115" rx="14" fill="#FAF0CA"/>
      <text x="30" y="190" font-family="PingFang SC, sans-serif" font-weight="800" font-size="14" fill="#4A3B2C">青提冰萃\n玻璃猫眼\n(免单试戴)</text>

      <rect x="115" y="148" width="90" height="122" rx="14" fill="#F4D35E"/>
      <text x="128" y="185" font-family="PingFang SC, sans-serif" font-weight="800" font-size="14" fill="#3D2C1E">月光海盐\n极光腮红\n(¥108)</text>

      <rect x="214" y="156" width="86" height="115" rx="14" fill="#D8EEFE"/>
      <text x="226" y="190" font-family="PingFang SC, sans-serif" font-weight="800" font-size="14" fill="#1E3A5F">薄荷星轨\n液态银蝶</text>

      <rect x="18" y="284" width="88" height="110" rx="14" fill="#DCEEFB"/>
      <text x="30" y="320" font-family="PingFang SC, sans-serif" font-weight="800" font-size="14" fill="#1E3A5F">和闺蜜一起\n拼团买一赠一</text>

      <rect x="115" y="280" width="90" height="116" rx="14" fill="#D9F2B4"/>
      <text x="128" y="318" font-family="PingFang SC, sans-serif" font-weight="800" font-size="14" fill="#2A4D14">雨后森林\n抹茶微雕</text>

      <rect x="214" y="288" width="86" height="106" rx="14" fill="#FFF9EC" stroke="#F3D9B1"/>
      <text x="226" y="325" font-family="PingFang SC, sans-serif" font-weight="800" font-size="13" fill="#5C4738">你的手寸\n永久记录在册</text>

      <!-- 底部买家晒单缩略条 -->
      <rect x="18" y="425" width="76" height="28" rx="6" fill="#F2D0A9"/>
      <text x="26" y="444" font-family="PingFang SC, sans-serif" font-weight="800" font-size="13" fill="#4A3520">买家返图</text>
      <rect x="18" y="468" width="282" height="72" rx="12" fill="#FAF6F0"/>
      <circle cx="52" cy="504" r="22" fill="#87D662"/>
      <text x="86" y="498" font-family="PingFang SC, sans-serif" font-weight="800" font-size="14" fill="#222">黄一白上手青提猫眼的真实反馈</text>
      <text x="86" y="520" font-family="PingFang SC, sans-serif" font-size="11" fill="#888">自然光下玻璃珠追光绝美，完全不显手黑</text>
    </g>

    <!-- 右侧圆角展示卡 -->
    <g transform="translate(390, 214)">
      <rect width="318" height="560" rx="26" fill="#FFFDFD" stroke="#F5D0D8" stroke-width="2"/>
      <rect x="0" y="0" width="318" height="110" rx="26" fill="#FAD4DC"/>
      <text x="159" y="58" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="900" font-size="22" fill="#3D2C2E">定制你的专属手工穿戴甲</text>
      <text x="159" y="84" text-anchor="middle" font-family="PingFang SC, sans-serif" font-size="13" fill="#7A5C61">日本进口高透植物胶 · 48小时内手工打样寄出</text>

      <!-- 暖米黄定制表单卡片 (1:1 图二右手机暖黄表单块) -->
      <rect x="22" y="142" width="274" height="295" rx="20" fill="#F9E9AE"/>
      <circle cx="48" cy="170" r="10" fill="#FFFFFF"/>
      <text x="159" y="175" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="900" font-size="17" fill="#3D2C1E">青提冰萃猫眼高定礼盒</text>

      <text x="42" y="218" font-family="PingFang SC, sans-serif" font-size="14" fill="#5C4B32">定制数量</text>
      <rect x="208" y="202" width="68" height="24" rx="12" fill="#FFFFFF"/>
      <text x="242" y="219" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="800" font-size="13" fill="#222">-  1  +</text>

      <text x="42" y="264" font-family="PingFang SC, sans-serif" font-size="14" fill="#5C4B32">定制人昵称</text>
      <text x="218" y="264" font-family="PingFang SC, sans-serif" font-weight="700" font-size="14" fill="#222">Toska</text>

      <text x="42" y="308" font-family="PingFang SC, sans-serif" font-size="14" fill="#5C4B32">甲型与尺码</text>
      <text x="172" y="308" font-family="PingFang SC, sans-serif" font-size="13" fill="#8C7A5B">杏仁甲 M码 (16mm)</text>

      <text x="42" y="346" font-family="PingFang SC, sans-serif" font-size="14" fill="#5C4B32">心愿备注区</text>
      <rect x="38" y="358" width="242" height="64" rx="12" fill="#FFFDF7"/>
      <text x="52" y="384" font-family="PingFang SC, sans-serif" font-size="12" fill="#B8AFA0">输入你想要微调的甲长或猫眼磁粉浓度~</text>

      <!-- 底部黄色胶囊确认按钮 -->
      <rect x="32" y="488" width="254" height="44" rx="22" fill="#F4D35E"/>
      <text x="159" y="516" text-anchor="middle" font-family="PingFang SC, sans-serif" font-weight="800" font-size="15" fill="#3D2C1E">确认定制 青提冰萃礼盒</text>
    </g>
  </svg>`),

  // 64. 评论输入条右侧：麦克风图标 & 图片相框图标 (1:1 图三评论框右侧双图标)
  inputMicGray: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9AA3AB" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <rect x="9" y="3" width="6" height="11" rx="3"/>
    <path d="M5 11a7 7 0 0 0 14 0"/>
    <line x1="12" y1="18" x2="12" y2="21"/>
    <line x1="9" y1="21" x2="15" y2="21"/>
  </svg>`),
  inputPicGray: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#9AA3AB" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
    <rect x="3" y="4" width="18" height="16" rx="3"/>
    <circle cx="8.5" cy="9.5" r="1.5"/>
    <path d="M21 15l-5-5L5 20"/>
  </svg>`),

  // 65. 「不喜欢」胶囊内的冷漠表情小圆脸图标 (1:1 图三右侧「😐 不喜欢」)
  dislikeFaceGray: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 20 20" fill="none" stroke="#6E7780" stroke-width="1.5">
    <circle cx="10" cy="10" r="7.5"/>
    <line x1="6.5" y1="8.5" x2="8.5" y2="8.5" stroke-linecap="round"/>
    <line x1="11.5" y1="8.5" x2="13.5" y2="8.5" stroke-linecap="round"/>
    <line x1="7" y1="13" x2="13" y2="13" stroke-linecap="round"/>
  </svg>`),

  // 66. 空评论区淡灰双气泡插画 (1:1 图三「还没有评论哦 / 抢首评」上方淡灰插画)
  emptyCommentCloud: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 90" fill="none">
    <ellipse cx="60" cy="76" rx="38" ry="6" fill="#F0F2F5"/>
    <circle cx="38" cy="54" r="16" fill="#E6E9ED"/>
    <circle cx="82" cy="54" r="16" fill="#E6E9ED"/>
    <circle cx="60" cy="38" r="24" fill="#F8F9FA" stroke="#D5DBE2" stroke-width="2"/>
    <path d="M52 58 L60 66 L68 58" fill="#F8F9FA" stroke="#D5DBE2" stroke-width="2" stroke-linejoin="round"/>
    <circle cx="53" cy="38" r="2" fill="#C4CCD4"/>
    <circle cx="67" cy="38" r="2" fill="#C4CCD4"/>
  </svg>`),

  // 67. 底部固定栏左侧铅笔图标「说点什么...」 + 右侧空心五角星 + 实心黄星 + 带两点评论气泡 (1:1 图二 & 图三底部栏)
  editPencilGray: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#8C969E" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">
    <path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z"/>
    <line x1="12" y1="20" x2="20" y2="20"/>
  </svg>`),
  starOutlineBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1E2328" stroke-width="2" stroke-linejoin="round">
    <polygon points="12,2.5 14.9,8.5 21.5,9.5 16.7,14.1 17.8,20.7 12,17.6 6.2,20.7 7.3,14.1 2.5,9.5 9.1,8.5"/>
  </svg>`),
  starFilledGold: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="#FFB400" stroke="#FFB400" stroke-width="1.5" stroke-linejoin="round">
    <polygon points="12,2.5 14.9,8.5 21.5,9.5 16.7,14.1 17.8,20.7 12,17.6 6.2,20.7 7.3,14.1 2.5,9.5 9.1,8.5"/>
  </svg>`),
  chatDotsBlack: svgUri(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="#1E2328" stroke-width="2" stroke-linejoin="round">
    <path d="M20 11.5a8.5 8.5 0 0 1-12.5 7.4L3 20l1.3-4.1A8.5 8.5 0 1 1 20 11.5z"/>
    <circle cx="9.5" cy="11.5" r="1.2" fill="#1E2328"/>
    <circle cx="14.5" cy="11.5" r="1.2" fill="#1E2328"/>
  </svg>`)
}
