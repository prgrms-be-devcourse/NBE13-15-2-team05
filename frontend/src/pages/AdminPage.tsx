import { useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bot, Check, ChevronRight, ChevronsDownUp, ChevronsUpDown, CornerDownRight, Pencil, Plus, Search, Trash2, X } from 'lucide-react'
import { toast } from 'sonner'
import { meQueryKey } from '@/auth/AuthProvider'
import { Button } from '@/components/ui/button'
import { useConfirm } from '@/components/ui/dialog'
import { Field, Input } from '@/components/ui/input'
import { Card, EmptyState, PageHeader, Stat } from '@/components/ui/misc'
import { Pagination } from '@/components/ui/list'
import { Segmented, Tabs } from '@/components/ui/tabs'
import { AuctionStatusBadge, TradeStatusBadge } from '@/features/auctions/status'
import { categoriesKey, useCategoryTree } from '@/features/categories/useCategories'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { formatDate, formatDateTime, num, won } from '@/lib/format'
import type { AuctionStatus, Category, CategoryNode, DailyStats, TradeStatus } from '@/lib/types'

type Tab = 'stats' | 'auction' | 'trade' | 'categories'

export function AdminPage() {
  const [params, setParams] = useSearchParams()
  const auctionParam = params.get('auction')
  const tab: Tab = auctionParam ? 'auction' : ((params.get('tab') as Tab) ?? 'stats')

  return (
    <div className="mx-auto max-w-4xl">
      <PageHeader title="운영자 관리" description="거래 현황을 보고, 경매·거래를 취소하고, 카테고리를 관리해요." />
      <Tabs
        items={[
          { value: 'stats', label: '통계' },
          { value: 'auction', label: '경매' },
          { value: 'trade', label: '거래' },
          { value: 'categories', label: '카테고리' },
        ]}
        value={tab}
        onChange={(v) => setParams({ tab: v }, { replace: true })}
        className="mb-5"
      />
      {tab === 'stats' && <StatsAdmin />}
      {tab === 'auction' && <AuctionAdmin initialId={auctionParam} />}
      {tab === 'trade' && <TradeAdmin />}
      {tab === 'categories' && <CategoryAdmin />}
    </div>
  )
}

// ================= 통계 (R-135) =================

/** 서버가 날짜를 한국 시간으로 자르므로 '오늘'도 한국 날짜로 계산한다 */
function kstDate(offsetDays = 0) {
  const d = new Date(Date.now() + offsetDays * 86400_000)
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' }).format(d) // yyyy-MM-dd
}

const PRESETS = [
  { days: 7, label: '7일' },
  { days: 30, label: '30일' },
  { days: 90, label: '90일' },
] as const

function StatsAdmin() {
  const [range, setRange] = useState({ from: kstDate(-6), to: kstDate() })
  const [draft, setDraft] = useState(range)
  const [error, setError] = useState<string | null>(null)

  const stats = useQuery({
    queryKey: ['admin-stats', range.from, range.to],
    queryFn: () => endpoints.admin.stats(range.from, range.to),
    placeholderData: keepPreviousData,
  })

  // 서버 검사(시작 ≤ 종료, 최대 1년)를 먼저 해서 400을 받지 않는다
  const apply = (next: { from: string; to: string }) => {
    if (!next.from || !next.to) return setError('시작일과 종료일을 모두 골라 주세요.')
    if (next.from > next.to) return setError('시작일이 종료일보다 늦어요.')
    const limit = new Date(`${next.from}T00:00:00`)
    limit.setFullYear(limit.getFullYear() + 1)
    if (new Date(`${next.to}T00:00:00`) > limit) return setError('최대 1년까지 볼 수 있어요.')
    setError(null)
    setDraft(next)
    setRange(next)
  }

  const s = stats.data
  const activePreset = PRESETS.find((p) => range.to === kstDate() && range.from === kstDate(-(p.days - 1)))?.days

  return (
    <div className="space-y-4">
      <Card className="p-4 sm:p-5">
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(e: FormEvent) => {
            e.preventDefault()
            apply(draft)
          }}
        >
          <Segmented
            items={PRESETS.map((p) => ({ value: String(p.days), label: p.label }))}
            value={activePreset ? String(activePreset) : ''}
            onChange={(v) => apply({ from: kstDate(-(Number(v) - 1)), to: kstDate() })}
          />
          <div className="ml-auto flex flex-wrap items-end gap-2">
            <Input type="date" aria-label="시작일" className="h-9 w-40 text-sm" value={draft.from} max={draft.to} onChange={(e) => setDraft((d) => ({ ...d, from: e.target.value }))} />
            <span className="pb-2 text-ink-muted">~</span>
            <Input type="date" aria-label="종료일" className="h-9 w-40 text-sm" value={draft.to} min={draft.from} max={kstDate()} onChange={(e) => setDraft((d) => ({ ...d, to: e.target.value }))} />
            <Button type="submit" variant="outline" size="sm" className="h-9">
              조회
            </Button>
          </div>
        </form>
        {error && (
          <p role="alert" className="mt-2 text-[13px] text-danger">
            {error}
          </p>
        )}
      </Card>

      {stats.isError ? (
        <Card>
          <EmptyState title="통계를 불러오지 못했어요" description={stats.error.message} action={<Button onClick={() => stats.refetch()}>다시 시도</Button>} />
        </Card>
      ) : (
        <div className={cn('space-y-4 transition-opacity', stats.isPlaceholderData && 'opacity-60')}>
          <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
            <Stat label="거래 건수" value={s ? `${num(s.tradeCount)}건` : '-'} sub="낙찰·즉시구매 성립 기준" />
            <Stat label="거래액" value={s ? won(s.tradeAmount) : '-'} sub="성립한 거래 금액 합계" />
            <Stat label="수수료 매출" value={s ? won(s.feeRevenue) : '-'} sub="구매확정 기준" className="bg-accent-soft [&_p:nth-child(2)]:text-accent-ink" />
            <Stat label="취소 건수" value={s ? `${num(s.canceledCount)}건` : '-'} sub="취소 시각 기준" />
          </div>
          <Card className="p-5">
            <h2 className="text-sm font-bold">일별 거래액</h2>
            <p className="mt-0.5 text-xs text-ink-muted">
              {formatDate(range.from)} ~ {formatDate(range.to)} · 막대에 올리면 그날 거래 건수와 수수료도 보여요
            </p>
            {s ? <DailyChart daily={s.daily} /> : <div className="mt-4 h-48 animate-pulse rounded-lg bg-subtle" />}
          </Card>
          {s && <DailyTable daily={s.daily} />}
        </div>
      )}
    </div>
  )
}

const shortDate = new Intl.DateTimeFormat('ko-KR', { month: 'numeric', day: 'numeric' })

/** 한 가지 지표(거래액)라 범례 없이 강조색 하나로 그린다. 값은 툴팁과 아래 표로 읽는다 */
function DailyChart({ daily }: { daily: DailyStats[] }) {
  const [hover, setHover] = useState<number | null>(null)
  const max = Math.max(...daily.map((d) => d.tradeAmount), 0)
  if (max === 0) return <p className="py-14 text-center text-sm text-ink-muted">이 기간에는 거래가 없어요</p>

  const labelEvery = Math.ceil(daily.length / 8) // 날짜 라벨은 8개 안팎만
  const h = daily[hover ?? -1]
  return (
    <div className="relative mt-4">
      <div className="flex h-48 items-end gap-[2px] border-b border-line" onMouseLeave={() => setHover(null)}>
        {daily.map((d, i) => (
          <button
            key={d.date}
            type="button"
            aria-label={`${d.date} 거래액 ${won(d.tradeAmount)}, ${d.tradeCount}건, 수수료 ${won(d.feeRevenue)}`}
            onMouseEnter={() => setHover(i)}
            onFocus={() => setHover(i)}
            onBlur={() => setHover(null)}
            className="group flex h-full min-w-0 flex-1 items-end focus-visible:outline-none"
          >
            <span
              className={cn('w-full rounded-t-[4px] transition-colors', d.tradeAmount > 0 ? 'bg-accent' : 'bg-transparent', hover !== null && hover !== i && 'bg-accent/45', 'group-focus-visible:ring-2 group-focus-visible:ring-accent/40')}
              style={{ height: d.tradeAmount > 0 ? `max(2px, ${(d.tradeAmount / max) * 100}%)` : 0 }}
            />
          </button>
        ))}
      </div>
      <div className="mt-1.5 flex gap-[2px] text-[10px] text-ink-muted">
        {daily.map((d, i) => (
          <span key={d.date} className="num min-w-0 flex-1 overflow-visible text-center whitespace-nowrap">
            {i % labelEvery === 0 ? shortDate.format(new Date(`${d.date}T00:00:00`)) : ''}
          </span>
        ))}
      </div>
      {h && (
        <div
          role="status"
          className="pointer-events-none absolute top-0 z-10 w-44 rounded-lg border border-line bg-surface px-3 py-2 text-xs shadow-pop"
          style={{ left: `clamp(0px, calc(${((hover! + 0.5) / daily.length) * 100}% - 5.5rem), calc(100% - 11rem))` }}
        >
          <p className="font-semibold text-ink">{formatDate(h.date)}</p>
          <dl className="num mt-1 space-y-0.5 text-ink-soft">
            <div className="flex justify-between"><dt>거래액</dt><dd className="font-semibold text-ink">{won(h.tradeAmount)}</dd></div>
            <div className="flex justify-between"><dt>거래</dt><dd>{h.tradeCount}건</dd></div>
            <div className="flex justify-between"><dt>수수료</dt><dd>{won(h.feeRevenue)}</dd></div>
          </dl>
        </div>
      )}
    </div>
  )
}

/** 차트를 표로도 본다. 거래가 있었던 날만 최근 날짜부터 */
function DailyTable({ daily }: { daily: DailyStats[] }) {
  const rows = daily.filter((d) => d.tradeCount > 0 || d.feeRevenue > 0).reverse()
  if (rows.length === 0) return null
  return (
    <Card className="overflow-hidden">
      <table className="num w-full text-sm">
        <caption className="px-4 pt-4 pb-2 text-left text-sm font-bold">거래가 있었던 날</caption>
        <thead className="bg-subtle text-left text-xs text-ink-muted">
          <tr>
            <th className="px-4 py-2 font-medium">날짜</th>
            <th className="px-4 py-2 text-right font-medium">거래</th>
            <th className="px-4 py-2 text-right font-medium">거래액</th>
            <th className="px-4 py-2 text-right font-medium">수수료</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-line">
          {rows.map((d) => (
            <tr key={d.date}>
              <td className="px-4 py-2">{formatDate(d.date)}</td>
              <td className="px-4 py-2 text-right">{d.tradeCount}건</td>
              <td className="px-4 py-2 text-right font-semibold">{won(d.tradeAmount)}</td>
              <td className="px-4 py-2 text-right text-ink-soft">{won(d.feeRevenue)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </Card>
  )
}

// ================= 경매 (R-131) =================

const AUCTION_STATUS_TABS: { value: 'ALL' | AuctionStatus; label: string }[] = [
  { value: 'ALL', label: '전체' },
  { value: 'ACTIVE', label: '진행 중' },
  { value: 'SOLD', label: '낙찰' },
  { value: 'BOUGHT_NOW', label: '즉시구매' },
  { value: 'FAILED', label: '유찰' },
  { value: 'CANCELED', label: '취소' },
]

function SearchInput({ placeholder, onSubmit }: { placeholder: string; onSubmit: (q: string) => void }) {
  const [value, setValue] = useState('')
  const [hint, setHint] = useState<string | null>(null)
  return (
    <form
      role="search"
      className="relative"
      onSubmit={(e) => {
        e.preventDefault()
        const q = value.trim()
        if (q && q.length < 2) return setHint('2자 이상')
        setHint(null)
        onSubmit(q)
      }}
    >
      <Search className="pointer-events-none absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-ink-muted" aria-hidden />
      <Input className="h-9 w-56 pl-8 text-sm" maxLength={50} placeholder={placeholder} aria-label={placeholder} value={value} onChange={(e) => setValue(e.target.value)} invalid={Boolean(hint)} />
      {hint && <span role="alert" className="absolute top-1/2 right-2.5 -translate-y-1/2 text-xs text-danger">{hint}</span>}
    </form>
  )
}

function AuctionAdmin({ initialId }: { initialId: string | null }) {
  const [id, setId] = useState<number | null>(initialId ? Number(initialId) : null)
  const [status, setStatus] = useState<'ALL' | AuctionStatus>('ACTIVE')
  const [keyword, setKeyword] = useState('')
  const [page, setPage] = useState(0)
  const list = useQuery({
    queryKey: ['admin-auctions', status, keyword, page],
    queryFn: () => endpoints.auctions.adminList({ status: status === 'ALL' ? undefined : status, keyword: keyword || undefined, page, size: 10, sort: 'createdAt,desc' }),
    placeholderData: keepPreviousData,
  })

  return (
    <div className="space-y-4">
      <Card className="p-5">
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <Segmented
            items={AUCTION_STATUS_TABS}
            value={status}
            onChange={(v) => {
              setStatus(v)
              setPage(0)
            }}
            className="scrollbar-none max-w-full overflow-x-auto"
          />
          <SearchInput
            placeholder="제목으로 찾기"
            onSubmit={(q) => {
              setKeyword(q)
              setPage(0)
            }}
          />
        </div>
        <div className={cn('scrollbar-none overflow-x-auto rounded-xl border border-line transition-opacity', list.isPlaceholderData && 'opacity-60')}>
          <table className="num w-full text-sm">
            <thead className="bg-subtle text-left text-xs text-ink-muted">
              <tr>
                <th className="px-3 py-2 font-medium">번호</th>
                <th className="px-3 py-2 font-medium">제목</th>
                <th className="px-3 py-2 font-medium">판매자</th>
                <th className="px-3 py-2 font-medium">최고 입찰자</th>
                <th className="px-3 py-2 text-right font-medium">현재가</th>
                <th className="px-3 py-2 font-medium">상태</th>
                <th className="px-3 py-2 font-medium whitespace-nowrap">마감</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {list.data?.content.map((a) => (
                <tr key={a.id} onClick={() => setId(a.id)} className={cn('cursor-pointer hover:bg-subtle', a.id === id && 'bg-accent-soft hover:bg-accent-soft')} aria-selected={a.id === id}>
                  <td className="px-3 py-2 text-ink-muted">#{a.id}</td>
                  <td className="max-w-48 truncate px-3 py-2 font-medium">
                    <button type="button" className="truncate text-left hover:underline" onClick={() => setId(a.id)}>
                      {a.title}
                    </button>
                  </td>
                  <td className="px-3 py-2 whitespace-nowrap">{a.sellerNickname}</td>
                  <td className="px-3 py-2 whitespace-nowrap text-ink-soft">{a.buyerNickname ?? '-'}</td>
                  <td className="px-3 py-2 text-right font-semibold whitespace-nowrap">
                    {won(a.currentPrice)}
                    <span className="block text-[11px] font-normal text-ink-muted">입찰 {a.bidCount}</span>
                  </td>
                  <td className="px-3 py-2"><AuctionStatusBadge status={a.status} /></td>
                  <td className="px-3 py-2 whitespace-nowrap text-ink-muted">{formatDateTime(a.endAt)}</td>
                </tr>
              ))}
              {list.isPending && (
                <tr><td colSpan={7} className="px-3 py-6 text-center text-ink-muted">불러오는 중</td></tr>
              )}
              {list.data?.content.length === 0 && (
                <tr><td colSpan={7} className="px-3 py-6 text-center text-ink-muted">{keyword ? `‘${keyword}’에 맞는 경매가 없어요` : '이 상태의 경매가 없어요'}</td></tr>
              )}
            </tbody>
          </table>
        </div>
        <div className="mt-3 flex items-center justify-between">
          <p className="num text-xs text-ink-muted">총 {list.data?.totalElements ?? '-'}건</p>
          <Pagination page={page} totalPages={list.data?.totalPages ?? 0} onChange={setPage} />
        </div>
      </Card>
      {id !== null && <AuctionAdminDetail id={id} />}
    </div>
  )
}

function AuctionAdminDetail({ id }: { id: number }) {
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const auction = useQuery({ queryKey: ['auction', id], queryFn: () => endpoints.auctions.get(id) })
  const bids = useQuery({ queryKey: ['admin-bids', id], queryFn: () => endpoints.bids.adminHistory(id, { size: 50 }) })
  const cancel = useMutation({
    mutationFn: () => endpoints.auctions.adminCancel(id),
    onSuccess: () => {
      toast.success('경매를 강제 취소했어요')
      queryClient.invalidateQueries({ queryKey: ['auction', id] })
      queryClient.invalidateQueries({ queryKey: ['admin-auctions'] })
      queryClient.invalidateQueries({ queryKey: meQueryKey })
    },
    onError: (e) => toast.error(e.message),
  })

  if (auction.isError) return <Card><EmptyState title="경매를 찾을 수 없어요" description={auction.error.message} /></Card>
  if (!auction.data) return null
  return (
    <Card className="p-5">
      <div className="flex items-start justify-between gap-3">
        <div>
          <Link to={`/auctions/${auction.data.id}`} className="text-base font-bold hover:underline">
            #{auction.data.id} {auction.data.title}
          </Link>
          <p className="num mt-1 text-sm text-ink-muted">
            {auction.data.sellerNickname} · {won(auction.data.currentPrice)} · 입찰 {auction.data.bidCount}건 · {formatDateTime(auction.data.endAt)} 마감
          </p>
        </div>
        {auction.data.status === 'ACTIVE' && (
          <Button
            variant="danger"
            loading={cancel.isPending}
            onClick={async () => {
              const ok = await confirm({
                title: '이 경매를 강제 취소할까요?',
                description: '최고 입찰자의 포인트가 풀리고, 걸려 있던 자동입찰도 모두 끝나요. 판매자와 최고 입찰자에게 알림이 가요.',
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
      <h3 className="mt-5 mb-2 text-sm font-bold">실제 입찰자 포함 내역</h3>
      <div className="scrollbar-none overflow-x-auto rounded-xl border border-line">
        <table className="num w-full text-sm">
          <thead className="bg-subtle text-left text-xs text-ink-muted">
            <tr>
              <th className="px-3 py-2 font-medium">금액</th>
              <th className="px-3 py-2 font-medium">입찰자</th>
              <th className="px-3 py-2 font-medium">방식</th>
              <th className="px-3 py-2 font-medium">시각</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {bids.data?.content.map((b) => (
              <tr key={b.bidId}>
                <td className="px-3 py-2 font-semibold">{won(b.amount)}</td>
                <td className="px-3 py-2">
                  {b.bidder.nickname} <span className="text-xs text-ink-muted">{b.bidder.email}</span>
                </td>
                <td className="px-3 py-2">
                  {b.auto ? (
                    <span className="inline-flex items-center gap-1 text-xs font-medium text-accent-ink">
                      <Bot className="size-3.5" aria-hidden />
                      자동
                    </span>
                  ) : (
                    <span className="text-xs text-ink-muted">직접</span>
                  )}
                </td>
                <td className="px-3 py-2 text-ink-muted">{formatDateTime(b.bidAt)}</td>
              </tr>
            ))}
            {bids.data?.content.length === 0 && (
              <tr><td colSpan={4} className="px-3 py-6 text-center text-ink-muted">입찰이 없어요</td></tr>
            )}
          </tbody>
        </table>
      </div>
    </Card>
  )
}

// ================= 거래 (R-132) =================

const TRADE_STATUS_TABS: { value: 'ALL' | TradeStatus; label: string }[] = [
  { value: 'ALL', label: '전체' },
  { value: 'PAID', label: '배송 대기' },
  { value: 'SHIPPED', label: '배송 중' },
  { value: 'CONFIRMED', label: '구매확정' },
  { value: 'CANCELED', label: '취소' },
]

function TradeAdmin() {
  const confirm = useConfirm()
  const queryClient = useQueryClient()
  const [status, setStatus] = useState<'ALL' | TradeStatus>('ALL')
  const [page, setPage] = useState(0)
  const list = useQuery({
    queryKey: ['admin-trades', status, page],
    queryFn: () => endpoints.trades.adminList({ status: status === 'ALL' ? undefined : status, page, size: 10, sort: 'tradedAt,desc' }),
    placeholderData: keepPreviousData,
  })
  const cancel = useMutation({
    mutationFn: (id: number) => endpoints.trades.adminCancel(id),
    onSuccess: (_, id) => {
      toast.success(`거래 #${id}을 취소하고 구매자에게 환불했어요`)
      queryClient.invalidateQueries({ queryKey: ['admin-trades'] })
    },
    onError: (e) => toast.error(e instanceof ApiError ? e.message : '취소하지 못했어요'),
  })

  return (
    <Card className="p-5">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <Segmented
          items={TRADE_STATUS_TABS}
          value={status}
          onChange={(v) => {
            setStatus(v)
            setPage(0)
          }}
          className="scrollbar-none max-w-full overflow-x-auto"
        />
        <p className="text-xs text-ink-muted">구매확정 전 거래만 취소할 수 있고, 취소하면 구매자에게 환불돼요.</p>
      </div>
      <div className={cn('scrollbar-none overflow-x-auto rounded-xl border border-line transition-opacity', list.isPlaceholderData && 'opacity-60')}>
        <table className="num w-full text-sm">
          <thead className="bg-subtle text-left text-xs text-ink-muted">
            <tr>
              <th className="px-3 py-2 font-medium">번호</th>
              <th className="px-3 py-2 font-medium">경매</th>
              <th className="px-3 py-2 font-medium">구매자 → 판매자</th>
              <th className="px-3 py-2 text-right font-medium">금액</th>
              <th className="px-3 py-2 font-medium">상태</th>
              <th className="px-3 py-2 font-medium whitespace-nowrap">성립</th>
              <th className="px-3 py-2"><span className="sr-only">관리</span></th>
            </tr>
          </thead>
          <tbody className="divide-y divide-line">
            {list.data?.content.map((t) => {
              const cancellable = t.status === 'PAID' || t.status === 'SHIPPED'
              return (
                <tr key={t.tradeId}>
                  <td className="px-3 py-2 text-ink-muted">#{t.tradeId}</td>
                  <td className="max-w-48 truncate px-3 py-2 font-medium">
                    <Link to={`/auctions/${t.auctionId}`} className="hover:underline">{t.auctionTitle}</Link>
                  </td>
                  <td className="px-3 py-2 whitespace-nowrap">{t.buyerNickname} <span className="text-ink-muted">→</span> {t.sellerNickname}</td>
                  <td className="px-3 py-2 text-right font-semibold whitespace-nowrap">{won(t.price)}</td>
                  <td className="px-3 py-2"><TradeStatusBadge status={t.status} /></td>
                  <td className="px-3 py-2 whitespace-nowrap text-ink-muted">{formatDate(t.tradedAt)}</td>
                  <td className="px-3 py-2 text-right">
                    {cancellable && (
                      <Button
                        variant="ghost"
                        size="sm"
                        className="text-danger hover:bg-danger-soft hover:text-danger"
                        loading={cancel.isPending && cancel.variables === t.tradeId}
                        onClick={async () => {
                          const ok = await confirm({
                            title: `거래 #${t.tradeId}을 취소할까요?`,
                            description: `${t.buyerNickname}님에게 ${won(t.price)}이 환불되고 되돌릴 수 없어요.`,
                            confirmText: '취소·환불',
                            tone: 'danger',
                          })
                          if (ok) cancel.mutate(t.tradeId)
                        }}
                      >
                        취소·환불
                      </Button>
                    )}
                  </td>
                </tr>
              )
            })}
            {list.isPending && (
              <tr><td colSpan={7} className="px-3 py-6 text-center text-ink-muted">불러오는 중</td></tr>
            )}
            {list.data?.content.length === 0 && (
              <tr><td colSpan={7} className="px-3 py-6 text-center text-ink-muted">이 상태의 거래가 없어요</td></tr>
            )}
          </tbody>
        </table>
      </div>
      <div className="mt-3 flex items-center justify-between">
        <p className="num text-xs text-ink-muted">총 {list.data?.totalElements ?? '-'}건</p>
        <Pagination page={page} totalPages={list.data?.totalPages ?? 0} onChange={setPage} />
      </div>
    </Card>
  )
}

// ================= 카테고리 (R-90 ~ R-94) =================

function CategoryAdmin() {
  const queryClient = useQueryClient()
  const confirm = useConfirm()
  const tree = useCategoryTree()
  const refresh = () => queryClient.invalidateQueries({ queryKey: categoriesKey })
  // 대분류마다 접고 펼친다. 처음엔 모두 접어 두어 카테고리가 많아도 한눈에 보이게 한다
  const [open, setOpen] = useState<Set<number>>(new Set())
  const toggle = (id: number, next?: boolean) =>
    setOpen((prev) => {
      const s = new Set(prev)
      if (next ?? !s.has(id)) s.add(id)
      else s.delete(id)
      return s
    })
  const roots = tree.data ?? []
  const allOpen = roots.length > 0 && roots.every((r) => open.has(r.id))

  const remove = useMutation({
    mutationFn: (id: number) => endpoints.categories.remove(id),
    onSuccess: () => {
      toast.success('카테고리를 삭제했어요')
      refresh()
    },
    onError: (e) => toast.error(e.message),
  })
  const onDelete = async (c: Category, hasChildren: boolean) => {
    if (hasChildren) return toast.error('세부 카테고리를 먼저 지워야 해요')
    const ok = await confirm({ title: `‘${c.name}’을 삭제할까요?`, description: '경매가 달린 카테고리는 삭제할 수 없어요.', confirmText: '삭제', tone: 'danger' })
    if (ok) remove.mutate(c.id)
  }

  return (
    <Card className="p-5 sm:p-6">
      <p className="text-[13px] text-ink-muted">대분류 → 세부 카테고리 2단계예요. 경매는 세부 카테고리에만 등록돼요. 이름은 같은 대분류 안에서만 겹치지 않으면 돼요.</p>
      <AddCategoryForm label="새 대분류" placeholder="전자기기" onDone={refresh} className="mt-4" />
      {tree.isPending ? (
        <div className="mt-5 h-40 animate-pulse rounded-xl bg-subtle" />
      ) : tree.data?.length === 0 ? (
        <p className="mt-5 rounded-xl border border-line px-4 py-8 text-center text-sm text-ink-muted">카테고리가 없어요. 대분류부터 만들어 주세요.</p>
      ) : (
        <>
          <div className="mt-5 mb-2 flex items-center justify-between">
            <p className="num text-xs text-ink-muted">
              대분류 {roots.length}개 · 세부 {roots.reduce((n, r) => n + r.children.length, 0)}개
            </p>
            <Button size="sm" variant="ghost" onClick={() => setOpen(allOpen ? new Set() : new Set(roots.map((r) => r.id)))}>
              {allOpen ? <ChevronsDownUp className="size-3.5" aria-hidden /> : <ChevronsUpDown className="size-3.5" aria-hidden />}
              {allOpen ? '모두 접기' : '모두 펼치기'}
            </Button>
          </div>
          <ul className="space-y-2">
            {roots.map((root) => (
              <RootCategory key={root.id} root={root} open={open.has(root.id)} onToggle={(next) => toggle(root.id, next)} onDelete={onDelete} onSaved={refresh} />
            ))}
          </ul>
        </>
      )}
    </Card>
  )
}

function RootCategory({
  root,
  open,
  onToggle,
  onDelete,
  onSaved,
}: {
  root: CategoryNode
  open: boolean
  onToggle: (next?: boolean) => void
  onDelete: (c: Category, hasChildren: boolean) => void
  onSaved: () => void
}) {
  const [adding, setAdding] = useState(false)
  const listId = `category-${root.id}-children`
  return (
    <li className="overflow-hidden rounded-xl border border-line">
      <div className={cn('bg-subtle', open && 'border-b border-line')}>
        <CategoryRow
          c={root}
          strong
          onDelete={() => onDelete(root, root.children.length > 0)}
          onSaved={onSaved}
          leading={
            <button
              type="button"
              onClick={() => onToggle()}
              aria-expanded={open}
              aria-controls={listId}
              aria-label={`${root.name} ${open ? '접기' : '펼치기'}`}
              className="-ml-1.5 grid size-7 shrink-0 place-items-center rounded-md text-ink-muted hover:bg-surface hover:text-ink"
            >
              <ChevronRight className={cn('size-4 transition-transform', open && 'rotate-90')} />
            </button>
          }
          after={<span className="num rounded-full bg-surface px-2 py-0.5 text-[11px] font-medium text-ink-muted">{root.children.length}</span>}
          onNameClick={() => onToggle()}
        >
          <Button
            size="sm"
            variant="ghost"
            onClick={() => {
              setAdding((v) => !v)
              onToggle(true)
            }}
            aria-expanded={adding}
          >
            <Plus className="size-3.5" aria-hidden />
            세부
          </Button>
        </CategoryRow>
      </div>
      <ul id={listId} hidden={!open} className="divide-y divide-line">
        {root.children.map((c) => (
          <CategoryRow key={c.id} c={c} indent onDelete={() => onDelete(c, false)} onSaved={onSaved} />
        ))}
        {root.children.length === 0 && !adding && <li className="px-4 py-2.5 pl-10 text-xs text-ink-muted">세부 카테고리가 없어서 아직 경매를 등록할 수 없어요</li>}
        {adding && (
          <li className="px-4 py-3 pl-10">
            <AddCategoryForm
              label={`${root.name}의 세부 카테고리`}
              placeholder="스마트폰"
              parentId={root.id}
              autoFocus
              onDone={() => {
                setAdding(false)
                onSaved()
              }}
            />
          </li>
        )}
      </ul>
    </li>
  )
}

function AddCategoryForm({ label, placeholder, parentId, autoFocus, onDone, className }: { label: string; placeholder: string; parentId?: number; autoFocus?: boolean; onDone: () => void; className?: string }) {
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const create = useMutation({
    mutationFn: () => endpoints.categories.create(name.trim(), parentId),
    onSuccess: () => {
      toast.success('카테고리를 추가했어요')
      setName('')
      onDone()
    },
    onError: (e) => setError(e.message),
  })
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        if (!name.trim()) return setError('이름을 입력해 주세요.')
        create.mutate()
      }}
      className={cn('flex items-start gap-2', className)}
      noValidate
    >
      <Field label={label} error={error ?? undefined} className="flex-1">
        {(p) => (
          <Input
            {...p}
            className="h-10"
            maxLength={50}
            placeholder={placeholder}
            autoFocus={autoFocus}
            value={name}
            onChange={(e) => {
              setName(e.target.value)
              setError(null)
            }}
          />
        )}
      </Field>
      <Button type="submit" variant="primary" className="mt-[26px] h-10" loading={create.isPending}>
        추가
      </Button>
    </form>
  )
}

function CategoryRow({
  c,
  strong,
  indent,
  onDelete,
  onSaved,
  leading,
  after,
  onNameClick,
  children,
}: {
  c: Category
  strong?: boolean
  indent?: boolean
  onDelete: () => void
  onSaved: () => void
  leading?: React.ReactNode
  after?: React.ReactNode
  onNameClick?: () => void
  children?: React.ReactNode
}) {
  const [editing, setEditing] = useState(false)
  const [value, setValue] = useState(c.name)
  const update = useMutation({
    mutationFn: () => endpoints.categories.update(c.id, value.trim()),
    onSuccess: () => {
      toast.success('이름을 바꿨어요')
      setEditing(false)
      onSaved()
    },
    onError: (e) => toast.error(e.message),
  })
  const Tag = indent ? 'li' : 'div'
  return (
    <Tag className={cn('flex items-center gap-1.5 px-4 py-2', indent && 'pl-5')}>
      {indent && <CornerDownRight className="size-3.5 shrink-0 text-ink-muted" aria-hidden />}
      {leading}
      {editing ? (
        <>
          <Input className="h-8 text-sm" value={value} onChange={(e) => setValue(e.target.value)} aria-label="카테고리 이름" maxLength={50} autoFocus />
          <Button size="icon" variant="ghost" aria-label="저장" onClick={() => value.trim() && update.mutate()} loading={update.isPending}>
            <Check className="size-4" />
          </Button>
          <Button size="icon" variant="ghost" aria-label="취소" onClick={() => { setEditing(false); setValue(c.name) }}>
            <X className="size-4" />
          </Button>
        </>
      ) : (
        <>
          <span className="flex min-w-0 flex-1 items-center gap-2">
            {/* 이름을 눌러도 접고 펼친다. 키보드는 앞의 화살표 버튼으로 한다 */}
            <span onClick={onNameClick} className={cn('truncate text-sm', strong ? 'font-semibold' : 'text-ink-soft', onNameClick && 'cursor-pointer select-none')}>
              {c.name}
            </span>
            {after}
          </span>
          {children}
          <Button size="icon" variant="ghost" aria-label={`${c.name} 이름 바꾸기`} onClick={() => setEditing(true)}>
            <Pencil className="size-4" />
          </Button>
          <Button size="icon" variant="ghost" aria-label={`${c.name} 삭제`} onClick={onDelete} className="hover:text-danger">
            <Trash2 className="size-4" />
          </Button>
        </>
      )}
    </Tag>
  )
}
