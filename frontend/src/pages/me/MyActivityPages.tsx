import { Link, useSearchParams } from 'react-router-dom'
import { useInfiniteQuery } from '@tanstack/react-query'
import { Crown, Gavel, Package, Plus, TrendingDown } from 'lucide-react'
import { LinkButton } from '@/components/layout/AppLayout'
import { PagedList } from '@/components/ui/list'
import { Card, PageHeader } from '@/components/ui/misc'
import { Select } from '@/components/ui/select'
import { Tabs } from '@/components/ui/tabs'
import { priceSorts } from '@/lib/sorts'
import { AuctionImage } from '@/features/auctions/AuctionCard'
import { AuctionStatusBadge, Countdown } from '@/features/auctions/status'
import { endpoints } from '@/lib/endpoints'
import { formatDateTime, relativeTime, won } from '@/lib/format'
import type { AuctionStatus } from '@/lib/types'

/** 내 입찰: 경매별 최신 입찰 기준으로 최고 입찰 여부를 크게 보여준다 */
export function MyBidsPage() {
  const [params, setParams] = useSearchParams()
  const sorts = priceSorts('amount', 'id')
  const sort = sorts.find((s) => s.value === params.get('sort'))?.value ?? sorts[0].value
  const query = useInfiniteQuery({
    queryKey: ['my-bids', sort],
    queryFn: ({ pageParam }) => endpoints.me.bids({ sort, page: pageParam, size: 20 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  })

  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader
        title="내 입찰"
        description="입찰한 기록이에요. 밀린 경매는 다시 입찰할 수 있어요."
        actions={<Select size="sm" aria-label="정렬" className="w-36" value={sort} onChange={(e) => setParams(e.target.value === sorts[0].value ? {} : { sort: e.target.value }, { replace: true })} options={sorts} />}
      />
      <PagedList
        query={query}
        empty={{
          icon: <Gavel className="size-6" />,
          title: '아직 입찰한 경매가 없어요',
          description: '마음에 드는 물건을 찾아 첫 입찰을 해 보세요.',
          action: <LinkButton to="/" variant="primary" size="md">경매 둘러보기</LinkButton>,
        }}
      >
        {(items) => (
          <Card className="divide-y divide-line overflow-hidden">
            {items.map((b) => {
              const active = b.auctionStatus === 'ACTIVE'
              return (
                <Link key={b.bidId} to={`/auctions/${b.auctionId}`} className="flex items-center gap-3 px-4 py-3.5 hover:bg-subtle">
                  <span className="min-w-0 flex-1">
                    <span className="flex items-center gap-2">
                      <span className="truncate text-sm font-semibold text-ink">{b.auctionTitle}</span>
                      {!active && <AuctionStatusBadge status={b.auctionStatus} />}
                    </span>
                    <span className="num mt-0.5 block text-xs text-ink-muted">
                      내 입찰 {won(b.amount)} · {relativeTime(b.bidAt)}
                    </span>
                  </span>
                  <span className="text-right">
                    <span className="num block text-sm font-bold">{won(b.currentPrice)}</span>
                    {active ? (
                      b.highest ? (
                        <span className="inline-flex items-center gap-1 text-xs font-semibold text-success">
                          <Crown className="size-3.5" aria-hidden />
                          최고 입찰
                        </span>
                      ) : (
                        <span className="inline-flex items-center gap-1 text-xs font-semibold text-warning">
                          <TrendingDown className="size-3.5" aria-hidden />
                          밀렸어요
                        </span>
                      )
                    ) : (
                      <span className="text-xs text-ink-muted">{b.highest && (b.auctionStatus === 'SOLD' || b.auctionStatus === 'BOUGHT_NOW') ? '낙찰받았어요' : '종료'}</span>
                    )}
                  </span>
                </Link>
              )
            })}
          </Card>
        )}
      </PagedList>
    </div>
  )
}

const STATUS_TABS: { value: 'ALL' | AuctionStatus; label: string }[] = [
  { value: 'ALL', label: '전체' },
  { value: 'ACTIVE', label: '진행 중' },
  { value: 'SOLD', label: '낙찰' },
  { value: 'BOUGHT_NOW', label: '즉시구매' },
  { value: 'FAILED', label: '유찰' },
  { value: 'CANCELED', label: '취소' },
]

export function MyAuctionsPage() {
  const [params, setParams] = useSearchParams()
  const status = (STATUS_TABS.find((t) => t.value === params.get('status'))?.value ?? 'ALL') as 'ALL' | AuctionStatus
  const query = useInfiniteQuery({
    queryKey: ['my-auctions', status],
    queryFn: ({ pageParam }) => endpoints.me.auctions({ page: pageParam, size: 20, status: status === 'ALL' ? undefined : status }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  })

  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader
        title="내 경매"
        description="내가 등록한 경매예요."
        actions={
          <LinkButton to="/auctions/new" variant="primary" size="md">
            <Plus className="size-4" aria-hidden />
            판매하기
          </LinkButton>
        }
      />
      <Tabs items={STATUS_TABS} value={status} onChange={(v) => setParams(v === 'ALL' ? {} : { status: v }, { replace: true })} className="mb-4" />
      <PagedList
        query={query}
        empty={{
          icon: <Package className="size-6" />,
          title: status === 'ALL' ? '아직 등록한 경매가 없어요' : '이 상태의 경매가 없어요',
          description: '안 쓰는 물건을 올리고 입찰을 받아 보세요.',
          action: <LinkButton to="/auctions/new" variant="primary" size="md">경매 등록하기</LinkButton>,
        }}
      >
        {(items) => (
          <Card className="divide-y divide-line overflow-hidden">
            {items.map((a) => (
              <Link key={a.id} to={`/auctions/${a.id}`} className="flex items-center gap-3 px-4 py-3 hover:bg-subtle">
                <AuctionImage src={a.thumbnailUrl} alt={a.title} className="size-14 shrink-0 rounded-lg" />
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-semibold">{a.title}</span>
                  <span className="mt-1 flex items-center gap-2 text-xs text-ink-muted">
                    {a.status === 'ACTIVE' ? <Countdown endAt={a.endAt} variant="inline" /> : <AuctionStatusBadge status={a.status} />}
                    <span>입찰 {a.bidCount}건</span>
                  </span>
                </span>
                <span className="text-right">
                  <span className="num block text-sm font-bold">{won(a.currentPrice)}</span>
                  <span className="block text-xs text-ink-muted">{formatDateTime(a.endAt)} 마감</span>
                </span>
              </Link>
            ))}
          </Card>
        )}
      </PagedList>
    </div>
  )
}
