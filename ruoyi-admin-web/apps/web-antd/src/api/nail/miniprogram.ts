import { requestClient } from '#/api/request';

export interface MiniProgramOverview {
  activePosts: number;
  todayLoginCount?: number;
  totalAiArtworks?: number;
  totalCartItems: number;
  totalComments: number;
  totalFavorites: number;
  totalHistory: number;
  totalLoginLogs?: number;
  totalOrders: number;
  totalPosts: number;
  totalProducts: number;
  totalUsers: number;
  wechatAuthorizedUsers?: number;
}

export interface AdminCartItem {
  checked: boolean;
  consumerId: string;
  consumerName: string;
  id: string;
  imageUrl: string;
  priceCent: number;
  productId: string;
  productName: string;
  qty: number;
  skuId: string;
  skuName: string;
  updateTime: string;
}

export interface AdminFavoriteItem {
  consumerId: string;
  consumerName: string;
  coverUrl: string;
  createTime: string;
  id: string;
  priceCent: number;
  subtitle: string;
  targetId: string;
  targetType: string;
  title: string;
}

export interface AdminHistoryItem {
  consumerId: string;
  consumerName: string;
  coverUrl: string;
  historyType: string;
  id: string;
  lastViewedAt: string;
  priceCent: number;
  productId: string;
  shapeLabel: string;
  title: string;
}

export interface AdminMiniProgramUser {
  agreedTermsVersion?: string;
  authChannel?: string;
  authorizedAt?: string | null;
  authStatus?: string;
  avatarUrl: string;
  bio: string;
  consumerId: string;
  createTime: string;
  deviceInfo?: string;
  gender: string;
  identityTypes?: string;
  lastLoginAt?: string | null;
  lastLoginIp?: string;
  loginCount?: number;
  nailSize: string;
  nickname: string;
  openidMasked?: string;
  phone?: string;
  preferredShape: string;
  skinTone: string;
  status: string;
}

export interface AdminBoundIdentity {
  appId: string;
  createTime: string;
  externalHashMasked: string;
  id: string;
  identityType: string;
}

export interface AdminAuthLogItem {
  action: string;
  authStatus?: string;
  avatarUrl?: string;
  consumerId: null | string;
  consumerName: string;
  createTime: string;
  deviceInfo?: string;
  id: string;
  identityType: string;
  networkFingerprint: string;
  openidMasked?: string;
  outcomeCode: string;
  requestId: string;
  tenantId: null | string;
}

export interface AdminBanner {
  createTime?: string;
  ctaText: string;
  id?: string;
  imageUrl: string;
  linkUrl: string;
  linkedProductId?: number | string | null;
  slot: string;
  sort: number;
  status: string;
  subtitle: string;
  title: string;
}

export interface AdminNotificationItem {
  bizType: string;
  body: string;
  consumerId: string;
  consumerName: string;
  createTime: string;
  id: string;
  readFlag: boolean;
  templateCode: string;
  title: string;
}

export interface AdminAiArtwork {
  consumerId: string;
  consumerName: string;
  createTime: string;
  errorMsg: string;
  featured: boolean;
  id: string;
  modelUsed: string;
  prompt: string;
  refImageUrl: string;
  resultImageUrl: string;
  shape: string;
  status: string;
}

export interface AdminUserDetail {
  aiArtworks: AdminAiArtwork[];
  carts: AdminCartItem[];
  favorites: AdminFavoriteItem[];
  identities?: AdminBoundIdentity[];
  loginLogs?: AdminAuthLogItem[];
  nickname: string;
  orders: Array<{
    createTime: string;
    id: string;
    orderNo: string;
    orderStatus: string;
    paymentStatus: string;
    shortNo: string;
    totalAmount: number;
  }>;
  profile: Record<string, any> | null;
}

export const miniProgramAdminApi = {
  overview: () =>
    requestClient.get<MiniProgramOverview>('/nail/miniprogram/overview'),
  listCarts: (keyword?: string) =>
    requestClient.get<AdminCartItem[]>('/nail/miniprogram/carts', {
      params: keyword ? { keyword } : undefined,
    }),
  deleteCart: (id: string) =>
    requestClient.delete<void>(`/nail/miniprogram/carts/${id}`),
  listFavorites: (keyword?: string) =>
    requestClient.get<AdminFavoriteItem[]>('/nail/miniprogram/favorites', {
      params: keyword ? { keyword } : undefined,
    }),
  deleteFavorite: (id: string) =>
    requestClient.delete<void>(`/nail/miniprogram/favorites/${id}`),
  listHistory: (keyword?: string) =>
    requestClient.get<AdminHistoryItem[]>('/nail/miniprogram/history', {
      params: keyword ? { keyword } : undefined,
    }),
  listUsers: (
    keywordOrParams?: string | { authStatus?: string; keyword?: string },
  ) => {
    const params =
      typeof keywordOrParams === 'string'
        ? { keyword: keywordOrParams }
        : keywordOrParams;
    return requestClient.get<AdminMiniProgramUser[]>('/nail/miniprogram/users', {
      params,
    });
  },
  userDetail: (consumerId: string) =>
    requestClient.get<AdminUserDetail>(
      `/nail/miniprogram/users/${consumerId}/detail`,
    ),
  updateUserStatus: (consumerId: string, status: 'ACTIVE' | 'DISABLED') =>
    requestClient.put<void>(`/nail/miniprogram/users/${consumerId}/status`, {
      status,
    }),
  forceLogoutUser: (consumerId: string) =>
    requestClient.post<void>(
      `/nail/miniprogram/users/${consumerId}/force-logout`,
    ),
  listAuthLogs: (params?: {
    action?: string;
    identityType?: string;
    keyword?: string;
    outcome?: string;
  }) =>
    requestClient.get<AdminAuthLogItem[]>('/nail/miniprogram/auth-logs', {
      params,
    }),
  listBanners: (slot?: string) =>
    requestClient.get<AdminBanner[]>('/nail/miniprogram/banners', {
      params: slot ? { slot } : undefined,
    }),
  createBanner: (data: AdminBanner) =>
    requestClient.post<AdminBanner>('/nail/miniprogram/banners', data),
  updateBanner: (id: string, data: AdminBanner) =>
    requestClient.put<AdminBanner>(`/nail/miniprogram/banners/${id}`, data),
  deleteBanner: (id: string) =>
    requestClient.delete<void>(`/nail/miniprogram/banners/${id}`),
  listNotifications: () =>
    requestClient.get<AdminNotificationItem[]>(
      '/nail/miniprogram/notifications',
    ),
  sendNotification: (data: {
    bizType?: string;
    body: string;
    consumerId?: number | string | null;
    title: string;
  }) =>
    requestClient.post<{ sentCount: number }>(
      '/nail/miniprogram/notifications/send',
      data,
    ),
  listAiArtworks: (keyword?: string) =>
    requestClient.get<AdminAiArtwork[]>('/nail/miniprogram/ai-artworks', {
      params: keyword ? { keyword } : undefined,
    }),
  setArtworkFeatured: (id: string, featured: boolean) =>
    requestClient.put<void>(`/nail/miniprogram/ai-artworks/${id}/featured`, {
      featured,
    }),
  deleteAiArtwork: (id: string) =>
    requestClient.delete<void>(`/nail/miniprogram/ai-artworks/${id}`),
};
