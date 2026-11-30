import { request } from '@/utils/request'

export interface CommunityPost {
  id: string
  authorName: string
  authorAvatar: string
  category: string
  postType: string
  title: string
  content: string
  topicTag: string
  images: string[]
  linkedProductId: string
  linkedProductName: string
  linkedProductPriceCent: number
  linkedProductThumb: string
  likeCount: number
  starCount: number
  commentCount: number
  viewCount: number
  liked: boolean
  starred: boolean
  createTime: string
}

export interface CommunityComment {
  id: string
  parentId: string
  authorName: string
  authorAvatar: string
  roleTag: string
  location: string
  isAuthor: boolean
  likeCount: number
  liked: boolean
  content: string
  createTime: string
  replies: CommunityComment[]
}

export interface CommunityPostDetail {
  post: CommunityPost
  comments: CommunityComment[]
}

export interface HotTopic {
  rank: number
  topicTag: string
  postCount: number
  totalViews: number
  linkedProductId: string
  thumb: string
}

export function listPosts(category = 'all', limit = 30): Promise<CommunityPost[]> {
  return request<CommunityPost[]>('GET', '/open/nail/community/posts', { category, limit })
}

export function getPostDetail(postId: string | number): Promise<CommunityPostDetail> {
  return request<CommunityPostDetail>('GET', `/open/nail/community/posts/${postId}`)
}

export function createPost(payload: {
  title: string
  content: string
  category?: string
  postType?: string
  topicTag?: string
  images?: string[]
  linkedProductId?: string | number
  linkedProductName?: string
  linkedProductPriceCent?: number
  linkedProductThumb?: string
}): Promise<CommunityPost> {
  return request<CommunityPost>('POST', '/open/nail/community/posts', payload)
}

export function reactPost(postId: string | number, reactionType: 'LIKE' | 'STAR'): Promise<{
  active: boolean
  likeCount: number
  starCount: number
}> {
  return request('POST', `/open/nail/community/posts/${postId}/react`, { reactionType })
}

export function addComment(
  postId: string | number,
  payload: { parentId?: string | number; content: string; roleTag?: string; location?: string }
): Promise<CommunityComment> {
  return request<CommunityComment>('POST', `/open/nail/community/posts/${postId}/comments`, payload)
}

export function likeComment(commentId: string | number): Promise<{ liked: boolean }> {
  return request<{ liked: boolean }>('POST', `/open/nail/community/comments/${commentId}/like`)
}

export function listHotTopics(): Promise<HotTopic[]> {
  return request<HotTopic[]>('GET', '/open/nail/community/topics')
}
