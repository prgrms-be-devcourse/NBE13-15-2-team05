// 서버 시각은 오프셋 없는 한국 시간(LocalDateTime)이다. 브라우저 시간대와 상관없이 KST로 해석한다
export function parseServerDate(value: string): Date {
  // 날짜만 온 값(LocalDate, 예: 통계의 2026-12-05)은 그날 0시로 본다
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) return new Date(`${value}T00:00:00+09:00`)
  return new Date(/[zZ]|[+-]\d{2}:?\d{2}$/.test(value) ? value : `${value}+09:00`)
}

const wonFormatter = new Intl.NumberFormat('ko-KR')

export function won(value: number | null | undefined): string {
  if (value === null || value === undefined) return '-'
  return `${wonFormatter.format(value)}원`
}

export function points(value: number): string {
  return `${wonFormatter.format(value)}P`
}

export function num(value: number): string {
  return wonFormatter.format(value)
}

/** 입력창 문자열에서 숫자만 뽑는다. "1,000원" → 1000 */
export function parseAmount(input: string): number | null {
  const digits = input.replace(/[^\d]/g, '')
  return digits ? Number(digits) : null
}

const dateTime = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  month: 'long',
  day: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
})

const fullDate = new Intl.DateTimeFormat('ko-KR', {
  timeZone: 'Asia/Seoul',
  year: 'numeric',
  month: 'long',
  day: 'numeric',
})

export function formatDateTime(value: string | null | undefined): string {
  return value ? dateTime.format(parseServerDate(value)) : '-'
}

export function formatDate(value: string | null | undefined): string {
  return value ? fullDate.format(parseServerDate(value)) : '-'
}

export function relativeTime(value: string, now = Date.now()): string {
  const diff = Math.round((now - parseServerDate(value).getTime()) / 1000)
  if (diff < 10) return '방금'
  if (diff < 60) return `${diff}초 전`
  if (diff < 3600) return `${Math.floor(diff / 60)}분 전`
  if (diff < 86400) return `${Math.floor(diff / 3600)}시간 전`
  if (diff < 86400 * 7) return `${Math.floor(diff / 86400)}일 전`
  return formatDate(value)
}

export type Remaining = {
  totalMs: number
  ended: boolean
  /** 10분 이내: 마감 임박 */
  urgent: boolean
  /** 1시간 이내: 초 단위 표시 */
  ticking: boolean
  label: string
}

export function remaining(endAt: string, now = Date.now()): Remaining {
  const totalMs = parseServerDate(endAt).getTime() - now
  if (totalMs <= 0) return { totalMs: 0, ended: true, urgent: false, ticking: false, label: '마감' }

  const s = Math.floor(totalMs / 1000)
  const days = Math.floor(s / 86400)
  const hours = Math.floor((s % 86400) / 3600)
  const minutes = Math.floor((s % 3600) / 60)
  const seconds = s % 60
  const pad = (n: number) => String(n).padStart(2, '0')

  let label: string
  if (days > 0) label = `${days}일 ${hours}시간`
  else if (hours > 0) label = `${hours}시간 ${minutes}분`
  else label = `${pad(minutes)}:${pad(seconds)}`

  return { totalMs, ended: false, urgent: totalMs <= 10 * 60 * 1000, ticking: totalMs < 3600 * 1000, label }
}

/** 백엔드 BidUnitPolicy와 같은 구간. 빠른 증액 버튼 단위에만 쓰고 최소 입찰가는 서버 값을 쓴다 */
export function bidUnit(price: number): number {
  if (price <= 9_999) return 500
  if (price <= 99_999) return 1_000
  if (price <= 999_999) return 5_000
  return 10_000
}

/** 백엔드 수수료 구간(10만 원 미만 5%, 이상 3%, 원 단위 미만 버림). 등록 화면의 예상 정산금 안내용 */
export function estimateFee(price: number): number {
  const rate = price <= 99_999 ? 0.05 : 0.03
  return Math.floor(price * rate)
}
