import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router'
import { isLoggedIn, useLogout, useMe } from '../api/auth'
import { isDemo } from '../demo'
import ErrorBoundary from './ErrorBoundary'
import { linkClass } from './form'
import LoginNeededBanner from './LoginNeededBanner'

const menu = [
  { to: '/', label: '홈' },
  { to: '/products', label: '상품' },
  { to: '/boards', label: '커뮤니티' },
  { to: '/inquiry', label: '고객문의' },
]

const userMenu = 'hover:text-silk'

export default function Layout() {
  const { data: me } = useMe()
  const loggedIn = isLoggedIn(me)
  const logout = useLogout()
  const navigate = useNavigate()
  const { pathname } = useLocation()

  return (
    <div className="flex min-h-screen flex-col">
      {isDemo() && (
        <p className="border-b bg-board text-sm text-silk-dim">
          <span className="mx-auto block max-w-5xl px-4 py-2">
            예시 데이터로 운영하는 체험 사이트입니다. 상품과 가격은 실제가 아닙니다.{' '}
            <Link to="/about" className={`whitespace-nowrap text-silk ${linkClass}`}>
              자세히
            </Link>
          </span>
        </p>
      )}
      <header className="border-b">
        <div className="mx-auto flex max-w-5xl flex-wrap items-center gap-x-6 gap-y-2 whitespace-nowrap px-4 py-3">
          <Link to="/" className="flex items-center gap-2 text-lg font-semibold tracking-tight">
            {/* 로고는 16px 격자라 32px(2배)에서 선이 흐려지지 않는다 */}
            <img src="/logo.svg" alt="" className="size-8" />
            StockRadar
          </Link>
          <nav className="order-last flex w-full gap-4 text-sm sm:order-none sm:w-auto">
            {menu.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to === '/'}
                className={({ isActive }) =>
                  isActive
                    ? 'font-semibold underline decoration-silk decoration-2 underline-offset-8'
                    : 'text-silk-dim hover:text-silk'
                }
              >
                {item.label}
              </NavLink>
            ))}
          </nav>
          <div className="ml-auto flex gap-4 text-sm text-silk-dim">
            {/* 사용자 정보를 받기 전에는 로그인 메뉴를 그리지 않는다 (깜빡임 방지) */}
            {me &&
              (loggedIn ? (
                <>
                  <Link to="/wishlist" className={userMenu}>
                    관심상품
                  </Link>
                  <Link to="/profile" className={userMenu}>
                    내 정보
                  </Link>
                  {me.role === 'ADMIN' && (
                    <Link to="/admin/inquiries" className={userMenu}>
                      문의 관리
                    </Link>
                  )}
                  <button type="button" className={userMenu} onClick={() => logout.mutate(undefined, { onSettled: () => navigate('/') })}>
                    로그아웃
                  </button>
                </>
              ) : (
                <Link to="/login" className={userMenu}>
                  로그인
                </Link>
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

      <footer className="border-t text-xs text-silk-dim">
        <div className="mx-auto flex max-w-5xl gap-4 px-4 py-4">
          <span>© StockRadar</span>
          <Link to="/about" className="hover:text-silk">
            소개
          </Link>
          <Link to="/privacy" className="hover:text-silk">
            개인정보 처리방침
          </Link>
        </div>
      </footer>
    </div>
  )
}
