import { Ban, BotOff, CircleCheck, CircleX, Clock, Crown, HandCoins, TrendingUp, Truck, type LucideIcon } from 'lucide-react'
import type { Notification, NotificationType } from '@/lib/types'

type Meta = { icon: LucideIcon; tone: 'accent' | 'success' | 'warning' | 'danger' | 'neutral' }

export const notificationMeta: Record<NotificationType, Meta> = {
  OUTBID: { icon: TrendingUp, tone: 'warning' },
  AUCTION_WON: { icon: Crown, tone: 'success' },
  AUCTION_SOLD: { icon: HandCoins, tone: 'success' },
  AUCTION_FAILED: { icon: CircleX, tone: 'neutral' },
  AUCTION_CANCELED: { icon: Ban, tone: 'danger' },
  SHIPPED: { icon: Truck, tone: 'accent' },
  CONFIRM_SOON: { icon: Clock, tone: 'warning' },
  TRADE_CANCELED: { icon: CircleCheck, tone: 'danger' },
  AUTO_BID_FAILED: { icon: BotOff, tone: 'warning' },
}

/** 알림 화면의 유형 필터 (R-133) */
export const notificationTypeLabels: Record<NotificationType, string> = {
  OUTBID: '상위 입찰',
  AUCTION_WON: '낙찰',
  AUCTION_SOLD: '판매 성공',
  AUCTION_FAILED: '유찰',
  AUCTION_CANCELED: '경매 취소',
  SHIPPED: '발송',
  CONFIRM_SOON: '구매확정 예정',
  TRADE_CANCELED: '거래 취소',
  AUTO_BID_FAILED: '자동입찰 실패',
}

export function notificationLink(n: Notification): string | null {
  if (n.refType === 'AUCTION' && n.refId) return `/auctions/${n.refId}`
  if (n.refType === 'TRADE' && n.refId) return `/trades/${n.refId}`
  return null
}

export const toneClass: Record<Meta['tone'], string> = {
  accent: 'bg-accent-soft text-accent-ink',
  success: 'bg-success-soft text-success',
  warning: 'bg-warning-soft text-warning',
  danger: 'bg-danger-soft text-danger',
  neutral: 'bg-subtle text-ink-soft',
}
