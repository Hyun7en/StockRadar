import { useEffect, useRef } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigationType } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import { isDemo } from '../demo'
import ErrorBoundary from './ErrorBoundary'
import { linkClass } from './form'
import LoginNeededBanner from './LoginNeededBanner'
import Logo from './Logo'
import NotifyProvider from './NotifyProvider'
import ThemeToggle from './ThemeToggle'

const menu = [
  { to: '/', label: '홈' },
  { to: '/products', label: '상품' },
  { to: '/ai', label: 'AI용 추천' },
  { to: '/news', label: '뉴스' },
  { to: '/boards', label: '커뮤니티' },
  { to: '/inquiry', label: '고객문의' },
]

/** 헤더의 링크와 버튼. 누르는 높이 44px, 지금 화면은 굵은 글자 (NavLink가 aria-current도 붙인다) */
const menuItem = 'inline-flex min-h-11 items-center text-[15px]'
const menuLink = ({ isActive }: { isActive: boolean }) => `${menuItem} ${isActive ? 'font-semibold' : 'text-dim hover:text-ink'}`

export default function Layout() {
  const { data: me } = useMe()
  const loggedIn = isLoggedIn(me)
  const { pathname, state } = useLocation()
  const inAdmin = pathname.startsWith('/admin/')
  const inMyPage = /^\/(wishlist|profile)(\/|$)/.test(pathname)
  const navigationType = useNavigationType()

  // 긴 목록의 아래쪽에서 상품을 눌러도 새 화면은 위에서 시작한다. 뒤로 가기는 브라우저가 있던 자리로 되돌린다.
  // 목록의 조건처럼 경로는 같고 물음표 뒤만 바뀌거나, 옆의 목록에서 고르는 링크(keepScroll)면 그대로 둔다
  const shownPath = useRef(pathname)
  useEffect(() => {
    if (shownPath.current === pathname) return
    shownPath.current = pathname
    if (navigationType !== 'POP' && !state?.keepScroll) window.scrollTo(0, 0)
  }, [pathname, navigationType, state])

  return (
    <div className="flex min-h-screen flex-col">
      {isDemo() && (
        <p className="border-b bg-panel text-sm text-dim">
          <span className="mx-auto block max-w-280 px-6 py-2">
            예시 데이터로 운영하는 체험 사이트입니다. 상품과 가격은 실제가 아닙니다.{' '}
            <Link to="/about" className={`whitespace-nowrap text-ink ${linkClass}`}>
              자세히
            </Link>
          </span>
        </p>
      )}
      <header className="border-b">
        <div className="mx-auto flex max-w-280 flex-wrap items-center gap-x-7 whitespace-nowrap px-6 py-2.5">
          <Link to="/" className="flex min-h-11 items-center gap-2.5 text-[19px] font-semibold tracking-tight">
            <Logo />
            StockRadar
          </Link>
          {/*
            로그인 확인 뒤에 로그인 메뉴가 나타나도 높이가 그대로이게 줄을 정해 둔다.
            휴대폰은 로고·메뉴·로그인 세 줄, 넓어지면 메뉴만 아래로 내린 두 줄, 관리자 메뉴까지 들어가는 폭부터 한 줄.
            320px에서도 메뉴가 한 줄에 들어가게 휴대폰에서는 남는 폭만큼만 띄운다 (#271)
          */}
          <nav aria-label="메뉴" className="flex w-full gap-x-1.5 max-sm:max-w-78 max-sm:justify-between sm:gap-x-5.5 max-lg:sm:order-last lg:w-auto">
            {menu.map((item) => (
              <NavLink key={item.to} to={item.to} end={item.to === '/'} className={menuLink}>
                {item.label}
              </NavLink>
            ))}
          </nav>
          <div className="ml-auto flex items-center justify-end gap-x-2.5 max-sm:w-full sm:gap-x-4.5">
            {/* 사용자 정보를 받기 전에는 로그인 메뉴를 그리지 않는다 (깜빡임 방지) */}
            {me &&
              (loggedIn ? (
                <>
                  {me.role === 'ADMIN' && (
                    <Link to="/admin/inquiries" aria-current={inAdmin ? 'page' : undefined} className={menuLink({ isActive: inAdmin })}>
                      관리자
                    </Link>
                  )}
                  {/* 네 탭(/wishlist, /profile...)과 탈퇴 화면이 모두 내 정보다 (#263) */}
                  <Link to="/wishlist" aria-current={inMyPage ? 'page' : undefined} className={menuLink({ isActive: inMyPage })}>
                    내 정보
                  </Link>
                </>
              ) : (
                <NavLink to="/login" className={menuLink}>
                  로그인
                </NavLink>
              ))}
            <ThemeToggle />
          </div>
        </div>
      </header>
      <LoginNeededBanner />

      {/* 홈은 배너가 화면 폭을 다 쓰므로 여백을 스스로 정한다 */}
      <main className={pathname === '/' ? 'w-full flex-1' : 'mx-auto w-full max-w-280 flex-1 px-6 pt-10 pb-16'}>
        <NotifyProvider>
          <ErrorBoundary resetKey={pathname}>
            <Outlet />
          </ErrorBoundary>
        </NotifyProvider>
      </main>

      <footer className="border-t text-sm text-dim">
        <div className="mx-auto flex max-w-280 flex-wrap gap-x-5.5 gap-y-2 px-6 py-5.5">
          <span>© StockRadar</span>
          <Link to="/about" className="hover:text-ink">
            소개
          </Link>
          <Link to="/terms" className="hover:text-ink">
            이용약관
          </Link>
          <Link to="/privacy" className="font-semibold text-ink hover:underline">
            개인정보 처리방침
          </Link>
          <Link to="/inquiry" className="hover:text-ink">
            고객문의
          </Link>
          {isDemo() && <span className="sm:ml-auto">상품, 가격, 재고는 모두 예시입니다</span>}
        </div>
      </footer>
    </div>
  )
}
