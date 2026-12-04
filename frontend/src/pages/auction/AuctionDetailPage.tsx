import { useEffect, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Crown, Info, Pencil, ShieldAlert, Trash2, UserRound } from 'lucide-react'
import { toast } from 'sonner'
import { meQueryKey, useAuth } from '@/auth/AuthProvider'
import { FullPageSpinner } from '@/auth/guards'
import { LinkButton } from '@/components/layout/AppLayout'
import { Button } from '@/components/ui/button'
import { useConfirm } from '@/components/ui/dialog'
import { Card, EmptyState } from '@/components/ui/misc'
import { AuctionImage } from '@/features/auctions/AuctionCard'
import { AutoBidCard } from '@/features/auctions/AutoBidCard'
import { BidPanel } from '@/features/auctions/BidPanel'
import { AuctionStatusBadge } from '@/features/auctions/status'
import { useAuctionLive } from '@/features/auctions/useAuctionLive'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { formatDateTime, relativeTime, won } from '@/lib/format'

export function AuctionDetailPage() {
  const { id } = useParams()
  const auctionId = Number(id)
  const { me, isAdmin, isLoggedIn } = useAuth()

  const auction = useQuery({
    queryKey: ['auction', auctionId],
    queryFn: () => endpoints.auctions.get(auctionId),
    enabled: Number.isFinite(auctionId),
  })

  const bids = useInfiniteQuery({
    queryKey: ['auction', auctionId, 'bids', me?.id ?? 0],
    queryFn: ({ pageParam }) => endpoints.bids.history(auctionId, { page: pageParam, size: 10 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
    enabled: auction.isSuccess,
  })

  const live = useAuctionLive(auctionId, auction.data?.status === 'ACTIVE')

  if (auction.isPending) return <FullPageSpinner />
  if (auction.isError) {
    const notFound = auction.error instanceof ApiError && auction.error.status === 404
    return (
      <EmptyState
        className="py-24"
        title={notFound ? '경매를 찾을 수 없어요' : '경매를 불러오지 못했어요'}
        description={notFound ? '삭제됐거나 주소가 잘못됐어요.' : auction.error.message}
        action={<LinkButton to="/" variant="primary" size="md">경매 둘러보기</LinkButton>}
      />
    )
  }

  const a = auction.data
  const history = bids.data?.pages.flatMap((p) => p.content) ?? []
  const iAmHighest = history[0]?.mine === true && a.bidCount > 0

  return (
    <div>
      <Link to="/" className="mb-4 inline-flex items-center gap-1 text-sm text-ink-muted hover:text-ink">
        <ArrowLeft className="size-4" aria-hidden />
        목록으로
      </Link>

      <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_380px] lg:gap-8">
        <div className="min-w-0">
          <Gallery images={a.imageUrls} title={a.title} />
          <div className="mt-6">
            <div className="flex flex-wrap items-center gap-2 text-sm text-ink-muted">
              <Link to={`/?category=${a.category.id}`} className="font-medium text-accent hover:underline">
                {a.category.name}
              </Link>
              <span aria-hidden>·</span>
              <span className="inline-flex items-center gap-1">
                <UserRound className="size-3.5" aria-hidden />
                {a.sellerNickname}
              </span>
              <AuctionStatusBadge status={a.status} />
              {a.mine && <span className="rounded-md bg-accent-soft px-2 py-0.5 text-xs font-medium text-accent-ink">내 경매</span>}
            </div>
            <h1 className="mt-2 text-2xl leading-snug font-bold tracking-tight sm:text-[28px]">{a.title}</h1>
          </div>
        </div>

        <div className="lg:col-start-2 lg:row-span-2 lg:row-start-1">
          <div className="space-y-4 lg:sticky lg:top-24">
            <BidPanel auction={a} iAmHighest={iAmHighest} flashKey={live.flashKey} extended={live.lastExtended} />
            {isLoggedIn && !a.mine && a.status === 'ACTIVE' && <AutoBidCard auction={a} liveKey={live.flashKey} />}
            {a.mine && <SellerActions auctionId={a.id} editable={a.status === 'ACTIVE' && a.bidCount === 0} />}
            {isAdmin && !a.mine && <AdminActions auctionId={a.id} active={a.status === 'ACTIVE'} />}
          </div>
        </div>

        <div className="min-w-0 space-y-6 lg:col-start-1">
          <section>
            <h2 className="mb-3 text-base font-bold">상품 설명</h2>
            <p className="text-[15px] leading-relaxed whitespace-pre-wrap text-ink-soft">{a.description}</p>
          </section>

          <section>
            <h2 className="mb-3 text-base font-bold">경매 정보</h2>
            <dl className="grid grid-cols-1 gap-px overflow-hidden rounded-xl border border-line bg-line sm:grid-cols-2">
              <InfoRow label="시작가" value={won(a.startPrice)} />
              <InfoRow label="즉시구매가" value={a.buyNowPrice ? won(a.buyNowPrice) : '없음'} />
              <InfoRow label="시작" value={formatDateTime(a.startAt)} />
              <InfoRow label="마감" value={formatDateTime(a.endAt)} />
              <InfoRow label="입찰" value={`${a.bidCount}건`} />
              <InfoRow label="마감 연장" value={a.extendCount > 0 ? `${a.extendCount}회 연장됨` : '없음'} />
            </dl>
            <p className="mt-3 flex items-start gap-1.5 text-xs leading-relaxed text-ink-muted">
              <Info className="mt-0.5 size-3.5 shrink-0" aria-hidden />
              마감 30분 안에 입찰이 들어오면 마감이 60분 늘어나요(자동입찰도 같아요). 낙찰되면 거래가 만들어지고, 판매자가 3일 안에 송장을 입력해요.
            </p>
          </section>

          <section>
            <div className="mb-3 flex items-center justify-between">
              <h2 className="text-base font-bold">입찰 내역</h2>
              <span className="num text-sm text-ink-muted">{a.bidCount}건</span>
            </div>
            <Card className="overflow-hidden">
              {bids.isPending ? (
                <p className="px-4 py-6 text-center text-sm text-ink-muted">불러오는 중…</p>
              ) : history.length === 0 ? (
                <p className="px-4 py-8 text-center text-sm text-ink-muted">아직 입찰이 없어요. 첫 입찰자가 되어 보세요.</p>
              ) : (
                <ol className="divide-y divide-line">
                  {history.map((b, i) => (
                    <li
                      key={`${b.bidAt}-${b.amount}`}
                      className={cn('flex animate-slide-in items-center justify-between px-4 py-3 text-sm', b.mine && 'bg-accent-soft/50')}
                    >
                      <span className="flex items-center gap-2">
                        {i === 0 && a.bidCount > 0 && <Crown className="size-4 text-warning" aria-label="최고가" />}
                        <span className={cn('num font-semibold', i === 0 ? 'text-ink' : 'text-ink-soft')}>{won(b.amount)}</span>
                        {b.mine && <span className="rounded bg-accent px-1.5 py-px text-[11px] font-semibold text-white">나</span>}
                      </span>
                      <time className="text-xs text-ink-muted" dateTime={b.bidAt} title={formatDateTime(b.bidAt)}>
                        {relativeTime(b.bidAt)}
                      </time>
                    </li>
                  ))}
                </ol>
              )}
              {bids.hasNextPage && (
                <button
                  type="button"
                  onClick={() => bids.fetchNextPage()}
                  className="w-full border-t border-line py-2.5 text-sm font-medium text-ink-soft hover:bg-subtle"
                >
                  {bids.isFetchingNextPage ? '불러오는 중…' : '더 보기'}
                </button>
              )}
            </Card>
            <p className="mt-2 text-xs text-ink-muted">입찰자는 공개되지 않아요. 금액과 시각만 보여요.</p>
          </section>
        </div>
      </div>
    </div>
  )
}

function InfoRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between bg-surface px-4 py-3 text-sm">
      <dt className="text-ink-muted">{label}</dt>
      <dd className="num font-medium text-ink">{value}</dd>
    </div>
  )
}

function Gallery({ images, title }: { images: string[]; title: string }) {
  const [index, setIndex] = useState(0)
  useEffect(() => setIndex(0), [images])
  return (
    <div>
      <div className="overflow-hidden rounded-card border border-line bg-surface">
        <AuctionImage src={images[index]} alt={`${title} 사진 ${index + 1}`} className="aspect-[4/3] w-full sm:aspect-[16/11]" />
      </div>
      {images.length > 1 && (
        <div className="mt-3 flex gap-2 scrollbar-none overflow-x-auto pb-1">
          {images.map((src, i) => (
            <button
              key={src + i}
              type="button"
              onClick={() => setIndex(i)}
              aria-label={`사진 ${i + 1} 보기`}
              aria-current={i === index}
              className={cn(
                'size-16 shrink-0 overflow-hidden rounded-lg border-2 transition-opacity',
                i === index ? 'border-accent' : 'border-transparent opacity-70 hover:opacity-100',
              )}
            >
              <AuctionImage src={src} alt="" className="size-full" />
            </button>
          ))}
        </div>
      )}
    </div>
  )
}

function SellerActions({ auctionId, editable }: { auctionId: number; editable: boolean }) {
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const cancel = useMutation({
    mutationFn: () => endpoints.auctions.cancel(auctionId),
    onSuccess: () => {
      toast.success('경매를 취소했어요')
      queryClient.invalidateQueries({ queryKey: ['auction', auctionId] })
      queryClient.invalidateQueries({ queryKey: ['auctions'] })
    },
    onError: (e) => toast.error(e.message),
  })

  return (
    <Card className="p-4">
      <p className="text-sm font-semibold">판매자 메뉴</p>
      {editable ? (
        <>
          <p className="mt-1 text-xs text-ink-muted">입찰이 들어오기 전까지만 수정하거나 취소할 수 있어요.</p>
          <div className="mt-3 flex gap-2">
            <LinkButton to={`/auctions/${auctionId}/edit`} variant="outline" size="md" className="flex-1">
              <Pencil className="size-4" aria-hidden />
              수정
            </LinkButton>
            <Button
              variant="ghost"
              className="flex-1 text-danger hover:bg-danger-soft hover:text-danger"
              loading={cancel.isPending}
              onClick={async () => {
                const ok = await confirm({
                  title: '경매를 취소할까요?',
                  description: '취소한 경매는 다시 열 수 없어요.',
                  confirmText: '경매 취소',
                  cancelText: '그대로 두기',
                  tone: 'danger',
                })
                if (ok) cancel.mutate()
              }}
            >
              <Trash2 className="size-4" aria-hidden />
              경매 취소
            </Button>
          </div>
        </>
      ) : (
        <p className="mt-1 text-xs text-ink-muted">입찰이 있거나 끝난 경매는 수정하거나 취소할 수 없어요.</p>
      )}
    </Card>
  )
}

function AdminActions({ auctionId, active }: { auctionId: number; active: boolean }) {
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const navigate = useNavigate()
  const cancel = useMutation({
    mutationFn: () => endpoints.auctions.adminCancel(auctionId),
    onSuccess: () => {
      toast.success('경매를 강제 취소했어요. 최고 입찰자의 포인트가 풀렸어요')
      queryClient.invalidateQueries({ queryKey: ['auction', auctionId] })
      queryClient.invalidateQueries({ queryKey: meQueryKey })
    },
    onError: (e) => toast.error(e.message),
  })

  return (
    <Card className="border-warning/40 p-4">
      <p className="flex items-center gap-1.5 text-sm font-semibold text-warning">
        <ShieldAlert className="size-4" aria-hidden />
        운영자 메뉴
      </p>
      <div className="mt-3 flex gap-2">
        <Button variant="outline" className="flex-1" onClick={() => navigate(`/admin?auction=${auctionId}`)}>
          실제 입찰자 보기
        </Button>
        {active && (
          <Button
            variant="danger"
            className="flex-1"
            loading={cancel.isPending}
            onClick={async () => {
              const ok = await confirm({
                title: '이 경매를 강제 취소할까요?',
                description: '최고 입찰자의 묶인 포인트가 풀리고, 판매자와 최고 입찰자에게 알림이 가요. 마감 시각이 지난 경매는 취소할 수 없어요.',
                confirmText: '강제 취소',
                tone: 'danger',
              })
              if (ok) cancel.mutate()
            }}
          >
            강제 취소
          </Button>
        )}
      </div>
    </Card>
  )
}

