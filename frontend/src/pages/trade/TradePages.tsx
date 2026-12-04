import { useState, type FormEvent } from 'react'
import { Link, useParams, useSearchParams } from 'react-router-dom'
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, Check, CircleAlert, MapPin, MessagesSquare, Phone, Receipt, ShieldAlert, Truck } from 'lucide-react'
import { toast } from 'sonner'
import { meQueryKey, useAuth } from '@/auth/AuthProvider'
import { FullPageSpinner } from '@/auth/guards'
import { LinkButton } from '@/components/layout/AppLayout'
import { Button } from '@/components/ui/button'
import { useConfirm } from '@/components/ui/dialog'
import { Field, Input } from '@/components/ui/input'
import { PagedList } from '@/components/ui/list'
import { Badge, Card, EmptyState, PageHeader } from '@/components/ui/misc'
import { Select } from '@/components/ui/select'
import { Segmented, Tabs } from '@/components/ui/tabs'
import { TradeStatusBadge } from '@/features/auctions/status'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { priceSorts } from '@/lib/sorts'
import { formatDate, formatDateTime, won } from '@/lib/format'
import type { TradeDetail, TradeListItem, TradeRole, TradeStatus } from '@/lib/types'

/** 지금 내가 해야 할 일. 목록과 상세에서 같은 문구를 쓴다 */
function nextAction(t: TradeListItem, role: TradeRole): { text: string; urgent: boolean } | null {
  if (t.status === 'PAID') return role === 'SELLER' ? { text: `${formatDate(t.shipDeadlineAt)}까지 송장을 입력해 주세요`, urgent: true } : { text: '판매자가 발송을 준비 중이에요', urgent: false }
  if (t.status === 'SHIPPED')
    return role === 'BUYER' ? { text: `받으셨다면 구매확정해 주세요 (${formatDate(t.autoConfirmAt)} 자동 확정)`, urgent: true } : { text: '구매자의 구매확정을 기다리고 있어요', urgent: false }
  return null
}

const TRADE_STATUS_TABS: { value: 'ALL' | TradeStatus; label: string }[] = [
  { value: 'ALL', label: '전체' },
  { value: 'PAID', label: '배송 대기' },
  { value: 'SHIPPED', label: '배송 중' },
  { value: 'CONFIRMED', label: '구매확정' },
  { value: 'CANCELED', label: '취소' },
]

export function TradesPage() {
  const [params, setParams] = useSearchParams()
  const role: TradeRole = params.get('role') === 'SELLER' ? 'SELLER' : 'BUYER'
  const status = (TRADE_STATUS_TABS.find((t) => t.value === params.get('status'))?.value ?? 'ALL') as 'ALL' | TradeStatus
  const sorts = priceSorts('price', 'tradedAt')
  const sort = sorts.find((s) => s.value === params.get('sort'))?.value ?? sorts[0].value
  const update = (key: string, value: string | undefined) => {
    const next = new URLSearchParams(params)
    if (value) next.set(key, value)
    else next.delete(key)
    setParams(next, { replace: true })
  }
  const query = useInfiniteQuery({
    queryKey: ['trades', role, status, sort],
    queryFn: ({ pageParam }) => endpoints.trades.list({ role, status: status === 'ALL' ? undefined : status, sort, page: pageParam, size: 20 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  })

  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader title="거래" description="낙찰·즉시구매로 성립한 거래예요." />
      <Tabs
        items={[
          { value: 'BUYER', label: '구매' },
          { value: 'SELLER', label: '판매' },
        ]}
        value={role}
        onChange={(v) => setParams(v === 'BUYER' ? {} : { role: v }, { replace: true })}
        className="mb-3"
      />
      <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
        <Segmented items={TRADE_STATUS_TABS} value={status} onChange={(v) => update('status', v === 'ALL' ? undefined : v)} className="scrollbar-none max-w-full overflow-x-auto" />
        <Select size="sm" aria-label="정렬" className="w-36" value={sort} onChange={(e) => update('sort', e.target.value === sorts[0].value ? undefined : e.target.value)} options={sorts} />
      </div>
      <PagedList
        query={query}
        empty={{
          icon: <Receipt className="size-6" />,
          title: status !== 'ALL' ? '이 상태의 거래가 없어요' : role === 'BUYER' ? '아직 구매한 거래가 없어요' : '아직 판매한 거래가 없어요',
          description: role === 'BUYER' ? '낙찰받거나 즉시구매하면 여기에 생겨요.' : '내 경매가 낙찰되면 여기에 생겨요.',
          action: <LinkButton to={role === 'BUYER' ? '/' : '/auctions/new'} variant="primary" size="md">{role === 'BUYER' ? '경매 둘러보기' : '경매 등록하기'}</LinkButton>,
        }}
      >
        {(items) => (
          <Card className="divide-y divide-line overflow-hidden">
            {items.map((t) => {
              const action = nextAction(t, role)
              return (
                <Link key={t.tradeId} to={`/trades/${t.tradeId}`} className="block px-4 py-4 hover:bg-subtle">
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <TradeStatusBadge status={t.status} />
                        <span className="text-xs text-ink-muted">{t.type === 'BUY_NOW' ? '즉시구매' : '낙찰'} · {formatDate(t.tradedAt)}</span>
                      </div>
                      <p className="mt-1.5 truncate text-[15px] font-semibold">{t.auctionTitle}</p>
                    </div>
                    <p className="num shrink-0 text-base font-bold">{won(t.price)}</p>
                  </div>
                  {action && (
                    <p className={cn('mt-2 flex items-center gap-1.5 text-[13px]', action.urgent ? 'font-medium text-accent-ink' : 'text-ink-muted')}>
                      {action.urgent && <CircleAlert className="size-3.5" aria-hidden />}
                      {action.text}
                    </p>
                  )}
                </Link>
              )
            })}
          </Card>
        )}
      </PagedList>
    </div>
  )
}

const STEPS = [
  { key: 'PAID', label: '결제 완료', icon: Receipt },
  { key: 'SHIPPED', label: '배송 중', icon: Truck },
  { key: 'CONFIRMED', label: '구매확정', icon: Check },
] as const

function Progress({ t }: { t: TradeDetail }) {
  if (t.status === 'CANCELED') return null
  const current = STEPS.findIndex((s) => s.key === t.status)
  return (
    <ol className="flex items-center">
      {STEPS.map((s, i) => {
        const done = i <= current
        const Icon = s.icon
        return (
          <li key={s.key} className={cn('flex items-center', i < STEPS.length - 1 && 'flex-1')}>
            <div className="flex flex-col items-center gap-1.5">
              <span className={cn('grid size-9 place-items-center rounded-full border-2', done ? 'border-accent bg-accent text-white' : 'border-line-strong bg-surface text-ink-muted')}>
                <Icon className="size-4" aria-hidden />
              </span>
              <span className={cn('text-xs whitespace-nowrap', done ? 'font-semibold text-ink' : 'text-ink-muted')}>{s.label}</span>
            </div>
            {i < STEPS.length - 1 && <span className={cn('mx-2 mb-5 h-0.5 flex-1 rounded', i < current ? 'bg-accent' : 'bg-line')} />}
          </li>
        )
      })}
    </ol>
  )
}

export function TradeDetailPage() {
  const { id } = useParams()
  const tradeId = Number(id)
  const { me, isAdmin } = useAuth()
  const trade = useQuery({ queryKey: ['trade', tradeId], queryFn: () => endpoints.trades.get(tradeId) })

  if (trade.isPending) return <FullPageSpinner />
  if (trade.isError) {
    return (
      <EmptyState
        className="py-24"
        title={trade.error instanceof ApiError && trade.error.status === 403 ? '거래 당사자만 볼 수 있어요' : '거래를 불러오지 못했어요'}
        description={trade.error.message}
        action={<LinkButton to="/trades" variant="primary" size="md">거래 목록</LinkButton>}
      />
    )
  }

  const t = trade.data
  // 판매자에게만 정산금이 내려온다 (R-54)
  const role: TradeRole = t.settleAmount !== null ? 'SELLER' : 'BUYER'
  const action = nextAction(t, role)

  return (
    <div className="mx-auto max-w-3xl">
      <Link to={`/trades${role === 'SELLER' ? '?role=SELLER' : ''}`} className="mb-4 inline-flex items-center gap-1 text-sm text-ink-muted hover:text-ink">
        <ArrowLeft className="size-4" aria-hidden />
        거래 목록
      </Link>

      <Card className="p-5 sm:p-6">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0">
            <div className="flex items-center gap-2">
              <TradeStatusBadge status={t.status} />
              <Badge>{role === 'SELLER' ? '판매' : '구매'}</Badge>
              <span className="text-xs text-ink-muted">{t.type === 'BUY_NOW' ? '즉시구매' : '낙찰'}</span>
            </div>
            <Link to={`/auctions/${t.auctionId}`} className="mt-2 block text-xl font-bold tracking-tight hover:underline">
              {t.auctionTitle}
            </Link>
            <p className="mt-1 text-xs text-ink-muted">거래 성립 {formatDateTime(t.tradedAt)}</p>
          </div>
          <p className="num text-2xl font-bold">{won(t.price)}</p>
        </div>

        <div className="mt-6 px-1">
          <Progress t={t} />
        </div>

        {t.status === 'CANCELED' && (
          <p className="mt-5 rounded-xl bg-danger-soft px-4 py-3 text-sm text-danger">
            {t.cancelReason === 'SHIP_TIMEOUT' ? '송장 입력 기한이 지나 자동으로 취소됐어요.' : '운영자가 거래를 취소했어요.'} 구매자에게 포인트가 환불됐어요. ({formatDateTime(t.canceledAt)})
          </p>
        )}

        {action && (
          <div className={cn('mt-5 rounded-xl px-4 py-3.5', action.urgent ? 'bg-accent-soft text-accent-ink' : 'bg-subtle text-ink-soft')}>
            <p className="text-sm font-medium">{action.text}</p>
          </div>
        )}

        {role === 'SELLER' && t.status === 'PAID' && <ShipForm tradeId={t.tradeId} />}
        {role === 'BUYER' && t.status === 'SHIPPED' && <ConfirmButton t={t} />}
      </Card>

      <div className="mt-4 grid gap-4 sm:grid-cols-2">
        <Card className="p-5">
          <h2 className="flex items-center gap-1.5 text-sm font-bold">
            <Phone className="size-4 text-ink-muted" aria-hidden />
            {role === 'SELLER' ? '구매자' : '판매자'}
          </h2>
          <p className="mt-2 text-[15px] font-semibold">{t.counterpart.nickname}</p>
          <a href={`tel:${t.counterpart.phone}`} className="num text-sm text-accent hover:underline">
            {t.counterpart.phone}
          </a>
          <LinkButton to={`/chats/${t.tradeId}`} variant="outline" size="md" className="mt-3 w-full">
            <MessagesSquare className="size-4" aria-hidden />
            {t.status === 'PAID' || t.status === 'SHIPPED' ? '채팅하기' : '대화 기록 보기'}
          </LinkButton>
        </Card>
        <Card className="p-5">
          <h2 className="flex items-center gap-1.5 text-sm font-bold">
            <MapPin className="size-4 text-ink-muted" aria-hidden />
            배송지
          </h2>
          {t.shippingAddress ? (
            <div className="mt-2 text-sm leading-relaxed">
              <p className="font-semibold">
                {t.shippingAddress.recipientName} <span className="num font-normal text-ink-muted">{t.shippingAddress.recipientPhone}</span>
              </p>
              <p className="text-ink-soft">
                ({t.shippingAddress.zipCode}) {t.shippingAddress.address1} {t.shippingAddress.address2}
              </p>
            </div>
          ) : (
            <p className="mt-2 text-sm text-ink-muted">-</p>
          )}
        </Card>
      </div>

      <Card className="mt-4 p-5">
        <h2 className="text-sm font-bold">진행 기록</h2>
        <dl className="num mt-3 grid grid-cols-[auto_1fr] gap-x-6 gap-y-2 text-sm">
          <dt className="text-ink-muted">송장 입력 기한</dt>
          <dd>{formatDateTime(t.shipDeadlineAt)}</dd>
          <dt className="text-ink-muted">송장 번호</dt>
          <dd>{t.trackingNumber ?? '-'}</dd>
          <dt className="text-ink-muted">발송</dt>
          <dd>{formatDateTime(t.shippedAt)}</dd>
          <dt className="text-ink-muted">자동 구매확정</dt>
          <dd>{formatDateTime(t.autoConfirmAt)}</dd>
          <dt className="text-ink-muted">구매확정</dt>
          <dd>{formatDateTime(t.confirmedAt)}</dd>
        </dl>
        {role === 'SELLER' && t.feeAmount !== null && (
          <div className="num mt-4 space-y-1 rounded-xl bg-subtle p-4 text-sm">
            <div className="flex justify-between text-ink-soft">
              <span>판매가</span>
              <span>{won(t.price)}</span>
            </div>
            <div className="flex justify-between text-ink-soft">
              <span>수수료</span>
              <span>-{won(t.feeAmount)}</span>
            </div>
            <div className="flex justify-between border-t border-line pt-1.5 font-bold">
              <span>{t.status === 'CONFIRMED' ? '정산 완료' : '정산 예정'}</span>
              <span>{won(t.settleAmount)}</span>
            </div>
          </div>
        )}
      </Card>

      {isAdmin && me && <AdminTradeCancel t={t} />}
    </div>
  )
}

function ShipForm({ tradeId }: { tradeId: number }) {
  const queryClient = useQueryClient()
  const [value, setValue] = useState('')
  const [error, setError] = useState<string | null>(null)
  const ship = useMutation({
    mutationFn: () => endpoints.trades.ship(tradeId, value),
    onSuccess: () => {
      toast.success('송장을 입력했어요. 구매자에게 알림을 보냈어요')
      queryClient.invalidateQueries({ queryKey: ['trade', tradeId] })
      queryClient.invalidateQueries({ queryKey: ['trades'] })
    },
    onError: (e) => setError(e.message),
  })
  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    if (!/^\d{10,14}$/.test(value)) return setError('송장 번호는 숫자 10~14자리예요.')
    ship.mutate()
  }
  return (
    <form onSubmit={onSubmit} className="mt-4 flex flex-col gap-2 sm:flex-row sm:items-start" noValidate>
      <Field label="송장 번호" error={error ?? undefined} className="flex-1">
        {(p) => (
          <Input
            {...p}
            inputMode="numeric"
            placeholder="숫자 10~14자리"
            value={value}
            onChange={(e) => {
              setValue(e.target.value.replace(/\D/g, '').slice(0, 14))
              setError(null)
            }}
          />
        )}
      </Field>
      <Button type="submit" variant="primary" className="h-11 sm:mt-[26px]" loading={ship.isPending}>
        <Truck className="size-4" aria-hidden />
        발송 처리
      </Button>
    </form>
  )
}

function ConfirmButton({ t }: { t: TradeDetail }) {
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const mutation = useMutation({
    mutationFn: () => endpoints.trades.confirm(t.tradeId),
    onSuccess: () => {
      toast.success('구매확정했어요. 판매자에게 정산됐어요')
      queryClient.invalidateQueries({ queryKey: ['trade', t.tradeId] })
      queryClient.invalidateQueries({ queryKey: ['trades'] })
      queryClient.invalidateQueries({ queryKey: meQueryKey })
    },
    onError: (e) => toast.error(e.message),
  })
  return (
    <Button
      variant="primary"
      size="lg"
      className="mt-4 w-full"
      loading={mutation.isPending}
      onClick={async () => {
        const ok = await confirm({
          title: '구매확정할까요?',
          description: `물건을 받고 이상이 없을 때 확정해 주세요. 확정하면 묶인 ${won(t.price)}이 판매자에게 정산되고 되돌릴 수 없어요.`,
          confirmText: '구매확정',
        })
        if (ok) mutation.mutate()
      }}
    >
      <Check className="size-4" aria-hidden />
      구매확정
    </Button>
  )
}

function AdminTradeCancel({ t }: { t: TradeDetail }) {
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const mutation = useMutation({
    mutationFn: () => endpoints.trades.adminCancel(t.tradeId),
    onSuccess: () => {
      toast.success('거래를 취소하고 구매자에게 환불했어요')
      queryClient.invalidateQueries({ queryKey: ['trade', t.tradeId] })
    },
    onError: (e) => toast.error(e.message),
  })
  if (t.status === 'CONFIRMED' || t.status === 'CANCELED') return null
  return (
    <Card className="mt-4 border-warning/40 p-5">
      <p className="flex items-center gap-1.5 text-sm font-semibold text-warning">
        <ShieldAlert className="size-4" aria-hidden />
        운영자 메뉴
      </p>
      <Button
        variant="danger"
        className="mt-3"
        loading={mutation.isPending}
        onClick={async () => {
          const ok = await confirm({ title: '거래를 취소할까요?', description: '구매자에게 포인트가 환불되고 되돌릴 수 없어요.', confirmText: '거래 취소', tone: 'danger' })
          if (ok) mutation.mutate()
        }}
      >
        거래 취소·환불
      </Button>
    </Card>
  )
}
