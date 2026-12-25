import { Link, Outlet } from 'react-router'
import { outlineButtonClass } from './form'
import Tabs from './Tabs'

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
        <Tabs label="내 정보 메뉴" end tabs={TABS} />
      </div>
      <Outlet />
    </div>
  )
}
