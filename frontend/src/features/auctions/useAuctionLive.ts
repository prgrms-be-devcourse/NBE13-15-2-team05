import { useEffect, useRef, useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { subscribeSse } from '@/lib/sse'
import type { AuctionDetail, AuctionLive } from '@/lib/types'

/**
 * 경매 현재가 실시간 구독 (GET /api/auctions/{id}/stream, 이벤트 이름 price).
 * 받은 값으로 상세 캐시를 덮어쓰고 입찰 내역을 다시 불러온다. 가격이 바뀐 순간을 flashKey로 알려준다
 */
export function useAuctionLive(auctionId: number, enabled: boolean) {
  const queryClient = useQueryClient()
  const [flashKey, setFlashKey] = useState(0)
  const [lastExtended, setLastExtended] = useState(false)
  const lastPrice = useRef<number | null>(null)

  useEffect(() => {
    if (!enabled) return
    return subscribeSse(`/api/auctions/${auctionId}/stream`, {
      price: (raw) => {
        const live = raw as AuctionLive
        queryClient.setQueryData<AuctionDetail>(['auction', auctionId], (prev) =>
          prev
            ? {
                ...prev,
                currentPrice: live.currentPrice,
                minimumNextBid: live.minimumNextBid,
                bidCount: live.bidCount,
                endAt: live.endAt,
                status: live.status,
                extendCount: live.extended ? prev.extendCount + 1 : prev.extendCount,
              }
            : prev,
        )
        if (lastPrice.current !== null && lastPrice.current !== live.currentPrice) {
          setFlashKey((k) => k + 1)
          queryClient.invalidateQueries({ queryKey: ['auction', auctionId, 'bids'] })
        }
        if (live.extended) setLastExtended(true)
        lastPrice.current = live.currentPrice
        // 마감·낙찰로 상태가 바뀌면 판매자·최고 입찰자 표시 등 전체를 다시 받는다
        if (live.status !== 'ACTIVE') queryClient.invalidateQueries({ queryKey: ['auction', auctionId] })
      },
    })
  }, [auctionId, enabled, queryClient])

  return { flashKey, lastExtended }
}
