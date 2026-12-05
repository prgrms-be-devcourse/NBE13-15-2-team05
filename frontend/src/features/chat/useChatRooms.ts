import { useQuery } from '@tanstack/react-query'
import { chatRoomsKey } from '@/features/stream/UserStream'
import { endpoints } from '@/lib/endpoints'

/** 내 채팅방 목록. 새 메시지는 UserStream이 이 캐시를 새로 고친다. 놓친 이벤트를 메우려고 1분마다도 받는다 */
export function useChatRooms(enabled = true) {
  return useQuery({ queryKey: chatRoomsKey, queryFn: endpoints.chats.rooms, enabled, refetchInterval: 60_000 })
}
