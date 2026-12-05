import { useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import { useQueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { meQueryKey, useAuth } from '@/auth/AuthProvider'
import { notificationLink } from '@/features/notifications/notificationMeta'
import { subscribeSse } from '@/lib/sse'
import type { ChatMessage, Notification } from '@/lib/types'

export const notificationsKey = ['notifications'] as const
export const chatRoomsKey = ['chats'] as const
export const chatMessagesKey = (tradeId: number) => ['chat', tradeId] as const

/**
 * 로그인한 동안 열어 두는 내 스트림 (GET /api/notifications/stream) 하나로 알림과 채팅을 같이 받는다.
 * 화면은 그리지 않고, 받은 이벤트로 캐시를 새로 고치고 토스트를 띄운다. 앱 레이아웃에 한 번만 둔다
 */
export function UserStream() {
  const { isLoggedIn } = useAuth()
  const queryClient = useQueryClient()
  const navigate = useNavigate()

  useEffect(() => {
    if (!isLoggedIn) return
    return subscribeSse(
      '/api/notifications/stream',
      {
        notification: (raw) => {
          const n = raw as Notification
          queryClient.invalidateQueries({ queryKey: notificationsKey })
          // 낙찰·정산·환불·자동입찰 실패 같은 알림은 잔액이나 경매 상태가 바뀌므로 함께 새로 받는다
          queryClient.invalidateQueries({ queryKey: meQueryKey })
          if (n.refType === 'AUCTION' && n.refId) queryClient.invalidateQueries({ queryKey: ['auto-bid', n.refId] })
          const link = notificationLink(n)
          toast(n.message, { action: link ? { label: '보기', onClick: () => navigate(link) } : undefined })
        },
        // 채팅 이벤트에는 거래 id가 없어서 방 목록과 열려 있는 방을 모두 새로 받는다
        chat: (raw) => {
          const m = raw as ChatMessage
          queryClient.invalidateQueries({ queryKey: chatRoomsKey })
          queryClient.invalidateQueries({ queryKey: ['chat'] })
          if (!window.location.pathname.startsWith('/chats')) {
            toast(`새 메시지: ${m.content.length > 40 ? `${m.content.slice(0, 40)}…` : m.content}`, {
              action: { label: '채팅 열기', onClick: () => navigate('/chats') },
            })
          }
        },
      },
      { auth: true },
    )
  }, [isLoggedIn, queryClient, navigate])

  return null
}
