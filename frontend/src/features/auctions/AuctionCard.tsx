import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ImageOff, Zap } from 'lucide-react'
import { Skeleton } from '@/components/ui/misc'
import { won } from '@/lib/format'
import type { AuctionListItem } from '@/lib/types'
import { AuctionStatusBadge, Countdown } from './status'

export function AuctionImage({ src, alt, className }: { src: string | null | undefined; alt: string; className?: string }) {
  const [failed, setFailed] = useState(false)
  if (!src || failed) {
    return (
      <div className={`grid place-items-center bg-subtle text-ink-muted ${className ?? ''}`}>
        <ImageOff className="size-6" aria-hidden />
        <span className="sr-only">{alt} 이미지 없음</span>
      </div>
    )
  }
  return <img src={src} alt={alt} loading="lazy" onError={() => setFailed(true)} className={`bg-subtle object-cover ${className ?? ''}`} />
}

export function AuctionCard({ auction }: { auction: AuctionListItem }) {
  const active = auction.status === 'ACTIVE'
  return (
    <Link
      to={`/auctions/${auction.id}`}
      className="group flex flex-col overflow-hidden rounded-card border border-line bg-surface transition-all hover:-translate-y-0.5 hover:border-line-strong hover:shadow-pop focus-visible:-translate-y-0.5"
    >
      <div className="relative">
        <AuctionImage src={auction.thumbnailUrl} alt={auction.title} className="aspect-[4/3] w-full transition-transform duration-300 group-hover:scale-[1.02]" />
        <div className="absolute top-2.5 left-2.5 flex gap-1.5">
          {active ? <Countdown endAt={auction.endAt} className="bg-surface/95 shadow-sm backdrop-blur" /> : <AuctionStatusBadge status={auction.status} />}
        </div>
      </div>
      <div className="flex flex-1 flex-col p-4">
        <p className="text-xs text-ink-muted">{auction.categoryName}</p>
        <h3 className="mt-0.5 line-clamp-2 min-h-[2.6em] text-[15px] leading-snug font-semibold text-ink">{auction.title}</h3>
        <div className="mt-3 flex items-end justify-between gap-2">
          <div>
            <p className="text-[11px] text-ink-muted">{active ? '현재가' : '최종가'}</p>
            <p className="num text-lg leading-tight font-bold text-ink">{won(auction.currentPrice)}</p>
          </div>
          <p className="num pb-0.5 text-xs text-ink-muted">입찰 {auction.bidCount}</p>
        </div>
        {auction.buyNowPrice && active && (
          <p className="num mt-2 flex items-center gap-1 text-xs text-accent-ink">
            <Zap className="size-3.5" aria-hidden />
            즉시구매 {won(auction.buyNowPrice)}
          </p>
        )}
      </div>
    </Link>
  )
}

export function AuctionCardSkeleton() {
  return (
    <div className="overflow-hidden rounded-card border border-line bg-surface">
      <Skeleton className="aspect-[4/3] w-full rounded-none" />
      <div className="space-y-2 p-4">
        <Skeleton className="h-3 w-16" />
        <Skeleton className="h-4 w-full" />
        <Skeleton className="h-4 w-2/3" />
        <Skeleton className="mt-3 h-6 w-28" />
      </div>
    </div>
  )
}
