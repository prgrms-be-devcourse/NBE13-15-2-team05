import { api } from './api'
import type {
  AdminAuctionListItem,
  AdminBid,
  AdminStats,
  AdminTradeListItem,
  AuctionCreateRequest,
  AuctionDetail,
  AuctionListItem,
  AuctionStatus,
  AuctionUpdateRequest,
  AutoBid,
  AutoBidRegisterResult,
  Balance,
  BalanceHistory,
  BalanceHistoryType,
  BidHistory,
  BidResult,
  Category,
  CategoryNode,
  ChatMessage,
  ChatMessagePage,
  ChatRoom,
  ImageUpload,
  LoginResponse,
  Me,
  MyBid,
  Notification,
  NotificationType,
  Page,
  PatchMeRequest,
  SignupRequest,
  TradeDetail,
  TradeListItem,
  TradeRole,
  TradeStatus,
} from './types'

export type PageQuery = { page?: number; size?: number; sort?: string }

/** 백엔드 API 한곳 모음. 화면은 이 함수만 부른다 */
export const endpoints = {
  auth: {
    signup: (body: SignupRequest) => api<{ userId: number }>('/api/auth/signup', { method: 'POST', body, skipRefresh: true }),
    login: (email: string, password: string) =>
      api<LoginResponse>('/api/auth/login', { method: 'POST', body: { email, password }, skipRefresh: true }),
    logout: () => api<void>('/api/auth/logout', { method: 'POST', skipRefresh: true }),
    checkEmail: (email: string) => api<{ available: boolean }>('/api/auth/check-email', { query: { email }, skipRefresh: true }),
    checkNickname: (nickname: string) => api<{ available: boolean }>('/api/auth/check-nickname', { query: { nickname }, skipRefresh: true }),
    withdraw: (password: string) => api<void>('/api/auth/withdraw', { method: 'POST', body: { password } }),
  },
  me: {
    get: () => api<Me>('/api/users/me'),
    update: (body: PatchMeRequest) => api<Me>('/api/users/me', { method: 'PATCH', body }),
    charge: (amount: number) => api<Balance>('/api/users/me/charge', { method: 'POST', body: { amount } }),
    balanceHistories: (q: PageQuery & { type?: BalanceHistoryType }) => api<Page<BalanceHistory>>('/api/users/me/balance-histories', { query: q }),
    bids: (q: PageQuery) => api<Page<MyBid>>('/api/users/me/bids', { query: q }),
    auctions: (q: PageQuery & { status?: AuctionStatus }) => api<Page<AuctionListItem>>('/api/users/me/auctions', { query: q }),
  },
  categories: {
    tree: () => api<CategoryNode[]>('/api/categories'),
    /** parentId가 있으면 소분류로 만든다 (R-90) */
    create: (name: string, parentId?: number) =>
      api<Category & { parentId: number | null }>('/api/admin/categories', { method: 'POST', body: { name, parentId } }),
    update: (id: number, name: string) => api<Category>(`/api/admin/categories/${id}`, { method: 'PATCH', body: { name } }),
    remove: (id: number) => api<void>(`/api/admin/categories/${id}`, { method: 'DELETE' }),
  },
  images: {
    upload: (file: File) => {
      const form = new FormData()
      form.append('file', file)
      return api<ImageUpload>('/api/images', { method: 'POST', body: form })
    },
  },
  auctions: {
    list: (q: PageQuery & { categoryId?: number; status?: AuctionStatus; keyword?: string }) =>
      api<Page<AuctionListItem>>('/api/auctions', { query: q }),
    get: (id: number) => api<AuctionDetail>(`/api/auctions/${id}`),
    create: (body: AuctionCreateRequest) => api<{ auctionId: number }>('/api/auctions', { method: 'POST', body }),
    update: (id: number, body: AuctionUpdateRequest) => api<unknown>(`/api/auctions/${id}`, { method: 'PATCH', body }),
    cancel: (id: number) => api<void>(`/api/auctions/${id}/cancel`, { method: 'POST' }),
    adminList: (q: PageQuery & { status?: AuctionStatus; keyword?: string }) =>
      api<Page<AdminAuctionListItem>>('/api/admin/auctions', { query: q }),
    adminCancel: (id: number) => api<void>(`/api/admin/auctions/${id}/cancel`, { method: 'POST' }),
  },
  bids: {
    place: (auctionId: number, amount: number) => api<BidResult>(`/api/auctions/${auctionId}/bids`, { method: 'POST', body: { amount } }),
    buyNow: (auctionId: number) => api<BidResult>(`/api/auctions/${auctionId}/buy-now`, { method: 'POST' }),
    history: (auctionId: number, q: PageQuery) => api<Page<BidHistory>>(`/api/auctions/${auctionId}/bids`, { query: q }),
    adminHistory: (auctionId: number, q: PageQuery) => api<Page<AdminBid>>(`/api/admin/auctions/${auctionId}/bids`, { query: q }),
  },
  autoBids: {
    /** 가장 최근 자동입찰. 건 적이 없으면 404 AUTO_BID_NOT_FOUND */
    get: (auctionId: number) => api<AutoBid>(`/api/auctions/${auctionId}/auto-bid`),
    register: (auctionId: number, maxAmount: number) =>
      api<AutoBidRegisterResult>(`/api/auctions/${auctionId}/auto-bid`, { method: 'POST', body: { maxAmount } }),
    cancel: (auctionId: number) => api<void>(`/api/auctions/${auctionId}/auto-bid`, { method: 'DELETE' }),
  },
  trades: {
    list: (q: PageQuery & { role: TradeRole; status?: TradeStatus }) => api<Page<TradeListItem>>('/api/trades', { query: q }),
    get: (id: number) => api<TradeDetail>(`/api/trades/${id}`),
    ship: (id: number, trackingNumber: string) => api<unknown>(`/api/trades/${id}/tracking`, { method: 'PATCH', body: { trackingNumber } }),
    confirm: (id: number) => api<unknown>(`/api/trades/${id}/confirm`, { method: 'POST' }),
    adminList: (q: PageQuery & { status?: TradeStatus }) => api<Page<AdminTradeListItem>>('/api/admin/trades', { query: q }),
    adminCancel: (id: number) => api<void>(`/api/admin/trades/${id}/cancel`, { method: 'POST' }),
  },
  chats: {
    rooms: () => api<ChatRoom[]>('/api/chats'),
    /** before(메시지 id)보다 이전 메시지를 오래된 순으로 */
    messages: (tradeId: number, q: { before?: number; size?: number }) =>
      api<ChatMessagePage>(`/api/trades/${tradeId}/chat/messages`, { query: q }),
    send: (tradeId: number, content: string) => api<ChatMessage>(`/api/trades/${tradeId}/chat/messages`, { method: 'POST', body: { content } }),
    read: (tradeId: number, lastMessageId: number) => api<void>(`/api/trades/${tradeId}/chat/read`, { method: 'PATCH', body: { lastMessageId } }),
  },
  notifications: {
    list: (q: PageQuery & { type?: NotificationType }) => api<Page<Notification>>('/api/notifications', { query: q }),
    read: (id: number) => api<unknown>(`/api/notifications/${id}/read`, { method: 'PATCH' }),
    readAll: () => api<{ updatedCount: number }>('/api/notifications/read-all', { method: 'PATCH' }),
    remove: (id: number) => api<void>(`/api/notifications/${id}`, { method: 'DELETE' }),
  },
  admin: {
    /** from·to는 yyyy-MM-dd, 둘 다 포함. 최대 1년 (R-135) */
    stats: (from: string, to: string) => api<AdminStats>('/api/admin/stats', { query: { from, to } }),
  },
}
