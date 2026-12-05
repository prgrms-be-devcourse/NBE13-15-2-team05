import { createBrowserRouter, RouterProvider, ScrollRestoration, Outlet } from 'react-router-dom'
import { GuestOnly, RequireAuth } from '@/auth/guards'
import { AppLayout } from '@/components/layout/AppLayout'
import { AdminPage } from '@/pages/AdminPage'
import { AuctionDetailPage } from '@/pages/auction/AuctionDetailPage'
import { AuctionFormPage } from '@/pages/auction/AuctionFormPage'
import { ChatPage } from '@/pages/chat/ChatPage'
import { LoginPage } from '@/pages/auth/LoginPage'
import { SignupPage } from '@/pages/auth/SignupPage'
import { HomePage } from '@/pages/HomePage'
import { MePage } from '@/pages/me/MePage'
import { MyAuctionsPage, MyBidsPage } from '@/pages/me/MyActivityPages'
import { PointsPage } from '@/pages/me/PointsPage'
import { NotFoundPage } from '@/pages/NotFoundPage'
import { NotificationsPage } from '@/pages/NotificationsPage'
import { TradeDetailPage, TradesPage } from '@/pages/trade/TradePages'

function Root() {
  return (
    <>
      <ScrollRestoration />
      <Outlet />
    </>
  )
}

const auth = (el: React.ReactNode) => <RequireAuth>{el}</RequireAuth>

const router = createBrowserRouter([
  {
    element: <Root />,
    children: [
      {
        element: <AppLayout />,
        children: [
          { path: '/', element: <HomePage /> },
          { path: '/login', element: <GuestOnly><LoginPage /></GuestOnly> },
          { path: '/signup', element: <GuestOnly><SignupPage /></GuestOnly> },
          { path: '/auctions/new', element: auth(<AuctionFormPage />) },
          { path: '/auctions/:id', element: <AuctionDetailPage /> },
          { path: '/auctions/:id/edit', element: auth(<AuctionFormPage />) },
          { path: '/me', element: auth(<MePage />) },
          { path: '/me/points', element: auth(<PointsPage />) },
          { path: '/me/bids', element: auth(<MyBidsPage />) },
          { path: '/me/auctions', element: auth(<MyAuctionsPage />) },
          { path: '/trades', element: auth(<TradesPage />) },
          { path: '/trades/:id', element: auth(<TradeDetailPage />) },
          { path: '/notifications', element: auth(<NotificationsPage />) },
          { path: '/chats', element: auth(<ChatPage />) },
          { path: '/chats/:tradeId', element: auth(<ChatPage />) },
          { path: '/admin', element: <RequireAuth admin><AdminPage /></RequireAuth> },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
])

export default function App() {
  return <RouterProvider router={router} />
}
