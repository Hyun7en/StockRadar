import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { isLoggedIn, useLogout, useMe } from '../api/auth'
import { isDemo } from '../demo'
import ErrorBoundary from './ErrorBoundary'
import LoginNeededBanner from './LoginNeededBanner'

const menu = [
  { to: '/', label: '홈' },
  { to: '/products', label: '상품' },
  { to: '/boards', label: '커뮤니티' },
  { to: '/inquiry', label: '고객문의' },
]

export default function Layout() {
  const { data: me } = useMe()
  const loggedIn = isLoggedIn(me)
  const logout = useLogout()
  const navigate = useNavigate()
  const { pathname } = useLocation()

  return (
    <div className="flex min-h-screen flex-col bg-gray-50 text-gray-900">
      {isDemo() && (
        <p className="bg-amber-100 px-4 py-2 text-center text-sm text-amber-900">
          예시 데이터로 운영하는 체험 사이트입니다. 상품과 가격은 실제가 아닙니다.{' '}
          <Link to="/about" className="whitespace-nowrap underline">
            자세히
          </Link>
        </p>
      )}
      <header className="border-b bg-white">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center gap-x-6 gap-y-2 whitespace-nowrap px-4 py-3">
          <Link to="/" className="flex items-center gap-2 font-bold">
            <img src="/logo.jpg" alt="" className="h-8 w-8 rounded" />
            StockRadar
          </Link>
          <nav className="order-last flex w-full gap-4 text-sm sm:order-none sm:w-auto">
            {menu.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to === '/'}
                className={({ isActive }) => (isActive ? 'font-semibold text-blue-600' : 'hover:text-blue-600')}
              >
                {item.label}
              </NavLink>
            ))}
          </nav>
          <div className="ml-auto flex gap-4 text-sm">
            {/* 사용자 정보를 받기 전에는 로그인 메뉴를 그리지 않는다 (깜빡임 방지) */}
            {me &&
              (loggedIn ? (
                <>
                  <Link to="/wishlist">관심상품</Link>
                  <Link to="/profile">내 정보</Link>
                  {me.role === 'ADMIN' && <Link to="/admin/inquiries">문의 관리</Link>}
                  <button type="button" onClick={() => logout.mutate(undefined, { onSettled: () => navigate('/') })}>
                    로그아웃
                  </button>
                </>
              ) : (
                <Link to="/login">로그인</Link>
              ))}
          </div>
        </div>
      </header>
      <LoginNeededBanner />

      <main className="mx-auto w-full max-w-5xl flex-1 px-4 py-8">
        <ErrorBoundary resetKey={pathname}>
          <Outlet />
        </ErrorBoundary>
      </main>

      <footer className="flex justify-center gap-4 border-t bg-white py-4 text-xs text-gray-500">
        <span>© StockRadar</span>
        <Link to="/about" className="hover:underline">
          소개
        </Link>
        <Link to="/privacy" className="hover:underline">
          개인정보 처리방침
        </Link>
      </footer>
    </div>
  )
}
