import { fetchEventSource, type EventSourceMessage } from '@microsoft/fetch-event-source'
import { refreshAccessToken, tokenStore } from './api'

class RetriableError extends Error {}
class FatalError extends Error {}
/** 토큰을 새로 받았으니 새 헤더로 처음부터 다시 연결한다 (fetchEventSource는 시작 때 헤더를 복사해 둔다) */
class ReauthError extends Error {}

/**
 * SSE 구독. 기본 EventSource는 Authorization 헤더를 넣을 수 없어 fetch 기반으로 연다.
 * 끊기면 지수 백오프로 다시 붙고, 401이면 토큰을 재발급한 뒤 다시 붙는다. 반환값을 부르면 연결을 닫는다
 */
export function subscribeSse(
  url: string,
  handlers: Record<string, (data: unknown) => void>,
  options: { auth?: boolean } = {},
): () => void {
  const controller = new AbortController()
  let attempt = 0

  const run = async () => {
    const headers: Record<string, string> = { Accept: 'text/event-stream' }
    const token = tokenStore.get()
    if (options.auth && token) headers.Authorization = `Bearer ${token}`

    await fetchEventSource(url, {
      headers,
      credentials: 'include',
      signal: controller.signal,
      openWhenHidden: true,
      async onopen(res) {
        if (res.ok && res.headers.get('content-type')?.includes('text/event-stream')) {
          attempt = 0
          return
        }
        if (res.status === 401 && options.auth) {
          const next = await refreshAccessToken()
          if (next) throw new ReauthError('reauth')
        }
        if (res.status >= 400 && res.status < 500 && res.status !== 429) throw new FatalError(String(res.status))
        throw new RetriableError(String(res.status))
      },
      onmessage(msg: EventSourceMessage) {
        const handler = handlers[msg.event || 'message']
        if (!handler) return
        let data: unknown = msg.data
        try {
          data = JSON.parse(msg.data)
        } catch {
          // 문자열 데이터("ok")는 그대로 넘긴다
        }
        handler(data)
      },
      onclose() {
        throw new RetriableError('closed')
      },
      onerror(err) {
        if (err instanceof FatalError || err instanceof ReauthError) throw err
        attempt += 1
        return Math.min(30_000, 1000 * 2 ** Math.min(attempt, 5))
      },
    }).catch((err) => {
      // 재발급 후에는 다시 연결하고, 그 밖의 치명적 오류(권한 없음 등)면 조용히 멈춘다
      if (err instanceof ReauthError && !controller.signal.aborted) void run()
    })
  }

  void run()
  return () => controller.abort()
}
