import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { ArrowDownLeft, ArrowUpRight, Lock, LockOpen, ReceiptText, Wallet } from 'lucide-react'
import { toast } from 'sonner'
import { meQueryKey, useAuth } from '@/auth/AuthProvider'
import { LoadMore } from '@/components/ui/list'
import { Button } from '@/components/ui/button'
import { Card, EmptyState, PageHeader, Skeleton, Stat } from '@/components/ui/misc'
import { Segmented } from '@/components/ui/tabs'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { formatDateTime, num, parseAmount, points } from '@/lib/format'
import type { BalanceHistory, BalanceHistoryType } from '@/lib/types'

const MAX_CHARGE = 1_000_000
const PRESETS = [10_000, 50_000, 100_000, 500_000]

const typeMeta: Record<BalanceHistoryType, { label: string; icon: typeof Wallet; tone: string; sign: '+' | '-' | '' }> = {
  CHARGE: { label: '충전', icon: ArrowDownLeft, tone: 'bg-success-soft text-success', sign: '+' },
  BID_LOCK: { label: '입찰로 묶임', icon: Lock, tone: 'bg-warning-soft text-warning', sign: '' },
  BID_UNLOCK: { label: '입찰 해제', icon: LockOpen, tone: 'bg-accent-soft text-accent-ink', sign: '' },
  PURCHASE: { label: '구매 확정 결제', icon: ArrowUpRight, tone: 'bg-subtle text-ink-soft', sign: '-' },
  REFUND: { label: '환불', icon: ArrowDownLeft, tone: 'bg-success-soft text-success', sign: '+' },
  SETTLE: { label: '판매 정산', icon: ArrowDownLeft, tone: 'bg-success-soft text-success', sign: '+' },
}

/** 유형 필터 (R-134). 자주 보는 것만 앞에 두고 나머지는 '전체'에서 본다 */
const FILTERS: { value: 'ALL' | BalanceHistoryType; label: string }[] = [
  { value: 'ALL', label: '전체' },
  { value: 'CHARGE', label: '충전' },
  { value: 'BID_LOCK', label: '묶임' },
  { value: 'BID_UNLOCK', label: '해제' },
  { value: 'PURCHASE', label: '결제' },
  { value: 'SETTLE', label: '정산' },
  { value: 'REFUND', label: '환불' },
]

export function PointsPage() {
  const { me } = useAuth()
  const [filter, setFilter] = useState<'ALL' | BalanceHistoryType>('ALL')
  const type = filter === 'ALL' ? undefined : filter
  const history = useInfiniteQuery({
    queryKey: ['balance-histories', filter],
    queryFn: ({ pageParam }) => endpoints.me.balanceHistories({ type, page: pageParam, size: 20 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  })
  const rows = history.data?.pages.flatMap((p) => p.content) ?? []

  if (!me) return null
  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader title="포인트" description="가상 포인트예요. 실제 돈은 오가지 않아요." />
      <div className="mb-6 grid grid-cols-2 gap-3">
        <Stat label="사용 가능" value={points(me.availableBalance)} sub="입찰·즉시구매에 쓸 수 있어요" className="bg-accent-soft [&_p:nth-child(2)]:text-accent-ink" />
        <Stat label="묶인 포인트" value={points(me.lockedBalance)} sub="최고 입찰 중이거나 구매확정 전" />
      </div>
      <ChargeCard />
      <div className="mt-8 mb-3 flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-base font-bold">변동 내역</h2>
        <Segmented items={FILTERS} value={filter} onChange={setFilter} className="scrollbar-none max-w-full overflow-x-auto" />
      </div>
      <Card className="overflow-hidden">
        {history.isPending ? (
          <div className="space-y-3 p-4">
            {Array.from({ length: 4 }, (_, i) => (
              <Skeleton key={i} className="h-12" />
            ))}
          </div>
        ) : rows.length === 0 ? (
          <EmptyState
            icon={<ReceiptText className="size-6" />}
            title={type ? `${typeMeta[type].label} 내역이 없어요` : '아직 변동 내역이 없어요'}
            description={type ? '다른 유형을 골라 보세요.' : '충전하거나 입찰하면 여기에 기록돼요.'}
          />
        ) : (
          <ul className="divide-y divide-line">
            {rows.map((h) => (
              <HistoryRow key={h.id} h={h} />
            ))}
          </ul>
        )}
      </Card>
      <LoadMore hasNext={history.hasNextPage} loading={history.isFetchingNextPage} onLoad={() => history.fetchNextPage()} />
    </div>
  )
}

function HistoryRow({ h }: { h: BalanceHistory }) {
  const m = typeMeta[h.type]
  const Icon = m.icon
  const link = h.refType === 'AUCTION' ? `/auctions/${h.refId}` : h.refType === 'TRADE' ? `/trades/${h.refId}` : null
  const body = (
    <>
      <span className={cn('grid size-9 shrink-0 place-items-center rounded-full', m.tone)}>
        <Icon className="size-4" aria-hidden />
      </span>
      <span className="min-w-0 flex-1">
        <span className="block text-sm font-medium text-ink">{m.label}</span>
        <span className="block text-xs text-ink-muted">{formatDateTime(h.createdAt)}</span>
      </span>
      <span className="text-right">
        <span className={cn('num block text-sm font-bold', m.sign === '+' ? 'text-success' : 'text-ink')}>
          {m.sign}
          {num(h.amount)}P
        </span>
        <span className="num block text-xs text-ink-muted">
          잔액 {num(h.availableAfter)} · 묶임 {num(h.lockedAfter)}
        </span>
      </span>
    </>
  )
  return (
    <li>
      {link ? (
        <Link to={link} className="flex items-center gap-3 px-4 py-3 hover:bg-subtle">
          {body}
        </Link>
      ) : (
        <div className="flex items-center gap-3 px-4 py-3">{body}</div>
      )}
    </li>
  )
}

function ChargeCard() {
  const queryClient = useQueryClient()
  const [input, setInput] = useState('')
  const [error, setError] = useState<string | null>(null)
  const amount = parseAmount(input)

  const charge = useMutation({
    mutationFn: (value: number) => endpoints.me.charge(value),
    onSuccess: (_, value) => {
      toast.success(`${points(value)} 충전했어요`)
      setInput('')
      queryClient.invalidateQueries({ queryKey: meQueryKey })
      queryClient.invalidateQueries({ queryKey: ['balance-histories'] })
    },
    onError: (e) => setError(e instanceof ApiError ? e.message : '충전하지 못했어요.'),
  })

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!amount || amount < 1) return setError('충전할 금액을 입력해 주세요.')
    if (amount > MAX_CHARGE) return setError(`한 번에 ${points(MAX_CHARGE)}까지 충전할 수 있어요.`)
    charge.mutate(amount)
  }

  return (
    <Card className="p-5 sm:p-6">
      <h2 className="text-base font-bold">포인트 충전</h2>
      <p className="mt-1 text-[13px] text-ink-muted">시연용 충전이에요. 한 번에 최대 {points(MAX_CHARGE)}까지 충전할 수 있어요.</p>
      <form onSubmit={onSubmit} className="mt-4" noValidate>
        <div className="flex flex-wrap gap-1.5">
          {PRESETS.map((p) => (
            <button
              key={p}
              type="button"
              onClick={() => {
                setInput(num(Math.min(MAX_CHARGE, (amount ?? 0) + p)))
                setError(null)
              }}
              className="num h-9 rounded-lg border border-line-strong px-3 text-sm font-medium text-ink-soft hover:bg-subtle"
            >
              +{num(p)}
            </button>
          ))}
        </div>
        <div className="mt-3 flex gap-2">
          <div className="relative flex-1">
            <input
              aria-label="충전 금액"
              inputMode="numeric"
              value={input}
              placeholder="0"
              onChange={(e) => {
                const v = parseAmount(e.target.value)
                setInput(v === null ? '' : num(v))
                setError(null)
              }}
              aria-invalid={Boolean(error) || undefined}
              className={cn(
                'num h-12 w-full rounded-xl border bg-surface pr-9 pl-4 text-lg font-semibold outline-none focus:ring-3',
                error ? 'border-danger focus:ring-danger/15' : 'border-line-strong focus:border-accent focus:ring-accent/15',
              )}
            />
            <span className="pointer-events-none absolute top-1/2 right-4 -translate-y-1/2 text-sm text-ink-muted">P</span>
          </div>
          <Button type="submit" variant="primary" size="lg" loading={charge.isPending}>
            충전하기
          </Button>
        </div>
        {error && (
          <p role="alert" className="mt-2 text-[13px] text-danger">
            {error}
          </p>
        )}
      </form>
    </Card>
  )
}
