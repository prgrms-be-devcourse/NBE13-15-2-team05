import { useEffect, useRef, type ReactNode } from 'react'
import type { InfiniteData, UseInfiniteQueryResult } from '@tanstack/react-query'
import { ChevronLeft, ChevronRight } from 'lucide-react'
import { Button } from './button'
import { Card, EmptyState, Skeleton } from './misc'
import { cn } from '@/lib/cn'
import type { Page } from '@/lib/types'

/**
 * 무한 스크롤 감지기. 화면 아래에 닿으면 다음 페이지를 부른다.
 * 감지가 안 되는 환경(키보드 사용자 등)을 위해 버튼도 함께 둔다
 */
export function LoadMore({ hasNext, loading, onLoad }: { hasNext: boolean; loading: boolean; onLoad: () => void }) {
  const ref = useRef<HTMLDivElement>(null)
  const onLoadRef = useRef(onLoad)
  onLoadRef.current = onLoad

  useEffect(() => {
    const el = ref.current
    if (!el || !hasNext || loading) return
    const observer = new IntersectionObserver((entries) => entries[0]?.isIntersecting && onLoadRef.current(), { rootMargin: '400px 0px' })
    observer.observe(el)
    return () => observer.disconnect()
  }, [hasNext, loading])

  if (!hasNext) return null
  return (
    <div ref={ref} className="mt-6 flex justify-center">
      <Button variant="ghost" size="sm" onClick={onLoad} loading={loading}>
        {loading ? '불러오는 중' : '더 보기'}
      </Button>
    </div>
  )
}

/** 페이지네이션 목록 공통 처리: 로딩 → 오류 → 빈 상태 → 목록 → 무한 스크롤 */
export function PagedList<T>({
  query,
  empty,
  children,
}: {
  query: UseInfiniteQueryResult<InfiniteData<Page<T>>, Error>
  empty: { icon?: ReactNode; title: string; description?: string; action?: ReactNode }
  children: (items: T[]) => ReactNode
}) {
  if (query.isPending) return <ListSkeleton />
  if (query.isError) {
    return (
      <Card>
        <EmptyState title="목록을 불러오지 못했어요" description={query.error.message} action={<Button onClick={() => query.refetch()}>다시 시도</Button>} />
      </Card>
    )
  }
  const items = query.data.pages.flatMap((p) => p.content)
  if (items.length === 0) {
    return (
      <Card>
        <EmptyState {...empty} />
      </Card>
    )
  }
  return (
    <>
      {children(items)}
      <LoadMore hasNext={query.hasNextPage} loading={query.isFetchingNextPage} onLoad={() => query.fetchNextPage()} />
    </>
  )
}

export function ListSkeleton({ rows = 4 }: { rows?: number }) {
  return (
    <Card className="space-y-3 p-4">
      {Array.from({ length: rows }, (_, i) => (
        <Skeleton key={i} className="h-14" />
      ))}
    </Card>
  )
}

/** 번호형 페이지 이동. 운영자 표처럼 위치를 기억해야 하는 목록에 쓴다 (page는 0부터) */
export function Pagination({ page, totalPages, onChange, className }: { page: number; totalPages: number; onChange: (page: number) => void; className?: string }) {
  if (totalPages <= 1) return null
  const windowSize = 5
  const start = Math.max(0, Math.min(page - Math.floor(windowSize / 2), totalPages - windowSize))
  const pages = Array.from({ length: Math.min(windowSize, totalPages) }, (_, i) => start + i)
  const btn = 'num grid h-8 min-w-8 place-items-center rounded-lg px-2 text-[13px] font-medium transition-colors disabled:pointer-events-none disabled:opacity-40'
  return (
    <nav aria-label="페이지" className={cn('flex items-center justify-center gap-1', className)}>
      <button type="button" className={cn(btn, 'text-ink-muted hover:bg-subtle')} onClick={() => onChange(page - 1)} disabled={page === 0} aria-label="이전 페이지">
        <ChevronLeft className="size-4" />
      </button>
      {pages.map((p) => (
        <button
          key={p}
          type="button"
          aria-current={p === page ? 'page' : undefined}
          onClick={() => onChange(p)}
          className={cn(btn, p === page ? 'bg-ink text-surface' : 'text-ink-soft hover:bg-subtle')}
        >
          {p + 1}
        </button>
      ))}
      <button type="button" className={cn(btn, 'text-ink-muted hover:bg-subtle')} onClick={() => onChange(page + 1)} disabled={page >= totalPages - 1} aria-label="다음 페이지">
        <ChevronRight className="size-4" />
      </button>
    </nav>
  )
}
