import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import {
  ChevronDown,
  Gavel,
  LogOut,
  MessagesSquare,
  Moon,
  Package,
  Plus,
  Receipt,
  Shield,
  Sun,
  UserRound,
  Wallet,
} from 'lucide-react'
import { useAuth } from '@/auth/AuthProvider'
import { Button } from '@/components/ui/button'
import { NotificationBell } from '@/features/notifications/NotificationBell'
import { UserStream } from '@/features/stream/UserStream'
import { useChatRooms } from '@/features/chat/useChatRooms'
import { useTheme } from '@/hooks/useTheme'
import { cn } from '@/lib/cn'
import { points } from '@/lib/format'

export function AppLayout() {
  return (
    <div className="flex min-h-dvh flex-col">
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-50 focus:rounded-lg focus:bg-surface focus:px-3 focus:py-2">
        본문으로 건너뛰기
      </a>
      <Header />
      <UserStream />
      <main id="main" className="mx-auto w-full max-w-6xl flex-1 px-4 py-6 sm:px-6 sm:py-8">
        <Outlet />
      </main>
      <footer className="border-t border-line py-6 text-center text-xs text-ink-muted">
        경매장 · 프로그래머스 백엔드 데브코스 5팀 · 가상 포인트로만 거래해요
      </footer>
    </div>
  )
}

function Header() {
  const { isLoggedIn, me, bootstrapping } = useAuth()
  const { theme, toggle } = useTheme()

  return (
    <header className="sticky top-0 z-30 border-b border-line bg-surface/85 backdrop-blur-md">
      <div className="mx-auto flex h-16 max-w-6xl items-center gap-3 px-4 sm:px-6">
        <Link to="/" className="flex items-center gap-2 font-bold tracking-tight text-ink">
          <span className="grid size-8 place-items-center rounded-lg bg-accent text-white">
            <Gavel className="size-[18px]" aria-hidden />
          </span>
          <span className="text-[17px]">경매장</span>
        </Link>

        <nav className="ml-4 hidden items-center gap-1 md:flex" aria-label="주요 메뉴">
          <TopLink to="/">둘러보기</TopLink>
          {isLoggedIn && <TopLink to="/me/bids">내 입찰</TopLink>}
          {isLoggedIn && <TopLink to="/trades">거래</TopLink>}
          {isLoggedIn && <ChatLink />}
        </nav>

        <div className="ml-auto flex items-center gap-1.5">
          <Button variant="ghost" size="icon" onClick={toggle} aria-label={theme === 'dark' ? '밝은 화면으로' : '어두운 화면으로'}>
            {theme === 'dark' ? <Sun className="size-[18px]" /> : <Moon className="size-[18px]" />}
          </Button>

          {bootstrapping ? (
            <div className="h-9 w-28 animate-pulse rounded-lg bg-subtle" />
          ) : isLoggedIn && me ? (
            <>
              <Link
                to="/me/points"
                className="num hidden items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-sm font-semibold text-ink hover:bg-subtle sm:flex"
                title="사용 가능 포인트"
              >
                <Wallet className="size-4 text-accent" aria-hidden />
                {points(me.availableBalance)}
              </Link>
              <NotificationBell />
              <LinkButton to="/auctions/new" variant="primary" className="hidden sm:inline-flex">
                <Plus className="size-4" aria-hidden />
                판매하기
              </LinkButton>
              <UserMenu />
            </>
          ) : (
            <>
              <LinkButton to="/login" variant="ghost">
                로그인
              </LinkButton>
              <LinkButton to="/signup" variant="primary">
                회원가입
              </LinkButton>
            </>
          )}
        </div>
      </div>
    </header>
  )
}

/** 안 읽은 메시지 수를 함께 보여주는 채팅 메뉴. 새 메시지는 UserStream이 목록을 새로 받아 반영한다 */
function ChatLink() {
  const rooms = useChatRooms()
  const unread = rooms.data?.reduce((sum, r) => sum + r.unreadCount, 0) ?? 0
  return (
    <TopLink to="/chats" badge={unread}>
      채팅
    </TopLink>
  )
}

function TopLink({ to, children, badge = 0 }: { to: string; children: string; badge?: number }) {
  return (
    <NavLink
      to={to}
      end={to === '/'}
      className={({ isActive }) =>
        cn('inline-flex items-center gap-1.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors', isActive ? 'text-ink' : 'text-ink-muted hover:text-ink')
      }
    >
      {children}
      {badge > 0 && (
        <span className="num grid min-w-4.5 place-items-center rounded-full bg-accent px-1 text-[10px] leading-4.5 font-bold text-white" aria-label={`안 읽은 메시지 ${badge}개`}>
          {badge > 99 ? '99+' : badge}
        </span>
      )}
    </NavLink>
  )
}

export function LinkButton({
  to,
  variant = 'secondary',
  size = 'sm',
  className,
  children,
}: {
  to: string
  variant?: 'primary' | 'secondary' | 'ghost' | 'outline'
  size?: 'sm' | 'md' | 'lg'
  className?: string
  children: React.ReactNode
}) {
  const variants = {
    primary: 'bg-accent text-white hover:bg-accent-hover',
    secondary: 'bg-subtle text-ink hover:bg-line',
    outline: 'border border-line-strong bg-surface text-ink hover:bg-subtle',
    ghost: 'text-ink-soft hover:bg-subtle hover:text-ink',
  }
  const sizes = { sm: 'h-8 px-3 text-[13px] rounded-lg', md: 'h-10 px-4 text-sm rounded-[10px]', lg: 'h-12 px-5 text-[15px] rounded-xl' }
  return (
    <Link to={to} className={cn('inline-flex items-center justify-center gap-1.5 font-medium whitespace-nowrap transition-colors', variants[variant], sizes[size], className)}>
      {children}
    </Link>
  )
}

function UserMenu() {
  const { me, isAdmin, logout } = useAuth()
  const [open, setOpen] = useState(false)
  const ref = useRef<HTMLDivElement>(null)
  const navigate = useNavigate()
  const location = useLocation()

  useEffect(() => setOpen(false), [location.pathname])

  useEffect(() => {
    if (!open) return
    const onDown = (e: MouseEvent) => {
      if (!ref.current?.contains(e.target as Node)) setOpen(false)
    }
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false)
    document.addEventListener('mousedown', onDown)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onDown)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  if (!me) return null

  const items = [
    { to: '/auctions/new', label: '판매하기', icon: Plus, mobileOnly: true },
    { to: '/me', label: '내 정보', icon: UserRound },
    { to: '/me/points', label: '포인트', icon: Wallet },
    { to: '/me/bids', label: '내 입찰', icon: Gavel },
    { to: '/me/auctions', label: '내 경매', icon: Package },
    { to: '/trades', label: '거래', icon: Receipt },
    { to: '/chats', label: '채팅', icon: MessagesSquare },
  ]

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        aria-haspopup="menu"
        aria-expanded={open}
        className="flex items-center gap-1.5 rounded-lg py-1 pr-1.5 pl-1 hover:bg-subtle"
      >
        <span className="grid size-8 place-items-center rounded-full bg-accent-soft text-[13px] font-bold text-accent-ink">
          {me.nickname.slice(0, 1)}
        </span>
        <ChevronDown className="size-4 text-ink-muted" aria-hidden />
      </button>
      {open && (
        <div role="menu" className="absolute right-0 mt-2 w-60 animate-slide-in rounded-xl border border-line bg-surface p-1.5 shadow-pop">
          <div className="px-3 py-2.5">
            <p className="truncate text-sm font-semibold">{me.nickname}</p>
            <p className="truncate text-xs text-ink-muted">{me.email}</p>
            <p className="num mt-2 text-xs text-ink-soft">
              사용 가능 <b className="text-ink">{points(me.availableBalance)}</b>
              {me.lockedBalance > 0 && <> · 묶임 {points(me.lockedBalance)}</>}
            </p>
          </div>
          <div className="my-1 h-px bg-line" />
          {items.map(({ to, label, icon: Icon, mobileOnly }) => (
            <Link key={to} to={to} role="menuitem" className={cn('flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm text-ink-soft hover:bg-subtle hover:text-ink', mobileOnly && 'sm:hidden')}>
              <Icon className="size-4" aria-hidden />
              {label}
            </Link>
          ))}
          {isAdmin && (
            <Link to="/admin" role="menuitem" className="flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm text-ink-soft hover:bg-subtle hover:text-ink">
              <Shield className="size-4" aria-hidden />
              운영자 관리
            </Link>
          )}
          <div className="my-1 h-px bg-line" />
          <button
            type="button"
            role="menuitem"
            onClick={async () => {
              await logout()
              navigate('/')
            }}
            className="flex w-full items-center gap-2.5 rounded-lg px-3 py-2 text-sm text-ink-soft hover:bg-subtle hover:text-ink"
          >
            <LogOut className="size-4" aria-hidden />
            로그아웃
          </button>
        </div>
      )}
    </div>
  )
}
