import { useEffect, useState } from 'react'
import { useInfiniteQuery } from '@tanstack/react-query'
import { useSearchParams } from 'react-router-dom'
import { PackageSearch, RefreshCw, Search, X } from 'lucide-react'
import { useAuth } from '@/auth/AuthProvider'
import { LinkButton } from '@/components/layout/AppLayout'
import { Button } from '@/components/ui/button'
import { EmptyState } from '@/components/ui/misc'
import { LoadMore } from '@/components/ui/list'
import { Select } from '@/components/ui/select'
import { AuctionCard, AuctionCardSkeleton } from '@/features/auctions/AuctionCard'
import { categoryFilterOptions, useCategoryTree } from '@/features/categories/useCategories'
import { endpoints } from '@/lib/endpoints'

const SORTS = [
  { value: 'endAt,asc', label: '마감 임박순' },
  { value: 'createdAt,desc', label: '최신 등록순' },
  { value: 'currentPrice,asc', label: '낮은 가격순' },
  { value: 'currentPrice,desc', label: '높은 가격순' },
] as const
type Sort = (typeof SORTS)[number]['value']

const PAGE_SIZE = 12
/** 검색어는 2~50자 (R-130). 1자는 보내지 않고 안내만 한다 */
const KEYWORD_MIN = 2
const KEYWORD_MAX = 50

export function HomePage() {
  const { isLoggedIn } = useAuth()
  const [params, setParams] = useSearchParams()
  const categoryId = params.get('category') ? Number(params.get('category')) : undefined
  const sort = (SORTS.find((s) => s.value === params.get('sort'))?.value ?? 'endAt,asc') as Sort
  const keyword = params.get('q') ?? ''

  const update = (key: string, value: string | undefined) => {
    const next = new URLSearchParams(params)
    if (value) next.set(key, value)
    else next.delete(key)
    setParams(next, { replace: true })
  }

  const categories = useCategoryTree()

  const auctions = useInfiniteQuery({
    queryKey: ['auctions', { categoryId, sort, keyword }],
    queryFn: ({ pageParam }) =>
      endpoints.auctions.list({ categoryId, status: 'ACTIVE', keyword: keyword || undefined, sort, page: pageParam, size: PAGE_SIZE }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
    refetchInterval: 30_000,
  })

  const items = auctions.data?.pages.flatMap((p) => p.content) ?? []
  const total = auctions.data?.pages[0]?.totalElements

  return (
    <div>
      <section className="mb-8 overflow-hidden rounded-card border border-line bg-surface px-6 py-7 sm:px-8 sm:py-9">
        <p className="text-sm font-semibold text-accent">가상 포인트 경매</p>
        <h1 className="mt-1.5 text-[26px] leading-tight font-bold tracking-tight sm:text-3xl">
          원하는 물건, 원하는 가격에
          <br className="sm:hidden" /> 입찰해 보세요
        </h1>
        <p className="mt-2 max-w-xl text-sm text-ink-muted sm:text-[15px]">
          입찰한 포인트는 낙찰 전까지 안전하게 묶여 있고, 더 높은 입찰이 오면 바로 돌려받아요. 마감 직전 입찰이 오면 마감 시간이 늘어나요.
        </p>
        {!isLoggedIn && (
          <div className="mt-5 flex gap-2">
            <LinkButton to="/signup" variant="primary" size="md">
              시작하기
            </LinkButton>
            <LinkButton to="/login" variant="outline" size="md">
              로그인
            </LinkButton>
          </div>
        )}
      </section>

      <div className="sticky top-16 z-20 -mx-4 mb-5 border-b border-line bg-canvas/90 px-4 py-3 backdrop-blur-md sm:-mx-6 sm:px-6">
        <div className="flex flex-wrap items-center gap-2">
          <SearchBox value={keyword} onSubmit={(q) => update('q', q || undefined)} />
          <Select
            size="sm"
            aria-label="카테고리"
            className="min-w-0 flex-1 sm:w-48 sm:flex-none"
            value={categoryId ? String(categoryId) : ''}
            onChange={(e) => update('category', e.target.value || undefined)}
            options={[{ value: '', label: '전체 카테고리' }, ...categoryFilterOptions(categories.data)]}
          />
          <Select
            size="sm"
            aria-label="정렬"
            className="min-w-0 flex-1 sm:w-40 sm:flex-none"
            value={sort}
            onChange={(e) => update('sort', e.target.value === 'endAt,asc' ? undefined : e.target.value)}
            options={[...SORTS]}
          />
        </div>
      </div>

      <div className="mb-4 flex items-center justify-between">
        <p className="text-sm text-ink-muted">
          {keyword ? (
            <>
              ‘<b className="text-ink">{keyword}</b>’ 검색 결과 <b className="num text-ink">{total ?? '-'}</b>개
            </>
          ) : (
            <>
              진행 중인 경매 <b className="num text-ink">{total ?? '-'}</b>개
            </>
          )}
        </p>
        <Button variant="ghost" size="sm" onClick={() => auctions.refetch()} loading={auctions.isRefetching && !auctions.isFetchingNextPage}>
          {!auctions.isRefetching && <RefreshCw className="size-3.5" aria-hidden />}
          새로고침
        </Button>
      </div>

      {auctions.isPending ? (
        <Grid>
          {Array.from({ length: 8 }, (_, i) => (
            <AuctionCardSkeleton key={i} />
          ))}
        </Grid>
      ) : auctions.isError ? (
        <EmptyState
          title="경매를 불러오지 못했어요"
          description={auctions.error.message}
          action={<Button onClick={() => auctions.refetch()}>다시 시도</Button>}
        />
      ) : items.length === 0 ? (
        <EmptyState
          icon={<PackageSearch className="size-6" />}
          title={keyword ? `‘${keyword}’에 맞는 경매가 없어요` : categoryId ? '이 카테고리에는 진행 중인 경매가 없어요' : '진행 중인 경매가 아직 없어요'}
          description={keyword ? '다른 검색어로 찾거나 카테고리를 바꿔 보세요.' : '첫 경매를 등록하고 입찰을 받아 보세요.'}
          action={
            keyword || categoryId ? (
              <Button variant="primary" onClick={() => setParams({}, { replace: true })}>
                전체 경매 보기
              </Button>
            ) : (
              <LinkButton to={isLoggedIn ? '/auctions/new' : '/login?next=/auctions/new'} variant="primary" size="md">
                경매 등록하기
              </LinkButton>
            )
          }
        />
      ) : (
        <>
          <Grid>
            {items.map((a) => (
              <AuctionCard key={a.id} auction={a} />
            ))}
          </Grid>
          <LoadMore hasNext={auctions.hasNextPage} loading={auctions.isFetchingNextPage} onLoad={() => auctions.fetchNextPage()} />
        </>
      )}
    </div>
  )
}

function Grid({ children }: { children: React.ReactNode }) {
  return <div className="grid grid-cols-2 gap-3 sm:gap-4 md:grid-cols-3 lg:grid-cols-4">{children}</div>
}

/** 제목 검색. Enter로 찾고, 1자면 보내지 않고 바로 안내한다 (R-130) */
function SearchBox({ value, onSubmit }: { value: string; onSubmit: (q: string) => void }) {
  const [input, setInput] = useState(value)
  const [hint, setHint] = useState<string | null>(null)
  useEffect(() => setInput(value), [value])

  return (
    <form
      role="search"
      className="relative w-full sm:w-72"
      onSubmit={(e) => {
        e.preventDefault()
        const q = input.trim()
        if (q && q.length < KEYWORD_MIN) return setHint(`${KEYWORD_MIN}자 이상 입력해 주세요`)
        setHint(null)
        onSubmit(q)
      }}
    >
      <Search className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-ink-muted" aria-hidden />
      <input
        type="search"
        aria-label="경매 제목 검색"
        aria-describedby={hint ? 'search-hint' : undefined}
        maxLength={KEYWORD_MAX}
        placeholder="찾는 물건을 검색해 보세요"
        value={input}
        onChange={(e) => {
          setInput(e.target.value)
          setHint(null)
        }}
        className="h-9 w-full rounded-[10px] border border-line-strong bg-surface pr-8 pl-9 text-[13px] outline-none placeholder:text-ink-muted focus:border-accent focus:ring-3 focus:ring-accent/15 [&::-webkit-search-cancel-button]:hidden"
      />
      {input && (
        <button
          type="button"
          aria-label="검색어 지우기"
          onClick={() => {
            setInput('')
            setHint(null)
            onSubmit('')
          }}
          className="absolute top-1/2 right-2 grid size-5 -translate-y-1/2 place-items-center rounded-full text-ink-muted hover:bg-subtle hover:text-ink"
        >
          <X className="size-3.5" />
        </button>
      )}
      {hint && (
        <p id="search-hint" role="alert" className="absolute top-full left-0 mt-1 rounded-md bg-ink px-2 py-1 text-xs text-surface shadow-pop">
          {hint}
        </p>
      )}
    </form>
  )
}
