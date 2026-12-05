import { useEffect, useState } from 'react'
import { endpoints } from '@/lib/endpoints'

export type Availability = 'idle' | 'checking' | 'available' | 'taken'

/**
 * 이메일·닉네임 중복을 입력하는 동안 미리 확인한다 (가입·수정 전에 실패를 막는다).
 * 입력이 멈추고 0.4초 뒤에 묻고, 형식이 틀리거나(valid=false) 지금 내 값과 같으면 묻지 않는다.
 * 최종 판단은 서버 저장 때 다시 하므로 여기 결과는 안내용이다
 */
export function useAvailability(kind: 'email' | 'nickname', value: string, { valid, current }: { valid: boolean; current?: string }) {
  const [state, setState] = useState<Availability>('idle')
  const trimmed = value.trim()

  useEffect(() => {
    if (!valid || !trimmed || trimmed === current) {
      setState('idle')
      return
    }
    setState('checking')
    let cancelled = false
    const timer = setTimeout(async () => {
      try {
        const res = kind === 'email' ? await endpoints.auth.checkEmail(trimmed) : await endpoints.auth.checkNickname(trimmed)
        if (!cancelled) setState(res.available ? 'available' : 'taken')
      } catch {
        if (!cancelled) setState('idle') // 확인 실패는 막지 않는다. 저장할 때 서버가 다시 본다
      }
    }, 400)
    return () => {
      cancelled = true
      clearTimeout(timer)
    }
  }, [kind, trimmed, valid, current])

  return state
}

/** Field의 hint 자리에 넣을 문구 */
export function availabilityHint(state: Availability, label: string): string | undefined {
  if (state === 'checking') return '확인하는 중…'
  if (state === 'available') return `사용할 수 있는 ${label}이에요`
  return undefined
}
