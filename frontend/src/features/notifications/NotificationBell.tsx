import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bell, BellOff, CheckCheck } from 'lucide-react'
import { useAuth } from '@/auth/AuthProvider'
import { notificationsKey } from '@/features/stream/UserStream'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { relativeTime } from '@/lib/format'
import type { Notification } from '@/lib/types'
import { notificationLink, notificationMeta, toneClass } from './notificationMeta'

export { notificationsKey }

/** 헤더의 알림 종. 실시간 수신은 UserStream이 하고, 여기서는 최근 알림을 보여준다 */
export function NotificationBell() {
  const { isLoggedIn } = useAuth()
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLDivElement>(null)
  const navigate = useNavigate()
  const location = useLocation()

  const { data } = useQuery({
    queryKey: [...notificationsKey, 'recent'],
    queryFn: () => endpoints.notifications.list({ page: 0, size: 8 }),
    enabled: isLoggedIn,
  })
  const items = data?.content ?? []
  const unread = items.filter((n) => !n.read).length

  useEffect(() => setOpen(false), [location.pathname])

  useEffect(() => {
    if (!open) return
    const onDown = (e: MouseEvent) => !ref.current?.contains(e.target as Node) && setOpen(false)
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false)
    document.addEventListener('mousedown', onDown)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onDown)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  const markRead = useMutation({
    mutationFn: (id: number) => endpoints.notifications.read(id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: notificationsKey }),
  })
  const readAll = useMutation({
    mutationFn: endpoints.notifications.readAll,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: notificationsKey }),
  })

  const onItemClick = (n: Notification) => {
    if (!n.read) markRead.mutate(n.id)
    const link = notificationLink(n)
    if (link) navigate(link)
    setOpen(false)
  }

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-label={unread ? `알림 ${unread}개 안 읽음` : '알림'}
        aria-expanded={open}
        className="relative grid size-9 place-items-center rounded-lg text-ink-soft hover:bg-subtle hover:text-ink"
      >
        <Bell className="size-[19px]" />
        {unread > 0 && (
          <span className="num absolute top-1 right-1 grid min-w-4 place-items-center rounded-full bg-danger px-1 text-[10px] leading-4 font-bold text-white ring-2 ring-surface">
            {unread > 9 ? '9+' : unread}
          </span>
        )}
      </button>

      {open && (
        <div className="absolute right-0 mt-2 w-[min(22rem,calc(100vw-2rem))] animate-slide-in overflow-hidden rounded-xl border border-line bg-surface shadow-pop">
          <div className="flex items-center justify-between px-4 py-3">
            <p className="text-sm font-semibold">알림</p>
            <div className="flex items-center gap-3">
              {unread > 0 && (
                <button
                  type="button"
                  onClick={() => readAll.mutate()}
                  disabled={readAll.isPending}
                  className="inline-flex items-center gap-1 text-xs font-medium text-ink-muted hover:text-ink"
                >
                  <CheckCheck className="size-3.5" aria-hidden />
                  모두 읽음
                </button>
              )}
              <Link to="/notifications" className="text-xs font-medium text-accent hover:underline">
                전체 보기
              </Link>
            </div>
          </div>
          <div className="max-h-[60vh] overflow-y-auto border-t border-line">
            {items.length === 0 ? (
              <div className="flex flex-col items-center gap-2 px-4 py-10 text-center text-sm text-ink-muted">
                <BellOff className="size-6" aria-hidden />
                새 소식이 오면 여기에 보여요
              </div>
            ) : (
              <ul>
                {items.map((n) => (
                  <li key={n.id}>
                    <NotificationRow n={n} onClick={() => onItemClick(n)} />
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}
    </div>
  )
}

export function NotificationRow({ n, onClick, className }: { n: Notification; onClick: () => void; className?: string }) {
  const meta = notificationMeta[n.type]
  const Icon = meta.icon
  return (
    <button
      type="button"
      onClick={onClick}
      className={cn('flex w-full items-start gap-3 px-4 py-3 text-left transition-colors hover:bg-subtle', !n.read && 'bg-accent-soft/40', className)}
    >
      <span className={cn('mt-0.5 grid size-8 shrink-0 place-items-center rounded-full', toneClass[meta.tone])}>
        <Icon className="size-4" aria-hidden />
      </span>
      <span className="min-w-0 flex-1">
        <span className={cn('block text-sm leading-snug', n.read ? 'text-ink-soft' : 'font-medium text-ink')}>{n.message}</span>
        <span className="mt-1 block text-xs text-ink-muted">{relativeTime(n.createdAt)}</span>
      </span>
      {!n.read && <span className="mt-2 size-2 shrink-0 rounded-full bg-accent" aria-label="안 읽음" />}
    </button>
  )
}
