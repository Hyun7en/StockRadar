import { useEffect, useRef } from 'react'
import { Link, Outlet, useLocation, useNavigationType } from 'react-router'
import { isDemo } from '../demo'
import ErrorBoundary from './ErrorBoundary'
import { linkClass } from './form'
import Header from './Header'
import LoginNeededBanner from './LoginNeededBanner'
import NotifyProvider from './NotifyProvider'
import TopButton from './TopButton'

export default function Layout() {
  const { pathname, state } = useLocation()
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
    <div className="group/page flex min-h-screen flex-col max-lg:has-data-bottom-bar:pb-17">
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
      <Header />
      <LoginNeededBanner />

      {/* 홈은 배너가 화면 폭을 다 쓰므로 여백을 스스로 정한다 */}
      <main className={pathname === '/' ? 'w-full flex-1' : 'mx-auto w-full max-w-280 flex-1 px-6 pt-10 pb-16'}>
        <NotifyProvider>
          <ErrorBoundary resetKey={pathname}>
            <Outlet />
          </ErrorBoundary>
        </NotifyProvider>
      </main>
      <TopButton />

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
