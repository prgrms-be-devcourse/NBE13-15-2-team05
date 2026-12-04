import type { ApiEnvelope, ApiErrorBody, LoginResponse } from './types'

/** 서버 에러를 화면에서 다루기 쉽게 감싼다. code는 백엔드 에러코드(BID_TOO_LOW 등) */
export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly fieldErrors: ApiErrorBody['fieldErrors']

  constructor(status: number, body: ApiErrorBody | null) {
    super(body?.message ?? '요청을 처리하지 못했어요. 잠시 후 다시 시도해 주세요.')
    this.status = status
    this.code = body?.code ?? (status === 0 ? 'NETWORK' : 'UNKNOWN')
    this.fieldErrors = body?.fieldErrors ?? []
  }

  fieldError(field: string): string | undefined {
    return this.fieldErrors.find((f) => f.field === field)?.reason
  }
}

// ---- 액세스 토큰 ----
// XSS로 읽히지 않도록 메모리에만 둔다. 새로고침하면 사라지므로 앱 시작 때 refresh 쿠키로 다시 받는다
let accessToken: string | null = null
const listeners = new Set<(token: string | null) => void>()

export const tokenStore = {
  get: () => accessToken,
  set(token: string | null) {
    accessToken = token
    listeners.forEach((l) => l(token))
  },
  subscribe(listener: (token: string | null) => void) {
    listeners.add(listener)
    return () => listeners.delete(listener)
  },
}

// 동시에 여러 요청이 401을 받아도 재발급은 한 번만 한다 (리프레시 토큰은 1회용)
let refreshing: Promise<string | null> | null = null

export function refreshAccessToken(): Promise<string | null> {
  if (!refreshing) {
    refreshing = fetch('/api/auth/reissue', { method: 'POST', credentials: 'include' })
      .then(async (res) => {
        if (!res.ok) return null
        const body = (await res.json()) as ApiEnvelope<LoginResponse>
        return body.data?.accessToken ?? null
      })
      .catch(() => null)
      .then((token) => {
        tokenStore.set(token)
        return token
      })
      .finally(() => {
        refreshing = null
      })
  }
  return refreshing
}

type RequestOptions = {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE'
  body?: unknown
  query?: Record<string, string | number | boolean | null | undefined>
  /** 인증 API처럼 401에서 재발급을 시도하지 않을 요청 */
  skipRefresh?: boolean
  signal?: AbortSignal
}

function buildUrl(path: string, query?: RequestOptions['query']) {
  if (!query) return path
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null && value !== '') params.append(key, String(value))
  }
  const qs = params.toString()
  return qs ? `${path}?${qs}` : path
}

async function send(path: string, options: RequestOptions): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  // 파일 업로드(FormData)는 브라우저가 boundary까지 넣은 Content-Type을 직접 정한다
  const isForm = options.body instanceof FormData
  if (options.body !== undefined && !isForm) headers['Content-Type'] = 'application/json'
  const token = tokenStore.get()
  if (token) headers.Authorization = `Bearer ${token}`

  return fetch(buildUrl(path, options.query), {
    method: options.method ?? 'GET',
    headers,
    body: options.body === undefined ? undefined : isForm ? (options.body as FormData) : JSON.stringify(options.body),
    credentials: 'include',
    signal: options.signal,
  })
}

async function parse<T>(res: Response): Promise<T> {
  if (res.status === 204) return undefined as T
  let body: ApiEnvelope<T> | null = null
  try {
    body = (await res.json()) as ApiEnvelope<T>
  } catch {
    // 바디가 없거나 JSON이 아님
  }
  if (!res.ok || !body || body.success === false) {
    throw new ApiError(res.status, body?.error ?? null)
  }
  return body.data as T
}

export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  let res: Response
  try {
    res = await send(path, options)
  } catch (e) {
    if ((e as Error).name === 'AbortError') throw e
    throw new ApiError(0, { code: 'NETWORK', message: '서버에 연결할 수 없어요. 네트워크를 확인해 주세요.', fieldErrors: [] })
  }

  if (res.status === 401 && !options.skipRefresh) {
    const token = await refreshAccessToken()
    if (token) res = await send(path, options)
  }
  return parse<T>(res)
}
