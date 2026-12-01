import { useNavigate } from 'react-router-dom'
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { BellOff } from 'lucide-react'
import { PagedList } from '@/components/ui/list'
import { Card, PageHeader } from '@/components/ui/misc'
import { NotificationRow, notificationsKey } from '@/features/notifications/NotificationBell'
import { notificationLink } from '@/features/notifications/notificationMeta'
import { endpoints } from '@/lib/endpoints'
import type { Notification } from '@/lib/types'

export function NotificationsPage() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const query = useInfiniteQuery({
    queryKey: [...notificationsKey, 'all'],
    queryFn: ({ pageParam }) => endpoints.notifications.list({ page: pageParam, size: 20 }),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.hasNext ? last.page + 1 : undefined),
  })
  const markRead = useMutation({
    mutationFn: (id: number) => endpoints.notifications.read(id),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: notificationsKey }),
  })

  const open = (n: Notification) => {
    if (!n.read) markRead.mutate(n.id)
    const link = notificationLink(n)
    if (link) navigate(link)
  }

  return (
    <div className="mx-auto max-w-2xl">
      <PageHeader title="알림" description="입찰, 낙찰, 배송 소식을 모아 봤어요. 새 알림은 실시간으로 도착해요." />
      <PagedList query={query} empty={{ icon: <BellOff className="size-6" />, title: '아직 알림이 없어요', description: '입찰하거나 경매를 등록하면 소식을 알려드릴게요.' }}>
        {(items) => (
          <Card className="divide-y divide-line overflow-hidden">
            {items.map((n) => (
              <NotificationRow key={n.id} n={n} onClick={() => open(n)} />
            ))}
          </Card>
        )}
      </PagedList>
    </div>
  )
}
