import { useNavigate, useSearchParams } from 'react-router-dom'
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { BellOff, CheckCheck, Trash2 } from 'lucide-react'
import { toast } from 'sonner'
import { Button } from '@/components/ui/button'
import { PagedList } from '@/components/ui/list'
import { Card, PageHeader } from '@/components/ui/misc'
import { Select } from '@/components/ui/select'
import { NotificationRow, notificationsKey } from '@/features/notifications/NotificationBell'
import { notificationLink, notificationTypeLabels } from '@/features/notifications/notificationMeta'
import { endpoints } from '@/lib/endpoints'
import type { Notification, NotificationType } from '@/lib/types'

const TYPE_OPTIONS = [
  { value: '', label: '모든 알림' },
  ...(Object.entries(notificationTypeLabels) as [NotificationType, string][]).map(([value, label]) => ({ value, label })),
]

export function NotificationsPage() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [params, setParams] = useSearchParams()
  const type = (params.get('type') as NotificationType | null) ?? undefined

  const query = useInfiniteQuery({
    queryKey: [...notificationsKey, 'all', type ?? 'ALL'],
    queryFn: ({ pageParam }) => endpoints.notifications.list({ type, page: pageParam, size: 20 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  })
  const refresh = () => queryClient.invalidateQueries({ queryKey: notificationsKey })

  const markRead = useMutation({ mutationFn: (id: number) => endpoints.notifications.read(id), onSuccess: refresh })
  const readAll = useMutation({
    mutationFn: endpoints.notifications.readAll,
    onSuccess: (res) => {
      toast.success(res.updatedCount > 0 ? `알림 ${res.updatedCount}개를 읽음으로 바꿨어요` : '안 읽은 알림이 없어요')
      refresh()
    },
  })
  const remove = useMutation({
    mutationFn: (id: number) => endpoints.notifications.remove(id),
    onSuccess: () => {
      toast.success('알림을 지웠어요')
      refresh()
    },
    onError: (e) => toast.error(e.message),
  })

  const open = (n: Notification) => {
    if (!n.read) markRead.mutate(n.id)
    const link = notificationLink(n)
    if (link) navigate(link)
  }

  return (
    <div className="mx-auto max-w-2xl">
      <PageHeader
        title="알림"
        description="입찰, 낙찰, 배송 소식을 모아 봤어요. 새 알림은 실시간으로 도착해요."
        actions={
          <Button variant="outline" size="sm" onClick={() => readAll.mutate()} loading={readAll.isPending}>
            <CheckCheck className="size-4" aria-hidden />
            모두 읽음
          </Button>
        }
      />
      <div className="mb-3 flex justify-end">
        <Select
          size="sm"
          aria-label="알림 유형"
          className="w-44"
          value={type ?? ''}
          onChange={(e) => setParams(e.target.value ? { type: e.target.value } : {}, { replace: true })}
          options={TYPE_OPTIONS}
        />
      </div>
      <PagedList
        query={query}
        empty={{
          icon: <BellOff className="size-6" />,
          title: type ? `${notificationTypeLabels[type]} 알림이 없어요` : '아직 알림이 없어요',
          description: type ? '다른 유형을 골라 보세요.' : '입찰하거나 경매를 등록하면 소식을 알려드릴게요.',
        }}
      >
        {(items) => (
          <Card className="divide-y divide-line overflow-hidden">
            {items.map((n) => (
              <div key={n.id} className="group relative">
                <NotificationRow n={n} onClick={() => open(n)} className="pr-14 sm:pr-4 sm:group-hover:pr-14" />
                {/* 지우기는 행 클릭(이동)과 겹치지 않게 따로 둔다. 키보드로도 닿도록 포커스되면 보인다 */}
                <button
                  type="button"
                  aria-label="알림 지우기"
                  onClick={() => remove.mutate(n.id)}
                  disabled={remove.isPending && remove.variables === n.id}
                  className="absolute top-1/2 right-3 grid size-8 -translate-y-1/2 place-items-center rounded-lg bg-surface text-ink-muted opacity-100 shadow-sm transition-opacity hover:text-danger focus-visible:opacity-100 sm:opacity-0 sm:group-hover:opacity-100"
                >
                  <Trash2 className="size-4" />
                </button>
              </div>
            ))}
          </Card>
        )}
      </PagedList>
    </div>
  )
}
