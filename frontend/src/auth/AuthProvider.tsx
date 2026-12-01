import { createContext, useCallback, useContext, useEffect, useMemo, useState, useSyncExternalStore, type ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { refreshAccessToken, tokenStore } from '@/lib/api'
import { endpoints } from '@/lib/endpoints'
import type { Me } from '@/lib/types'

type AuthState = {
  /** 앱 시작 때 refresh 쿠키로 로그인 상태를 되살리는 중 */
  bootstrapping: boolean
  me: Me | undefined
  isLoggedIn: boolean
  isAdmin: boolean
  login: (email: string, password: string) => Promise<void>
  logout: () => Promise<void>
}

const AuthContext = createContext<AuthState | null>(null)

export const meQueryKey = ['me'] as const

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const token = useSyncExternalStore(tokenStore.subscribe, tokenStore.get)
  const [refreshing, setRefreshing] = useState(true)
  const [initialized, setInitialized] = useState(false)

  useEffect(() => {
    refreshAccessToken().finally(() => setRefreshing(false))
  }, [])

  const meQuery = useQuery({
    queryKey: meQueryKey,
    queryFn: endpoints.me.get,
    enabled: Boolean(token),
    staleTime: 30_000,
  })

  // 앱 시작 때 한 번만 '복원 중'으로 본다. 이후 로그인·로그아웃 중에는 화면을 갈아엎지 않는다
  useEffect(() => {
    if (!initialized && !refreshing && (!token || !meQuery.isPending)) setInitialized(true)
  }, [initialized, refreshing, token, meQuery.isPending])

  const login = useCallback(
    async (email: string, password: string) => {
      const res = await endpoints.auth.login(email, password)
      tokenStore.set(res.accessToken)
      await queryClient.fetchQuery({ queryKey: meQueryKey, queryFn: endpoints.me.get })
    },
    [queryClient],
  )

  const logout = useCallback(async () => {
    try {
      await endpoints.auth.logout()
    } finally {
      tokenStore.set(null)
      queryClient.clear()
    }
  }, [queryClient])

  const value = useMemo<AuthState>(() => {
    const me = token ? meQuery.data : undefined
    return {
      bootstrapping: !initialized,
      me,
      isLoggedIn: Boolean(token && me),
      isAdmin: me?.role === 'ADMIN',
      login,
      logout,
    }
  }, [initialized, token, meQuery.data, login, logout])

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('AuthProvider 안에서만 쓸 수 있어요')
  return ctx
}
