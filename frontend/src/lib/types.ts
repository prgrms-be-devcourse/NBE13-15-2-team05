// 백엔드 DTO를 그대로 옮긴 타입. 날짜는 서버가 'YYYY-MM-DDTHH:mm:ss(.SSS)' (Asia/Seoul, 오프셋 없음)로 보낸다

export type ApiEnvelope<T> = {
  success: boolean
  data: T | null
  error: ApiErrorBody | null
}

export type ApiErrorBody = {
  code: string
  message: string
  fieldErrors: { field: string; reason: string }[]
}

export type Page<T> = {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  hasNext: boolean
}

export type Role = 'USER' | 'ADMIN'
export type AuctionStatus = 'ACTIVE' | 'SOLD' | 'BOUGHT_NOW' | 'FAILED' | 'CANCELED'
export type TradeStatus = 'PAID' | 'SHIPPED' | 'CONFIRMED' | 'CANCELED'
export type TradeType = 'BID_WIN' | 'BUY_NOW'
export type TradeRole = 'BUYER' | 'SELLER'
export type CancelReason = 'SHIP_TIMEOUT' | 'ADMIN'
export type RefType = 'AUCTION' | 'TRADE'
export type NotificationType =
  | 'OUTBID'
  | 'AUCTION_WON'
  | 'AUCTION_SOLD'
  | 'AUCTION_FAILED'
  | 'AUCTION_CANCELED'
  | 'SHIPPED'
  | 'CONFIRM_SOON'
  | 'TRADE_CANCELED'
export type BalanceHistoryType = 'CHARGE' | 'BID_LOCK' | 'BID_UNLOCK' | 'PURCHASE' | 'REFUND' | 'SETTLE'

// ---- 회원 ----
export type Address = {
  recipientName: string
  recipientPhone: string
  zipCode: string
  address1: string
  address2: string | null
}

export type Me = {
  id: number
  email: string
  nickname: string
  phone: string
  role: Role
  availableBalance: number
  lockedBalance: number
  address: Address | null
}

export type LoginResponse = { accessToken: string; tokenType: string; expiresIn: number }

export type SignupRequest = { email: string; password: string; nickname: string; phone: string }

export type PatchMeRequest = {
  nickname?: string
  phone?: string
  address?: Address
  clearAddress?: boolean
}

// ---- 카테고리 ----
export type Category = { id: number; name: string }

// ---- 경매 ----
export type AuctionListItem = {
  id: number
  title: string
  thumbnailUrl: string | null
  categoryName: string
  currentPrice: number
  buyNowPrice: number | null
  bidCount: number
  status: AuctionStatus
  endAt: string
}

export type AuctionDetail = {
  id: number
  title: string
  description: string
  category: Category
  sellerNickname: string
  imageUrls: string[]
  startPrice: number
  currentPrice: number
  buyNowPrice: number | null
  minimumNextBid: number
  bidCount: number
  status: AuctionStatus
  startAt: string
  endAt: string
  extendCount: number
  mine: boolean
}

export type AuctionCreateRequest = {
  categoryId: number
  title: string
  description: string
  startPrice: number
  buyNowPrice?: number | null
  durationDays: number
  imageUrls: string[]
}

export type AuctionUpdateRequest = Partial<Omit<AuctionCreateRequest, 'durationDays'>>

export type AuctionLive = {
  auctionId: number
  currentPrice: number
  minimumNextBid: number
  bidCount: number
  endAt: string
  extended: boolean
  status: AuctionStatus
}

// ---- 입찰 ----
export type BidHistory = { amount: number; bidAt: string; mine: boolean }

export type BidResult = {
  bidId: number
  amount: number
  currentPrice: number
  endAt: string
  extended: boolean
  boughtNow: boolean
  tradeId: number | null
}

export type MyBid = {
  bidId: number
  auctionId: number
  auctionTitle: string
  amount: number
  bidAt: string
  auctionStatus: AuctionStatus
  currentPrice: number
  highest: boolean
}

export type AdminBid = {
  bidId: number
  amount: number
  bidAt: string
  bidder: { id: number; nickname: string; email: string }
}

// ---- 거래 ----
export type TradeListItem = {
  tradeId: number
  auctionId: number
  auctionTitle: string
  type: TradeType
  price: number
  status: TradeStatus
  tradedAt: string
  shipDeadlineAt: string | null
  autoConfirmAt: string | null
}

export type TradeDetail = TradeListItem & {
  counterpart: { nickname: string; phone: string }
  shippingAddress: Address | null
  trackingNumber: string | null
  feeAmount: number | null
  settleAmount: number | null
  shippedAt: string | null
  confirmedAt: string | null
  canceledAt: string | null
  cancelReason: CancelReason | null
}

// ---- 포인트 ----
export type Balance = { availableBalance: number; lockedBalance: number }

export type BalanceHistory = {
  id: number
  type: BalanceHistoryType
  amount: number
  availableAfter: number
  lockedAfter: number
  refType: RefType | null
  refId: number | null
  createdAt: string
}

// ---- 알림 ----
export type Notification = {
  id: number
  type: NotificationType
  message: string
  refType: RefType | null
  refId: number | null
  read: boolean
  createdAt: string
}
