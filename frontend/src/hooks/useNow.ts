import { useEffect, useState } from 'react'

/** 남은 시간 표시용 현재 시각. 화면에 보이는 카운트다운이 모두 같은 박자로 움직이도록 한 타이머를 공유한다 */
const subscribers = new Set<(now: number) => void>()
let timer: ReturnType<typeof setInterval> | null = null

function subscribe(fn: (now: number) => void) {
  subscribers.add(fn)
  if (!timer) timer = setInterval(() => subscribers.forEach((s) => s(Date.now())), 1000)
  return () => {
    subscribers.delete(fn)
    if (subscribers.size === 0 && timer) {
      clearInterval(timer)
      timer = null
    }
  }
}

export function useNow(enabled = true) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => (enabled ? subscribe(setNow) : undefined), [enabled])
  return now
}
