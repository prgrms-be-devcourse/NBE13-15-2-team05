import { api } from './api'
import type {
  AdminBid,
  AuctionCreateRequest,
  AuctionDetail,
  AuctionListItem,
  AuctionStatus,
  AuctionUpdateRequest,
  Balance,
  BalanceHistory,
  BidHistory,
  BidResult,
  Category,
  LoginResponse,
  Me,
  MyBid,
  Notification,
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
  },
  me: {
    get: () => api<Me>('/api/users/me'),
    update: (body: PatchMeRequest) => api<Me>('/api/users/me', { method: 'PATCH', body }),
    charge: (amount: number) => api<Balance>('/api/users/me/charge', { method: 'POST', body: { amount } }),
    balanceHistories: (q: PageQuery) => api<Page<BalanceHistory>>('/api/users/me/balance-histories', { query: q }),
    bids: (q: PageQuery) => api<Page<MyBid>>('/api/users/me/bids', { query: q }),
    auctions: (q: PageQuery & { status?: AuctionStatus }) => api<Page<AuctionListItem>>('/api/users/me/auctions', { query: q }),
  },
  categories: {
    list: () => api<Category[]>('/api/categories'),
    create: (name: string) => api<Category>('/api/admin/categories', { method: 'POST', body: { name } }),
    update: (id: number, name: string) => api<Category>(`/api/admin/categories/${id}`, { method: 'PATCH', body: { name } }),
    remove: (id: number) => api<void>(`/api/admin/categories/${id}`, { method: 'DELETE' }),
  },
  auctions: {
    list: (q: PageQuery & { categoryId?: number; status?: AuctionStatus }) => api<Page<AuctionListItem>>('/api/auctions', { query: q }),
    get: (id: number) => api<AuctionDetail>(`/api/auctions/${id}`),
    create: (body: AuctionCreateRequest) => api<{ auctionId: number }>('/api/auctions', { method: 'POST', body }),
    update: (id: number, body: AuctionUpdateRequest) => api<unknown>(`/api/auctions/${id}`, { method: 'PATCH', body }),
    cancel: (id: number) => api<void>(`/api/auctions/${id}/cancel`, { method: 'POST' }),
    adminCancel: (id: number) => api<void>(`/api/admin/auctions/${id}/cancel`, { method: 'POST' }),
  },
  bids: {
    place: (auctionId: number, amount: number) => api<BidResult>(`/api/auctions/${auctionId}/bids`, { method: 'POST', body: { amount } }),
    buyNow: (auctionId: number) => api<BidResult>(`/api/auctions/${auctionId}/buy-now`, { method: 'POST' }),
    history: (auctionId: number, q: PageQuery) => api<Page<BidHistory>>(`/api/auctions/${auctionId}/bids`, { query: q }),
    adminHistory: (auctionId: number, q: PageQuery) => api<Page<AdminBid>>(`/api/admin/auctions/${auctionId}/bids`, { query: q }),
  },
  trades: {
    list: (q: PageQuery & { role: TradeRole; status?: TradeStatus }) => api<Page<TradeListItem>>('/api/trades', { query: q }),
    get: (id: number) => api<TradeDetail>(`/api/trades/${id}`),
    ship: (id: number, trackingNumber: string) => api<unknown>(`/api/trades/${id}/tracking`, { method: 'PATCH', body: { trackingNumber } }),
    confirm: (id: number) => api<unknown>(`/api/trades/${id}/confirm`, { method: 'POST' }),
    adminCancel: (id: number) => api<void>(`/api/admin/trades/${id}/cancel`, { method: 'POST' }),
  },
  notifications: {
    list: (q: PageQuery) => api<Page<Notification>>('/api/notifications', { query: q }),
    read: (id: number) => api<unknown>(`/api/notifications/${id}/read`, { method: 'PATCH' }),
  },
}
