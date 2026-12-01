import { Ban, CircleCheck, CircleX, Clock, Crown, HandCoins, TrendingUp, Truck, type LucideIcon } from 'lucide-react'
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
