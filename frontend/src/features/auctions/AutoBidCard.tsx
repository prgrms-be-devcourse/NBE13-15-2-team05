import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bot, CircleAlert, Info } from 'lucide-react'
import { toast } from 'sonner'
import { meQueryKey, useAuth } from '@/auth/AuthProvider'
import { Button } from '@/components/ui/button'
import { useConfirm } from '@/components/ui/dialog'
import { Card } from '@/components/ui/misc'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { num, parseAmount, points, won } from '@/lib/format'
import type { AuctionDetail, AutoBid, AutoBidStatus } from '@/lib/types'

export const autoBidKey = (auctionId: number) => ['auto-bid', auctionId] as const

/** 끝난 자동입찰을 다시 볼 때의 안내. ENDED는 경매가 끝난 것이라 따로 말하지 않는다 */
const stoppedCopy: Partial<Record<AutoBidStatus, { text: string; tone: 'warning' | 'neutral' }>> = {
  EXHAUSTED: { text: '다른 입찰이 최대 금액에 닿아 자동입찰이 멈췄어요. 더 높은 금액으로 다시 걸 수 있어요.', tone: 'warning' },
  FAILED: { text: '대신 입찰할 포인트가 모자라 자동입찰이 멈췄어요.', tone: 'warning' },
  CANCELED: { text: '자동입찰을 취소했어요. 이미 한 입찰은 그대로예요.', tone: 'neutral' },
}

/**
 * 자동입찰 (R-100 ~ R-113). 최대 금액만 정해 두면 밀릴 때마다 최소 단위만큼 올려 대신 입찰한다.
 * 최대 금액은 나만 보고, 포인트는 그때그때 최고 입찰 금액만 묶인다 (R-107, R-110)
 */
export function AutoBidCard({ auction: a, liveKey }: { auction: AuctionDetail; liveKey: number }) {
  const { me } = useAuth()
  const queryClient = useQueryClient()
  const confirm = useConfirm()

  const current = useQuery({
    queryKey: autoBidKey(a.id),
    queryFn: async (): Promise<AutoBid | null> => {
      try {
        return await endpoints.autoBids.get(a.id)
      } catch (e) {
        if (e instanceof ApiError && e.code === 'AUTO_BID_NOT_FOUND') return null // 건 적 없음
        throw e
      }
    },
  })

  // 다른 사람 입찰로 현재가가 바뀌면 내 자동입찰이 멈췄을 수 있다
  useEffect(() => {
    if (liveKey > 0) queryClient.invalidateQueries({ queryKey: autoBidKey(a.id) })
  }, [liveKey, a.id, queryClient])

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: autoBidKey(a.id) })
    queryClient.invalidateQueries({ queryKey: ['auction', a.id] })
    queryClient.invalidateQueries({ queryKey: meQueryKey })
  }

  const cancel = useMutation({
    mutationFn: () => endpoints.autoBids.cancel(a.id),
    onSuccess: () => {
      toast.success('자동입찰을 취소했어요. 이미 한 입찰은 남아 있어요')
      refresh()
    },
    onError: (e) => toast.error(e.message),
  })

  if (current.isPending) return <Card className="h-28 animate-pulse" />
  const auto = current.data ?? null
  const active = auto?.status === 'ACTIVE'

  return (
    <Card className="p-5">
      <div className="flex items-center justify-between">
        <h2 className="flex items-center gap-1.5 text-sm font-bold">
          <Bot className="size-4 text-accent" aria-hidden />
          자동입찰
        </h2>
        {active && <span className="rounded-md bg-accent-soft px-2 py-0.5 text-xs font-semibold text-accent-ink">켜짐</span>}
      </div>

      {active ? (
        <>
          <p className="mt-3 text-sm text-ink-soft">
            최대 <b className="num text-ink">{won(auto.maxAmount)}</b>까지 자동으로 입찰하고 있어요.
          </p>
          <p className="mt-1 text-xs leading-relaxed text-ink-muted">다른 사람이 입찰하면 최소 단위만큼 올려 대신 입찰해요. 최대 금액은 나만 봐요.</p>
          <Button
            variant="ghost"
            size="sm"
            className="mt-3 w-full text-danger hover:bg-danger-soft hover:text-danger"
            loading={cancel.isPending}
            onClick={async () => {
              const ok = await confirm({
                title: '자동입찰을 끌까요?',
                description: '이미 한 입찰은 취소되지 않아요. 금액을 바꾸려면 끄고 다시 걸면 돼요.',
                confirmText: '자동입찰 끄기',
                cancelText: '그대로 두기',
                tone: 'danger',
              })
              if (ok) cancel.mutate()
            }}
          >
            자동입찰 끄기
          </Button>
        </>
      ) : (
        <>
          {auto && stoppedCopy[auto.status] && (
            <p className={cn('mt-3 rounded-lg px-3 py-2 text-[13px]', stoppedCopy[auto.status]!.tone === 'warning' ? 'bg-warning-soft text-warning' : 'bg-subtle text-ink-soft')}>
              {stoppedCopy[auto.status]!.text}
              {auto.status === 'FAILED' && (
                <>
                  {' '}
                  <Link to="/me/points" className="font-semibold underline">
                    충전하기
                  </Link>
                </>
              )}
            </p>
          )}
          <AutoBidForm auction={a} available={me?.availableBalance ?? 0} onDone={refresh} />
        </>
      )}
    </Card>
  )
}

function AutoBidForm({ auction: a, available, onDone }: { auction: AuctionDetail; available: number; onDone: () => void }) {
  const [input, setInput] = useState('')
  const [error, setError] = useState<{ message: string; link?: { label: string; to: string } } | null>(null)
  const max = parseAmount(input)

  const register = useMutation({
    mutationFn: (value: number) => endpoints.autoBids.register(a.id, value),
    onSuccess: (res) => {
      setInput('')
      onDone()
      if (!res.bid) return toast.success('자동입찰을 걸었어요. 밀리면 대신 입찰할게요')
      if (res.bid.highest) return toast.success(`자동입찰을 걸고 ${won(res.bid.amount)}에 입찰했어요. 지금 최고 입찰자예요`)
      toast.warning('자동입찰을 걸었지만 다른 사람의 자동입찰이 더 높아 바로 밀렸어요')
    },
    onError: (e) => {
      if (!(e instanceof ApiError)) return setError({ message: e.message })
      if (e.code === 'ADDRESS_REQUIRED') return setError({ message: '자동입찰도 기본 배송지가 필요해요.', link: { label: '배송지 등록', to: '/me?setup=address' } })
      if (e.code === 'BALANCE_INSUFFICIENT') return setError({ message: '첫 입찰에 쓸 포인트가 부족해요.', link: { label: '포인트 충전', to: '/me/points' } })
      setError({ message: e.message })
    },
  })

  // 서버 검사(R-102)와 같은 조건을 먼저 본다
  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (max === null) return setError({ message: '최대 금액을 입력해 주세요.' })
    if (max % 100 !== 0) return setError({ message: '100원 단위로 입력해 주세요.' })
    if (max < a.minimumNextBid) return setError({ message: `최소 입찰가 ${won(a.minimumNextBid)} 이상으로 정해 주세요.` })
    if (a.buyNowPrice !== null && max >= a.buyNowPrice) return setError({ message: `즉시구매가 ${won(a.buyNowPrice)}보다 낮게 정해 주세요. 그 금액이면 즉시구매가 나아요.` })
    register.mutate(max)
  }

  const short = available < a.minimumNextBid

  return (
    <form onSubmit={onSubmit} noValidate className="mt-3">
      <label htmlFor="auto-max" className="flex items-baseline justify-between text-[13px]">
        <span className="font-medium text-ink-soft">최대 금액</span>
        <span className="num text-ink-muted">
          {a.buyNowPrice ? `${won(a.minimumNextBid)} ~ ${won(a.buyNowPrice - 100)}` : `${won(a.minimumNextBid)}부터`}
        </span>
      </label>
      <div className="mt-1.5 flex gap-2">
        <div className="relative flex-1">
          <input
            id="auto-max"
            inputMode="numeric"
            autoComplete="off"
            placeholder={num(a.minimumNextBid)}
            value={input}
            onChange={(e) => {
              const v = parseAmount(e.target.value)
              setInput(v === null ? '' : num(v))
              setError(null)
            }}
            aria-invalid={Boolean(error) || undefined}
            aria-describedby="auto-help"
            className={cn(
              'num h-10 w-full rounded-[10px] border bg-surface pr-8 pl-3 font-semibold outline-none focus:ring-3',
              error ? 'border-danger focus:ring-danger/15' : 'border-line-strong focus:border-accent focus:ring-accent/15',
            )}
          />
          <span className="pointer-events-none absolute top-1/2 right-3 -translate-y-1/2 text-sm text-ink-muted">원</span>
        </div>
        <Button type="submit" variant="outline" className="h-10" loading={register.isPending}>
          걸기
        </Button>
      </div>
      <div id="auto-help" className="mt-2 text-xs leading-relaxed">
        {error ? (
          <p role="alert" className="flex items-start gap-1.5 text-danger">
            <CircleAlert className="mt-0.5 size-3.5 shrink-0" aria-hidden />
            <span>
              {error.message}{' '}
              {error.link && (
                <Link to={error.link.to} className="font-semibold underline">
                  {error.link.label}
                </Link>
              )}
            </span>
          </p>
        ) : short ? (
          <p className="text-danger">
            첫 입찰에 {points(a.minimumNextBid)}가 필요해요.{' '}
            <Link to="/me/points" className="font-semibold underline">
              충전하기
            </Link>
          </p>
        ) : (
          <p className="flex items-start gap-1.5 text-ink-muted">
            <Info className="mt-0.5 size-3.5 shrink-0" aria-hidden />
            <span>최고 입찰자가 아니면 걸자마자 한 번 입찰해요. 포인트는 최대 금액이 아니라 그때의 입찰 금액만 묶여요.</span>
          </p>
        )}
      </div>
    </form>
  )
}
