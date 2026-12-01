import { useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Check, Pencil, Search, Trash2, X } from 'lucide-react'
import { toast } from 'sonner'
import { meQueryKey } from '@/auth/AuthProvider'
import { Button } from '@/components/ui/button'
import { useConfirm } from '@/components/ui/dialog'
import { Field, Input } from '@/components/ui/input'
import { Card, EmptyState, PageHeader } from '@/components/ui/misc'
import { Pagination } from '@/components/ui/list'
import { Segmented, Tabs } from '@/components/ui/tabs'
import { ApiError } from '@/lib/api'
import { endpoints } from '@/lib/endpoints'
import { formatDateTime, won } from '@/lib/format'
import { cn } from '@/lib/cn'
import type { AuctionStatus, Category } from '@/lib/types'

type Tab = 'categories' | 'auction' | 'trade'

export function AdminPage() {
  const [params, setParams] = useSearchParams()
  const auctionParam = params.get('auction')
  const tab: Tab = auctionParam ? 'auction' : ((params.get('tab') as Tab) ?? 'categories')

  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader title="운영자 관리" description="카테고리, 경매 강제 취소, 거래 취소를 처리해요." />
      <Tabs
        items={[
          { value: 'categories', label: '카테고리' },
          { value: 'auction', label: '경매' },
          { value: 'trade', label: '거래' },
        ]}
        value={tab}
        onChange={(v) => setParams({ tab: v }, { replace: true })}
        className="mb-5"
      />
      {tab === 'categories' && <CategoryAdmin />}
      {tab === 'auction' && <AuctionAdmin initialId={auctionParam} />}
      {tab === 'trade' && <TradeAdmin />}
    </div>
  )
}

const CATEGORY_PAGE_SIZE = 10

function CategoryAdmin() {
  const queryClient = useQueryClient()
  const confirm = useConfirm()
  const categories = useQuery({ queryKey: ['categories'], queryFn: endpoints.categories.list })
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const all = categories.data ?? []
  const totalPages = Math.ceil(all.length / CATEGORY_PAGE_SIZE)
  const current = Math.min(page, Math.max(0, totalPages - 1))
  const visible = all.slice(current * CATEGORY_PAGE_SIZE, (current + 1) * CATEGORY_PAGE_SIZE)
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['categories'] })

  const create = useMutation({
    mutationFn: () => endpoints.categories.create(name.trim()),
    onSuccess: () => {
      toast.success('카테고리를 추가했어요')
      setName('')
      refresh()
    },
    onError: (e) => setError(e.message),
  })
  const remove = useMutation({
    mutationFn: (id: number) => endpoints.categories.remove(id),
    onSuccess: () => {
      toast.success('카테고리를 삭제했어요')
      refresh()
    },
    onError: (e) => toast.error(e.message),
  })

  return (
    <Card className="p-5 sm:p-6">
      <form
        onSubmit={(e) => {
          e.preventDefault()
          if (!name.trim()) return setError('이름을 입력해 주세요.')
          create.mutate()
        }}
        className="flex items-start gap-2"
        noValidate
      >
        <Field label="새 카테고리" error={error ?? undefined} className="flex-1">
          {(p) => (
            <Input
              {...p}
              maxLength={50}
              placeholder="디지털기기"
              value={name}
              onChange={(e) => {
                setName(e.target.value)
                setError(null)
              }}
            />
          )}
        </Field>
        <Button type="submit" variant="primary" className="mt-[26px] h-11" loading={create.isPending}>
          추가
        </Button>
      </form>
      <ul className="mt-5 divide-y divide-line rounded-xl border border-line">
        {visible.map((c) => (
          <CategoryRow
            key={c.id}
            c={c}
            onDelete={async () => {
              const ok = await confirm({ title: `'${c.name}'을 삭제할까요?`, description: '경매가 달린 카테고리는 삭제할 수 없어요.', confirmText: '삭제', tone: 'danger' })
              if (ok) remove.mutate(c.id)
            }}
            onSaved={refresh}
          />
        ))}
        {categories.data?.length === 0 && <li className="px-4 py-6 text-center text-sm text-ink-muted">카테고리가 없어요</li>}
      </ul>
      <div className="mt-3 flex items-center justify-between">
        <p className="num text-xs text-ink-muted">총 {all.length}개</p>
        <Pagination page={current} totalPages={totalPages} onChange={setPage} />
      </div>
    </Card>
  )
}

function CategoryRow({ c, onDelete, onSaved }: { c: Category; onDelete: () => void; onSaved: () => void }) {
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
  return (
    <li className="flex items-center gap-2 px-4 py-2.5">
      {editing ? (
        <>
          <Input className="h-9" value={value} onChange={(e) => setValue(e.target.value)} aria-label="카테고리 이름" autoFocus />
          <Button size="icon" variant="ghost" aria-label="저장" onClick={() => update.mutate()} loading={update.isPending}>
            <Check className="size-4" />
          </Button>
          <Button size="icon" variant="ghost" aria-label="취소" onClick={() => setEditing(false)}>
            <X className="size-4" />
          </Button>
        </>
      ) : (
        <>
          <span className="flex-1 text-sm font-medium">{c.name}</span>
          <Button size="icon" variant="ghost" aria-label={`${c.name} 이름 바꾸기`} onClick={() => setEditing(true)}>
            <Pencil className="size-4" />
          </Button>
          <Button size="icon" variant="ghost" aria-label={`${c.name} 삭제`} onClick={onDelete} className="hover:text-danger">
            <Trash2 className="size-4" />
          </Button>
        </>
      )}
    </li>
  )
}

function IdSearch({ label, initial, onSubmit }: { label: string; initial?: string | null; onSubmit: (id: number) => void }) {
  const [value, setValue] = useState(initial ?? '')
  return (
    <form
      onSubmit={(e: FormEvent) => {
        e.preventDefault()
        const id = Number(value)
        if (Number.isInteger(id) && id > 0) onSubmit(id)
      }}
      className="flex gap-2"
    >
      <Input className="h-9 w-36 text-sm" inputMode="numeric" placeholder={label} aria-label={label} value={value} onChange={(e) => setValue(e.target.value.replace(/\D/g, ''))} />
      <Button type="submit" variant="outline" size="sm" className="h-9" aria-label="조회">
        <Search className="size-4" aria-hidden />
      </Button>
    </form>
  )
}

const AUCTION_STATUS_TABS: { value: AuctionStatus; label: string }[] = [
  { value: 'ACTIVE', label: '진행 중' },
  { value: 'SOLD', label: '낙찰' },
  { value: 'BOUGHT_NOW', label: '즉시구매' },
  { value: 'FAILED', label: '유찰' },
  { value: 'CANCELED', label: '취소' },
]

function AuctionAdmin({ initialId }: { initialId: string | null }) {
  const [id, setId] = useState<number | null>(initialId ? Number(initialId) : null)
  const [status, setStatus] = useState<AuctionStatus>('ACTIVE')
  const [page, setPage] = useState(0)
  const list = useQuery({
    queryKey: ['admin-auctions', status, page],
    queryFn: () => endpoints.auctions.list({ status, page, size: 10, sort: 'createdAt,desc' }),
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
          <IdSearch label="경매 번호로 찾기" initial={initialId} onSubmit={setId} />
        </div>
        <div className={cn('scrollbar-none overflow-x-auto rounded-xl border border-line transition-opacity', list.isPlaceholderData && 'opacity-60')}>
          <table className="num w-full text-sm">
            <thead className="bg-subtle text-left text-xs text-ink-muted">
              <tr>
                <th className="px-3 py-2 font-medium">번호</th>
                <th className="px-3 py-2 font-medium">제목</th>
                <th className="px-3 py-2 text-right font-medium">현재가</th>
                <th className="px-3 py-2 text-right font-medium">입찰</th>
                <th className="px-3 py-2 font-medium whitespace-nowrap">마감</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-line">
              {list.data?.content.map((a) => (
                <tr
                  key={a.id}
                  onClick={() => setId(a.id)}
                  className={cn('cursor-pointer hover:bg-subtle', a.id === id && 'bg-accent-soft hover:bg-accent-soft')}
                  aria-selected={a.id === id}
                >
                  <td className="px-3 py-2 text-ink-muted">#{a.id}</td>
                  <td className="max-w-56 truncate px-3 py-2 font-medium">
                    <button type="button" className="truncate text-left hover:underline" onClick={() => setId(a.id)}>
                      {a.title}
                    </button>
                  </td>
                  <td className="px-3 py-2 text-right font-semibold whitespace-nowrap">{won(a.currentPrice)}</td>
                  <td className="px-3 py-2 text-right">{a.bidCount}</td>
                  <td className="px-3 py-2 whitespace-nowrap text-ink-muted">{formatDateTime(a.endAt)}</td>
                </tr>
              ))}
              {list.isPending && (
                <tr>
                  <td colSpan={5} className="px-3 py-6 text-center text-ink-muted">불러오는 중</td>
                </tr>
              )}
              {list.data?.content.length === 0 && (
                <tr>
                  <td colSpan={5} className="px-3 py-6 text-center text-ink-muted">이 상태의 경매가 없어요</td>
                </tr>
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
                description: '최고 입찰자의 포인트가 풀리고 판매자와 최고 입찰자에게 알림이 가요.',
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
                <td className="px-3 py-2 text-ink-muted">{formatDateTime(b.bidAt)}</td>
              </tr>
            ))}
            {bids.data?.content.length === 0 && (
              <tr>
                <td colSpan={3} className="px-3 py-6 text-center text-ink-muted">
                  입찰이 없어요
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </Card>
  )
}

function TradeAdmin() {
  const confirm = useConfirm()
  const [value, setValue] = useState('')
  const cancel = useMutation({
    mutationFn: (id: number) => endpoints.trades.adminCancel(id),
    onSuccess: (_, id) => toast.success(`거래 #${id}을 취소하고 환불했어요`),
    onError: (e) => toast.error(e instanceof ApiError ? e.message : '취소하지 못했어요'),
  })
  return (
    <Card className="p-5 sm:p-6">
      <p className="text-sm text-ink-soft">구매확정 전 거래를 취소하면 구매자에게 포인트를 환불해요. 거래 번호는 알림이나 신고 내용에서 확인해요.</p>
      <form
        className="mt-4 flex gap-2"
        onSubmit={async (e) => {
          e.preventDefault()
          const id = Number(value)
          if (!id) return
          const ok = await confirm({ title: `거래 #${id}을 취소할까요?`, description: '구매자에게 환불되고 되돌릴 수 없어요.', confirmText: '거래 취소', tone: 'danger' })
          if (ok) cancel.mutate(id)
        }}
      >
        <Input inputMode="numeric" placeholder="거래 번호" aria-label="거래 번호" value={value} onChange={(e) => setValue(e.target.value.replace(/\D/g, ''))} />
        <Button type="submit" variant="danger" className="h-11" loading={cancel.isPending}>
          취소·환불
        </Button>
      </form>
    </Card>
  )
}
