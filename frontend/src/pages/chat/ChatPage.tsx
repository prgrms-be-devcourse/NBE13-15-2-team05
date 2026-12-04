import { useEffect, useLayoutEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useInfiniteQuery, useMutation, useQueryClient, type InfiniteData } from '@tanstack/react-query'
import { ArrowLeft, Lock, MessagesSquare, Receipt, SendHorizontal } from 'lucide-react'
import { LinkButton } from '@/components/layout/AppLayout'
import { Button } from '@/components/ui/button'
import { Card, EmptyState, Skeleton } from '@/components/ui/misc'
import { useChatRooms } from '@/features/chat/useChatRooms'
import { chatMessagesKey, chatRoomsKey } from '@/features/stream/UserStream'
import { ApiError } from '@/lib/api'
import { cn } from '@/lib/cn'
import { endpoints } from '@/lib/endpoints'
import { parseServerDate, relativeTime } from '@/lib/format'
import type { ChatMessage, ChatMessagePage, ChatRoom } from '@/lib/types'

const MAX_LENGTH = 1000 // R-123
const PAGE_SIZE = 30

/**
 * 거래 채팅 (R-120 ~ R-126). 넓은 화면은 왼쪽 방 목록 + 오른쪽 대화, 좁은 화면은 목록과 대화를 오간다.
 * 받기는 UserStream(SSE)이 캐시를 새로 고치고, 보내기는 REST로 한다
 */
export function ChatPage() {
  const { tradeId: param } = useParams()
  const tradeId = param ? Number(param) : null
  const rooms = useChatRooms()
  const room = rooms.data?.find((r) => r.tradeId === tradeId)

  return (
    <div>
      <Card className="grid h-[calc(100dvh-10rem)] min-h-[480px] overflow-hidden md:grid-cols-[320px_minmax(0,1fr)]">
        <aside className={cn('flex min-h-0 flex-col border-line md:border-r', tradeId !== null && 'hidden md:flex')} aria-label="채팅 목록">
          <div className="border-b border-line px-4 py-3.5">
            <h1 className="text-base font-bold">채팅</h1>
            <p className="text-xs text-ink-muted">거래 상대와 1:1로 이야기해요</p>
          </div>
          <RoomList rooms={rooms.data} loading={rooms.isPending} error={rooms.error} activeId={tradeId} />
        </aside>
        <section className={cn('flex min-h-0 flex-col', tradeId === null && 'hidden md:flex')}>
          {tradeId === null ? (
            <EmptyState className="m-auto" icon={<MessagesSquare className="size-6" />} title="대화를 골라 주세요" description="왼쪽 목록에서 거래를 고르면 대화가 열려요." />
          ) : (
            <Room key={tradeId} tradeId={tradeId} room={room} />
          )}
        </section>
      </Card>
    </div>
  )
}

function RoomList({ rooms, loading, error, activeId }: { rooms: ChatRoom[] | undefined; loading: boolean; error: Error | null; activeId: number | null }) {
  if (loading) {
    return (
      <div className="space-y-2 p-3">
        {Array.from({ length: 4 }, (_, i) => (
          <Skeleton key={i} className="h-16" />
        ))}
      </div>
    )
  }
  if (error) return <EmptyState title="목록을 불러오지 못했어요" description={error.message} />
  if (!rooms?.length) {
    return (
      <EmptyState
        icon={<MessagesSquare className="size-6" />}
        title="아직 대화가 없어요"
        description="낙찰받거나 내 경매가 팔리면 거래 상대와 채팅할 수 있어요."
        action={<LinkButton to="/" variant="primary" size="md">경매 둘러보기</LinkButton>}
      />
    )
  }
  return (
    <ul className="min-h-0 flex-1 divide-y divide-line overflow-y-auto">
      {rooms.map((r) => (
        <li key={r.tradeId}>
          <Link
            to={`/chats/${r.tradeId}`}
            aria-current={r.tradeId === activeId ? 'page' : undefined}
            className={cn('flex gap-3 px-4 py-3 transition-colors hover:bg-subtle', r.tradeId === activeId && 'bg-accent-soft/60 hover:bg-accent-soft/60')}
          >
            <span className="grid size-10 shrink-0 place-items-center rounded-full bg-subtle text-sm font-bold text-ink-soft">{r.counterpartNickname.slice(0, 1)}</span>
            <span className="min-w-0 flex-1">
              <span className="flex items-baseline justify-between gap-2">
                <span className="truncate text-sm font-semibold">{r.counterpartNickname}</span>
                {r.lastMessageAt && <span className="shrink-0 text-[11px] text-ink-muted">{relativeTime(r.lastMessageAt)}</span>}
              </span>
              <span className="block truncate text-xs text-ink-muted">{r.auctionTitle}</span>
              <span className="mt-0.5 flex items-center justify-between gap-2">
                <span className={cn('truncate text-[13px]', r.unreadCount > 0 ? 'font-medium text-ink' : 'text-ink-soft')}>
                  {r.lastMessage ?? (r.writable ? '먼저 인사를 건네 보세요' : '대화 없음')}
                </span>
                {r.unreadCount > 0 ? (
                  <span className="num grid min-w-5 shrink-0 place-items-center rounded-full bg-accent px-1.5 text-[11px] leading-5 font-bold text-white" aria-label={`안 읽은 메시지 ${r.unreadCount}개`}>
                    {r.unreadCount > 99 ? '99+' : r.unreadCount}
                  </span>
                ) : (
                  !r.writable && <Lock className="size-3 shrink-0 text-ink-muted" aria-label="읽기 전용" />
                )}
              </span>
            </span>
          </Link>
        </li>
      ))}
    </ul>
  )
}

function Room({ tradeId, room }: { tradeId: number; room: ChatRoom | undefined }) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const scrollRef = useRef<HTMLDivElement>(null)
  const stickToBottom = useRef(true)
  const prevHeight = useRef<number | null>(null)
  const lastRead = useRef<number | null>(null)

  const messages = useInfiniteQuery({
    queryKey: chatMessagesKey(tradeId),
    queryFn: ({ pageParam }) => endpoints.chats.messages(tradeId, { before: pageParam, size: PAGE_SIZE }),
    initialPageParam: undefined as number | undefined,
    // 첫 페이지가 가장 최근 메시지. 더 이전 것은 가장 오래된 메시지 id를 커서로 부른다 (R-125)
    getNextPageParam: (last) => (last.hasMore ? last.messages[0]?.id : undefined),
  })
  const list: ChatMessage[] = messages.data ? [...messages.data.pages].reverse().flatMap((p) => p.messages) : []
  const lastId = list.at(-1)?.id ?? null

  // 새 메시지가 오면, 바닥을 보고 있을 때만 아래로 따라간다. 이전 메시지를 불러오면 보던 위치를 지킨다
  useLayoutEffect(() => {
    const el = scrollRef.current
    if (!el) return
    if (prevHeight.current !== null) {
      el.scrollTop += el.scrollHeight - prevHeight.current
      prevHeight.current = null
    } else if (stickToBottom.current) {
      el.scrollTop = el.scrollHeight
    }
  }, [list.length])

  // 마지막으로 본 메시지를 서버에 알려 안 읽은 개수를 지운다 (R-124)
  useEffect(() => {
    if (lastId === null || lastRead.current === lastId) return
    lastRead.current = lastId
    endpoints.chats
      .read(tradeId, lastId)
      .then(() => queryClient.invalidateQueries({ queryKey: chatRoomsKey }))
      .catch(() => {
        lastRead.current = null
      })
  }, [lastId, tradeId, queryClient])

  const loadOlder = () => {
    if (scrollRef.current) prevHeight.current = scrollRef.current.scrollHeight
    void messages.fetchNextPage()
  }

  const send = useMutation({
    mutationFn: (content: string) => endpoints.chats.send(tradeId, content),
    onSuccess: (msg) => {
      stickToBottom.current = true
      // 응답으로 받은 메시지를 바로 붙이고, 방 목록 미리보기는 새로 받는다
      queryClient.setQueryData<InfiniteData<ChatMessagePage, number | undefined>>(chatMessagesKey(tradeId), (prev) => {
        if (!prev) return prev
        const [first, ...rest] = prev.pages
        if (first.messages.some((m) => m.id === msg.id)) return prev
        return { ...prev, pages: [{ ...first, messages: [...first.messages, msg] }, ...rest] }
      })
      queryClient.invalidateQueries({ queryKey: chatRoomsKey })
    },
  })

  const denied = messages.error instanceof ApiError && (messages.error.code === 'CHAT_NOT_PARTICIPANT' || messages.error.code === 'TRADE_NOT_FOUND')
  const writable = room?.writable ?? false

  return (
    <>
      <header className="flex items-center gap-3 border-b border-line px-3 py-2.5 sm:px-4">
        <Button variant="ghost" size="icon" className="md:hidden" aria-label="채팅 목록으로" onClick={() => navigate('/chats')}>
          <ArrowLeft className="size-5" />
        </Button>
        <div className="min-w-0 flex-1">
          <p className="truncate text-[15px] font-semibold">{room?.counterpartNickname ?? '대화'}</p>
          <p className="truncate text-xs text-ink-muted">{room?.auctionTitle}</p>
        </div>
        <LinkButton to={`/trades/${tradeId}`} variant="outline">
          <Receipt className="size-3.5" aria-hidden />
          거래 보기
        </LinkButton>
      </header>

      <div
        ref={scrollRef}
        onScroll={(e) => {
          const el = e.currentTarget
          stickToBottom.current = el.scrollHeight - el.scrollTop - el.clientHeight < 80
        }}
        className="min-h-0 flex-1 overflow-y-auto bg-canvas px-3 py-4 sm:px-5"
        role="log"
        aria-live="polite"
        aria-label="대화 내용"
      >
        {messages.isPending ? (
          <div className="space-y-3">
            <Skeleton className="h-10 w-2/3" />
            <Skeleton className="ml-auto h-10 w-1/2" />
            <Skeleton className="h-10 w-3/5" />
          </div>
        ) : messages.isError ? (
          <EmptyState title={denied ? '이 대화를 볼 수 없어요' : '대화를 불러오지 못했어요'} description={messages.error.message} />
        ) : list.length === 0 ? (
          <EmptyState
            icon={<MessagesSquare className="size-6" />}
            title="첫 메시지를 보내 보세요"
            description="배송 일정이나 상품 상태를 물어볼 수 있어요. 연락처는 거래 화면에서도 볼 수 있어요."
          />
        ) : (
          <>
            {messages.hasNextPage && (
              <div className="mb-3 flex justify-center">
                <Button variant="ghost" size="sm" onClick={loadOlder} loading={messages.isFetchingNextPage}>
                  이전 메시지 보기
                </Button>
              </div>
            )}
            <MessageList list={list} />
          </>
        )}
      </div>

      {!denied && <Composer writable={writable} known={room !== undefined} sending={send.isPending} onSend={(c) => send.mutateAsync(c)} />}
    </>
  )
}

const dayFormat = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', month: 'long', day: 'numeric', weekday: 'short' })
const timeFormat = new Intl.DateTimeFormat('ko-KR', { timeZone: 'Asia/Seoul', hour: 'numeric', minute: '2-digit' })

/** 날짜가 바뀌면 구분선을 넣고, 같은 사람이 1분 안에 이어 보낸 메시지는 시각을 마지막 것에만 붙인다 */
function MessageList({ list }: { list: ChatMessage[] }) {
  return (
    <ol className="space-y-1">
      {list.map((m, i) => {
        const at = parseServerDate(m.sentAt)
        const prev = list[i - 1]
        const next = list[i + 1]
        const day = dayFormat.format(at)
        const newDay = !prev || dayFormat.format(parseServerDate(prev.sentAt)) !== day
        const time = timeFormat.format(at)
        const showTime = !next || next.mine !== m.mine || timeFormat.format(parseServerDate(next.sentAt)) !== time
        return (
          <li key={m.id}>
            {newDay && (
              <p className="my-4 flex items-center gap-3 text-[11px] text-ink-muted before:h-px before:flex-1 before:bg-line after:h-px after:flex-1 after:bg-line">{day}</p>
            )}
            <div className={cn('flex items-end gap-1.5', m.mine ? 'flex-row-reverse' : 'flex-row', !showTime && 'mb-0.5')}>
              <p
                className={cn(
                  'max-w-[75%] rounded-2xl px-3.5 py-2 text-[14px] leading-relaxed break-words whitespace-pre-wrap',
                  m.mine ? 'rounded-br-md bg-accent text-white' : 'rounded-bl-md border border-line bg-surface text-ink',
                )}
              >
                {m.content}
              </p>
              {showTime && (
                <time dateTime={m.sentAt} className="shrink-0 pb-0.5 text-[10px] text-ink-muted">
                  {time}
                </time>
              )}
            </div>
          </li>
        )
      })}
    </ol>
  )
}

function Composer({ writable, known, sending, onSend }: { writable: boolean; known: boolean; sending: boolean; onSend: (content: string) => Promise<unknown> }) {
  const [text, setText] = useState('')
  const [error, setError] = useState<string | null>(null)
  const ref = useRef<HTMLTextAreaElement>(null)

  if (known && !writable) {
    return (
      <p className="flex items-center justify-center gap-1.5 border-t border-line px-4 py-3.5 text-[13px] text-ink-muted">
        <Lock className="size-3.5" aria-hidden />
        구매확정되거나 취소된 거래라 대화를 볼 수만 있어요
      </p>
    )
  }

  const submit = async (e?: FormEvent) => {
    e?.preventDefault()
    const content = text.trim()
    if (!content || sending) return
    if (content.length > MAX_LENGTH) return setError(`메시지는 ${MAX_LENGTH.toLocaleString()}자까지 보낼 수 있어요`)
    try {
      await onSend(content)
      setText('')
      setError(null)
      ref.current?.focus()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : '메시지를 보내지 못했어요')
    }
  }

  // Enter로 보내고 Shift+Enter로 줄을 바꾼다. 한글 조합 중 Enter는 무시한다
  const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault()
      void submit()
    }
  }

  const near = text.length > MAX_LENGTH * 0.9
  return (
    <form onSubmit={submit} className="border-t border-line bg-surface px-3 py-2.5 sm:px-4">
      {error && (
        <p role="alert" className="mb-1.5 text-[13px] text-danger">
          {error}
        </p>
      )}
      <div className="flex items-end gap-2">
        <textarea
          ref={ref}
          rows={1}
          value={text}
          maxLength={MAX_LENGTH}
          onChange={(e) => {
            setText(e.target.value)
            setError(null)
          }}
          onKeyDown={onKeyDown}
          placeholder="메시지를 입력하세요"
          aria-label="메시지"
          className="max-h-32 min-h-10 flex-1 resize-none rounded-[10px] border border-line-strong bg-surface px-3.5 py-2 text-[14px] leading-6 outline-none [field-sizing:content] focus:border-accent focus:ring-3 focus:ring-accent/15"
        />
        <Button type="submit" variant="primary" size="icon" className="size-10" aria-label="보내기" loading={sending} disabled={!text.trim()}>
          {!sending && <SendHorizontal className="size-4" />}
        </Button>
      </div>
      {near && <p className="num mt-1 text-right text-[11px] text-ink-muted">{text.length}/{MAX_LENGTH}</p>}
    </form>
  )
}
