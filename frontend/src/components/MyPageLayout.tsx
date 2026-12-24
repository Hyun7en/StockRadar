import { Link, NavLink, Outlet } from 'react-router'
import { outlineButtonClass } from './form'

const TABS = [
  { to: '/wishlist', label: '내 상품' },
  { to: '/profile/posts', label: '내가 쓴 글' },
  { to: '/profile/comments', label: '내가 쓴 댓글' },
  { to: '/profile', label: '회원 정보' },
]

/** 내 정보의 네 화면이 함께 쓰는 머리 (#263). 탭을 옮겨도 다시 그리지 않아 제자리에 있다 */
export default function MyPageLayout() {
  return (
    <div className="space-y-7">
      <div className="space-y-3.5">
        <div className="flex items-center justify-between gap-4">
          <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">내 정보</h1>
          {/* 여기서 바로 로그아웃하면 회원 전용 화면이 로그인 화면으로 먼저 넘어간다. 누구나 여는 /logout이 처리하고 홈으로 간다 */}
          <Link to="/logout" className={outlineButtonClass}>
            로그아웃
          </Link>
        </div>
        {/* 360px에서 한 줄에 들어간다. 더 좁거나 글자를 키우면 이 줄만 옆으로 민다 */}
        <nav aria-label="내 정보 메뉴" className="flex gap-x-4 overflow-x-auto border-b sm:gap-x-7">
          {TABS.map(({ to, label }) => (
            <NavLink
              key={to}
              to={to}
              end
              className={({ isActive }) =>
                `inline-flex min-h-12 shrink-0 items-center border-b-2 font-semibold whitespace-nowrap focus-visible:-outline-offset-2 ${isActive ? 'border-accent' : 'border-transparent text-dim hover:text-ink'}`
              }
            >
              {label}
            </NavLink>
          ))}
        </nav>
      </div>
      <Outlet />
    </div>
  )
}
