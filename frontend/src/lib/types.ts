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
  | 'AUTO_BID_FAILED'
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

// ---- 카테고리 (대분류 → 소분류 2단계, R-90) ----
export type Category = { id: number; name: string }
export type CategoryNode = Category & { children: Category[] }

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
  /** 입찰 처리(자동입찰 포함)가 끝난 뒤에도 내가 최고 입찰자인지. 상대 자동입찰에 바로 밀리면 false (R-112) */
  highest: boolean
}

// ---- 자동입찰 (R-100 ~ R-113) ----
export type AutoBidStatus = 'ACTIVE' | 'EXHAUSTED' | 'FAILED' | 'CANCELED' | 'ENDED'

export type AutoBid = {
  maxAmount: number
  status: AutoBidStatus
  createdAt: string
}

/** 걸 때 바로 한 번 입찰했으면 bid가 있다 (R-103) */
export type AutoBidRegisterResult = AutoBid & { bid: BidResult | null }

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
  /** 자동입찰이 대신 한 입찰인지 (R-106) */
  auto: boolean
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

// ---- 채팅 (R-120 ~ R-126) ----
export type ChatRoom = {
  tradeId: number
  auctionTitle: string
  counterpartNickname: string
  lastMessage: string | null
  lastMessageAt: string | null
  unreadCount: number
  /** 거래가 PAID·SHIPPED일 때만 보낼 수 있다 (R-122) */
  writable: boolean
}

export type ChatMessage = {
  id: number
  senderId: number
  mine: boolean
  content: string
  sentAt: string
}

/** 오래된 순. hasMore면 더 이전 메시지가 있다 */
export type ChatMessagePage = { messages: ChatMessage[]; hasMore: boolean }

// ---- 이미지 ----
export type ImageUpload = { url: string }

// ---- 운영자 ----
export type AdminAuctionListItem = AuctionListItem & {
  sellerNickname: string
  buyerNickname: string | null
}

export type AdminTradeListItem = {
  tradeId: number
  auctionId: number
  auctionTitle: string
  buyerNickname: string
  sellerNickname: string
  price: number
  status: TradeStatus
  tradedAt: string
}

export type DailyStats = { date: string; tradeCount: number; tradeAmount: number; feeRevenue: number }

export type AdminStats = {
  tradeCount: number
  tradeAmount: number
  feeRevenue: number
  canceledCount: number
  daily: DailyStats[]
}
