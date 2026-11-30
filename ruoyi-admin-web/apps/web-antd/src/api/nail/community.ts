import { requestClient } from '#/api/request';

export interface CommunityStats {
  activePosts: number;
  totalCartItems: number;
  totalComments: number;
  totalFavorites: number;
  totalHistory: number;
  totalPosts: number;
}

export interface AdminCommunityPost {
  authorName: string;
  category: string;
  commentCount: number;
  content: string;
  createTime: string;
  id: string;
  images: string[];
  likeCount: number;
  linkedProductId: string;
  linkedProductName: string;
  linkedProductPriceCent: number;
  pinned?: boolean;
  postType: string;
  starCount: number;
  status: string;
  title: string;
  topicTag: string;
  viewCount: number;
}

export interface AdminCommunityComment {
  authorName: string;
  content: string;
  createTime: string;
  id: string;
  isAuthor: boolean;
  likeCount: number;
  location: string;
  parentId: string;
  postId: string;
  roleTag: string;
}

export interface CreateOfficialPostInput {
  authorName?: string;
  category?: string;
  content: string;
  images?: string[];
  linkedProductId?: number | string;
  linkedProductName?: string;
  linkedProductPriceCent?: number;
  linkedProductThumb?: string;
  postType?: string;
  title: string;
  topicTag?: string;
}

export const communityAdminApi = {
  stats: () => requestClient.get<CommunityStats>('/nail/community/stats'),
  listPosts: (params?: { category?: string; keyword?: string; status?: string }) =>
    requestClient.get<AdminCommunityPost[]>('/nail/community/posts', { params }),
  createPost: (data: CreateOfficialPostInput) =>
    requestClient.post<AdminCommunityPost>('/nail/community/posts', data),
  updateStatus: (postId: string, status: '0' | '1') =>
    requestClient.put<void>(`/nail/community/posts/${postId}/status`, { status }),
  updatePin: (postId: string, pinned: boolean) =>
    requestClient.put<void>(`/nail/community/posts/${postId}/pin`, { pinned }),
  deletePost: (postId: string) =>
    requestClient.delete<void>(`/nail/community/posts/${postId}`),
  listComments: (postId: string) =>
    requestClient.get<AdminCommunityComment[]>(`/nail/community/posts/${postId}/comments`),
  deleteComment: (commentId: string) =>
    requestClient.delete<void>(`/nail/community/comments/${commentId}`),
};
