import { Clock } from 'lucide-react'
import { Badge } from '@/components/ui/misc'
import { useNow } from '@/hooks/useNow'
import { cn } from '@/lib/cn'
import { remaining } from '@/lib/format'
import type { AuctionStatus, TradeStatus } from '@/lib/types'

const auctionStatus: Record<AuctionStatus, { label: string; tone: 'success' | 'accent' | 'neutral' | 'danger' }> = {
  ACTIVE: { label: '진행 중', tone: 'success' },
  SOLD: { label: '낙찰', tone: 'accent' },
  BOUGHT_NOW: { label: '즉시구매', tone: 'accent' },
  FAILED: { label: '유찰', tone: 'neutral' },
  CANCELED: { label: '취소', tone: 'danger' },
}

export function AuctionStatusBadge({ status }: { status: AuctionStatus }) {
  const s = auctionStatus[status]
  return <Badge tone={s.tone}>{s.label}</Badge>
}

const tradeStatus: Record<TradeStatus, { label: string; tone: 'warning' | 'accent' | 'success' | 'danger' }> = {
  PAID: { label: '배송 대기', tone: 'warning' },
  SHIPPED: { label: '배송 중', tone: 'accent' },
  CONFIRMED: { label: '구매확정', tone: 'success' },
  CANCELED: { label: '거래 취소', tone: 'danger' },
}

export function TradeStatusBadge({ status }: { status: TradeStatus }) {
  const s = tradeStatus[status]
  return <Badge tone={s.tone}>{s.label}</Badge>
}

/**
 * 남은 시간. 1시간 넘게 남으면 분 단위로만, 그 안이면 매초 갱신한다. 10분 이내면 주황색
 * variant=badge는 카드 위, inline은 문장 안
 */
export function Countdown({ endAt, status = 'ACTIVE', variant = 'badge', className }: { endAt: string; status?: AuctionStatus; variant?: 'badge' | 'inline'; className?: string }) {
  const active = status === 'ACTIVE'
  const now = useNow(active)
  const r = remaining(endAt, now)

  if (!active) return null
  const text = r.ended ? '마감 처리 중' : `${r.label} 남음`

  if (variant === 'inline') {
    return (
      <span className={cn('num', r.urgent ? 'font-semibold text-warning' : 'text-ink-soft', className)} aria-live="off">
        {text}
      </span>
    )
  }
  return (
    <Badge tone={r.ended ? 'neutral' : r.urgent ? 'warning' : 'neutral'} className={cn('num', className)}>
      <Clock className="size-3" aria-hidden />
      {text}
    </Badge>
  )
}
