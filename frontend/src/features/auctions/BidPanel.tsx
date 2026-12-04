import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { CircleAlert, Clock, Crown, MapPin, Sparkles, Wallet, Zap } from 'lucide-react'
import { toast } from 'sonner'
import { meQueryKey, useAuth } from '@/auth/AuthProvider'
import { LinkButton } from '@/components/layout/AppLayout'
import { Button } from '@/components/ui/button'
import { useConfirm } from '@/components/ui/dialog'
import { Card } from '@/components/ui/misc'
import { useNow } from '@/hooks/useNow'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { bidUnit, num, parseAmount, points, remaining, won } from '@/lib/format'
import type { AuctionDetail } from '@/lib/types'
import { AuctionStatusBadge } from './status'

type Props = { auction: AuctionDetail; iAmHighest: boolean; flashKey: number; extended: boolean }

const endedCopy: Record<string, string> = {
  SOLD: '낙찰로 끝난 경매예요',
  BOUGHT_NOW: '즉시구매로 끝난 경매예요',
  FAILED: '입찰 없이 끝난 경매예요',
  CANCELED: '취소된 경매예요',
}

/** 상세 화면 오른쪽 입찰 패널. 지금 상태 → 현재가 → 내 위치 → 입찰 순서로 읽힌다 */
export function BidPanel({ auction: a, iAmHighest, flashKey, extended }: Props) {
  const { me, isLoggedIn } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const now = useNow(a.status === 'ACTIVE')
  const r = remaining(a.endAt, now)
  const open = a.status === 'ACTIVE' && !r.ended

  const [input, setInput] = useState(num(a.minimumNextBid))
  const [error, setError] = useState<{ message: string; action?: { label: string; to: string } } | null>(null)

  // 다른 사람이 입찰해 최소 입찰가가 올라가면, 입력값이 그보다 낮을 때만 따라 올린다
  useEffect(() => {
    setInput((prev) => {
      const v = parseAmount(prev)
      return v === null || v < a.minimumNextBid ? num(a.minimumNextBid) : prev
    })
  }, [a.minimumNextBid])

  const amount = parseAmount(input)
  const unit = bidUnit(a.currentPrice)
  const willBuyNow = a.buyNowPrice !== null && amount !== null && amount >= a.buyNowPrice
  const needed = willBuyNow ? a.buyNowPrice! : (amount ?? 0)
  const shortOfPoints = me ? needed > me.availableBalance : false

  const afterSuccess = (boughtNow: boolean, tradeId: number | null, isExtended: boolean, highest: boolean) => {
    queryClient.invalidateQueries({ queryKey: ['auction', a.id] })
    queryClient.invalidateQueries({ queryKey: ['auto-bid', a.id] })
    queryClient.invalidateQueries({ queryKey: meQueryKey })
    queryClient.invalidateQueries({ queryKey: ['auctions'] })
    if (boughtNow) {
      toast.success('즉시구매했어요. 거래 화면에서 배송을 확인할 수 있어요')
      if (tradeId) navigate(`/trades/${tradeId}`)
      return
    }
    // 상대 자동입찰에 바로 밀리면 알림 없이 응답으로만 알 수 있다 (R-112)
    if (!highest) return toast.warning('입찰했지만 다른 사람의 자동입찰이 더 높아 바로 밀렸어요. 다시 입찰해 보세요')
    toast.success(isExtended ? '입찰했어요. 마감이 60분 늘어났어요' : '입찰했어요. 지금 최고 입찰자예요')
  }

  const handleError = (e: Error) => {
    if (!(e instanceof ApiError)) return setError({ message: e.message })
    switch (e.code) {
      case 'ADDRESS_REQUIRED':
        return setError({ message: '입찰하려면 기본 배송지가 필요해요.', action: { label: '배송지 등록', to: '/me?setup=address' } })
      case 'BALANCE_INSUFFICIENT':
        return setError({ message: '사용 가능한 포인트가 부족해요.', action: { label: '포인트 충전', to: '/me/points' } })
      case 'BID_TOO_LOW':
      case 'BID_CONFLICT':
      case 'AUCTION_CLOSED':
        queryClient.invalidateQueries({ queryKey: ['auction', a.id] })
        return setError({ message: e.message })
      default:
        return setError({ message: e.message })
    }
  }

  const bid = useMutation({
    mutationFn: (value: number) => endpoints.bids.place(a.id, value),
    onSuccess: (res) => afterSuccess(res.boughtNow, res.tradeId, res.extended, res.highest),
    onError: handleError,
  })

  const buyNow = useMutation({
    mutationFn: () => endpoints.bids.buyNow(a.id),
    onSuccess: (res) => afterSuccess(true, res.tradeId, false, true),
    onError: handleError,
  })

  const onSubmit = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (amount === null) return setError({ message: '입찰 금액을 입력해 주세요.' })
    if (amount < a.minimumNextBid) return setError({ message: `최소 ${won(a.minimumNextBid)}부터 입찰할 수 있어요.` })
    if (willBuyNow) {
      const ok = await confirm({
        title: '즉시구매가 이상이에요',
        description: `${won(amount)}은 즉시구매가 ${won(a.buyNowPrice)} 이상이라, ${won(a.buyNowPrice)}에 바로 구매돼요. 진행할까요?`,
        confirmText: `${won(a.buyNowPrice)}에 구매`,
      })
      if (!ok) return
    }
    bid.mutate(amount)
  }

  const onBuyNow = async () => {
    setError(null)
    const ok = await confirm({
      title: '즉시구매할까요?',
      description: (
        <>
          <b className="num text-ink">{won(a.buyNowPrice)}</b>에 바로 낙찰되고 경매가 끝나요. 포인트는 구매확정 전까지 묶여 있어요.
        </>
      ),
      confirmText: '즉시구매',
    })
    if (ok) buyNow.mutate()
  }

  const step = (k: number) => {
    const base = Math.max(amount ?? 0, a.minimumNextBid)
    setInput(num(base + unit * k))
    setError(null)
  }

  return (
    <Card className="p-5">
      <div className="flex items-center justify-between">
        <AuctionStatusBadge status={a.status} />
        {a.status === 'ACTIVE' && (
          <span
            className={cn(
              'num inline-flex items-center gap-1 rounded-md px-2 py-0.5 text-xs font-semibold',
              r.ended ? 'bg-subtle text-ink-soft' : r.urgent ? 'bg-warning-soft text-warning' : 'bg-subtle text-ink-soft',
            )}
          >
            <Clock className="size-3.5" aria-hidden />
            {r.ended ? '마감 처리 중' : `${r.label} 남음`}
          </span>
        )}
      </div>

      <p className="mt-4 text-[13px] text-ink-muted">{a.status === 'ACTIVE' ? '현재가' : '최종가'}</p>
      <p key={flashKey} className={cn('num -mx-1.5 rounded-lg px-1.5 text-[32px] leading-tight font-bold tracking-tight', flashKey > 0 && 'animate-flash')} aria-live="polite">
        {won(a.currentPrice)}
      </p>
      <p className="num mt-1 text-[13px] text-ink-muted">
        입찰 {a.bidCount}건{a.buyNowPrice ? ` · 즉시구매 ${won(a.buyNowPrice)}` : ''}
      </p>

      {extended && open && (
        <p className="mt-3 flex items-center gap-1.5 rounded-lg bg-warning-soft px-3 py-2 text-xs font-medium text-warning">
          <Sparkles className="size-3.5" aria-hidden />
          마감 직전 입찰로 마감이 늘어났어요
        </p>
      )}

      {!open ? (
        <div className="mt-5 rounded-xl bg-subtle px-4 py-4 text-center text-sm text-ink-soft">
          {a.status === 'ACTIVE' ? '마감됐어요. 곧 낙찰 결과가 나와요.' : endedCopy[a.status]}
        </div>
      ) : a.mine ? (
        <div className="mt-5 rounded-xl bg-accent-soft px-4 py-3.5 text-sm text-accent-ink">내가 등록한 경매예요. 입찰 현황을 실시간으로 볼 수 있어요.</div>
      ) : !isLoggedIn ? (
        <div className="mt-5">
          <LinkButton to={`/login?next=${encodeURIComponent(location.pathname)}`} variant="primary" size="lg" className="w-full">
            로그인하고 입찰하기
          </LinkButton>
        </div>
      ) : (
        <>
          {iAmHighest && (
            <div className="mt-4 rounded-xl bg-success-soft px-4 py-3.5 text-success">
              <p className="flex items-center gap-2 text-sm font-semibold">
                <Crown className="size-4" aria-hidden />
                지금 최고 입찰자예요
              </p>
              <p className="num mt-1 text-xs opacity-90">
                {won(a.currentPrice)}이 묶여 있어요. 더 높은 입찰이 오면 알림을 보내고 포인트를 바로 돌려드려요.
              </p>
            </div>
          )}

          {me && !me.address && (
            <p className="mt-4 flex items-start gap-2 rounded-lg bg-warning-soft px-3 py-2.5 text-[13px] text-warning">
              <MapPin className="mt-0.5 size-4 shrink-0" aria-hidden />
              <span>
                입찰하려면 배송지가 필요해요.{' '}
                <Link to="/me?setup=address" className="font-semibold underline">
                  배송지 등록
                </Link>
              </span>
            </p>
          )}

          <form onSubmit={onSubmit} className={cn('mt-4', iAmHighest && 'hidden')} noValidate>
            <label htmlFor="bid-amount" className="flex items-baseline justify-between text-[13px]">
              <span className="font-medium text-ink-soft">입찰 금액</span>
              <span className="num text-ink-muted">최소 {won(a.minimumNextBid)}</span>
            </label>
            <div className="relative mt-1.5">
              <input
                id="bid-amount"
                inputMode="numeric"
                autoComplete="off"
                value={input}
                onChange={(e) => {
                  const v = parseAmount(e.target.value)
                  setInput(v === null ? '' : num(v))
                  setError(null)
                }}
                aria-invalid={Boolean(error) || undefined}
                aria-describedby="bid-help"
                className={cn(
                  'num h-12 w-full rounded-xl border bg-surface pr-10 pl-4 text-lg font-semibold outline-none focus:ring-3',
                  error ? 'border-danger focus:ring-danger/15' : 'border-line-strong focus:border-accent focus:ring-accent/15',
                )}
              />
              <span className="pointer-events-none absolute top-1/2 right-4 -translate-y-1/2 text-sm text-ink-muted">원</span>
            </div>
            <div className="mt-2 grid grid-cols-3 gap-1.5">
              {[1, 5, 10].map((k) => (
                <button
                  key={k}
                  type="button"
                  onClick={() => step(k)}
                  className="num h-8 rounded-lg border border-line text-xs font-medium text-ink-soft hover:border-line-strong hover:bg-subtle"
                >
                  +{num(unit * k)}
                </button>
              ))}
            </div>

            <div id="bid-help" className="mt-3 min-h-5 text-[13px]">
              {error ? (
                <p role="alert" className="flex items-start gap-1.5 text-danger">
                  <CircleAlert className="mt-0.5 size-3.5 shrink-0" aria-hidden />
                  <span>
                    {error.message}{' '}
                    {error.action && (
                      <Link to={error.action.to} className="font-semibold underline">
                        {error.action.label}
                      </Link>
                    )}
                  </span>
                </p>
              ) : me ? (
                <p className={cn('num flex items-center gap-1.5', shortOfPoints ? 'text-danger' : 'text-ink-muted')}>
                  <Wallet className="size-3.5" aria-hidden />
                  사용 가능 {points(me.availableBalance)}
                  {shortOfPoints && (
                    <Link to="/me/points" className="font-semibold underline">
                      충전하기
                    </Link>
                  )}
                </p>
              ) : null}
            </div>

            <Button type="submit" variant="primary" size="lg" className="mt-3 w-full" loading={bid.isPending} disabled={buyNow.isPending}>
              {amount ? (willBuyNow ? `${won(a.buyNowPrice)}에 구매` : `${won(amount)} 입찰`) : '입찰하기'}
            </Button>
          </form>

          {a.buyNowPrice && (
            <Button variant="outline" className="mt-2 w-full" onClick={onBuyNow} loading={buyNow.isPending} disabled={bid.isPending}>
              <Zap className="size-4" aria-hidden />
              {won(a.buyNowPrice)}에 즉시구매
            </Button>
          )}
          <p className="mt-3 text-center text-xs leading-relaxed text-ink-muted">입찰한 포인트는 더 높은 입찰이 오면 바로 돌려받아요.</p>
        </>
      )}
    </Card>
  )
}
