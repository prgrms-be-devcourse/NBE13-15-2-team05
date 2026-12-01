import { useRef, type ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { Loader2 } from 'lucide-react'
import { useAuth } from './AuthProvider'

export function FullPageSpinner() {
  return (
    <div className="grid min-h-[50vh] place-items-center text-ink-muted">
      <Loader2 className="size-6 animate-spin" aria-label="불러오는 중" />
    </div>
  )
}

/** 로그인이 필요한 화면. 로그인 후 원래 가려던 곳으로 돌아온다 */
export function RequireAuth({ children, admin = false }: { children: ReactNode; admin?: boolean }) {
  const { bootstrapping, isLoggedIn, isAdmin } = useAuth()
  const location = useLocation()

  if (bootstrapping) return <FullPageSpinner />
  if (!isLoggedIn) {
    return <Navigate to={`/login?next=${encodeURIComponent(location.pathname + location.search)}`} replace />
  }
  if (admin && !isAdmin) return <Navigate to="/" replace />
  return <>{children}</>
}

/**
 * 로그인한 사람은 볼 필요 없는 화면 (로그인, 회원가입).
 * 들어올 때 이미 로그인돼 있을 때만 홈으로 보낸다. 이 화면에서 막 로그인한 경우의 이동은 화면이 정한다
 */
export function GuestOnly({ children }: { children: ReactNode }) {
  const { bootstrapping, isLoggedIn } = useAuth()
  // 로그인 상태 복원이 끝난 첫 순간의 값만 기억한다
  const loggedInOnEnter = useRef<boolean | null>(null)
  if (bootstrapping) return <FullPageSpinner />
  if (loggedInOnEnter.current === null) loggedInOnEnter.current = isLoggedIn
  if (loggedInOnEnter.current) return <Navigate to="/" replace />
  return <>{children}</>
}
