import { NavLink, Outlet } from 'react-router'
import { useMyInquirySummary } from '../api/inquiries'
import NewAnswer, { NewAnswerDot } from './NewAnswer'

const INQUIRIES = '/profile/inquiries'

const MENU = [
  { to: '/wishlist', label: '내 제품' },
  { to: '/profile/posts', label: '내 글' },
  { to: '/profile/comments', label: '내 댓글' },
  { to: INQUIRIES, label: '내 문의' },
  { to: '/profile', label: '회원 정보' },
]

/**
 * 내 정보의 화면들이 함께 쓰는 제목과 메뉴 (#263, #340). 메뉴를 옮겨도 다시 그리지 않아 제자리에 있다.
 * 1024px부터 메뉴가 왼쪽에 서서 따라오고, 더 좁으면 위쪽의 한 줄이다. 로그아웃은 헤더에만 있다.
 */
export default function MyPageLayout() {
  const { data: inquiries } = useMyInquirySummary()
  return (
    <div className="grid gap-y-7 lg:grid-cols-[200px_minmax(0,1fr)] lg:items-start lg:gap-x-10">
      <h1 className="-mb-3.5 text-[32px] leading-tight font-semibold tracking-[-0.03em] lg:col-span-full lg:mb-0">내 정보</h1>
      {/* 메뉴 다섯이 360px에서 한 줄에 들어간다. 더 좁거나 글자를 키우면 이 줄만 옆으로 민다 */}
      <nav
        aria-label="내 정보 메뉴"
        className="flex justify-between gap-x-3 overflow-x-auto border-b sm:justify-start sm:gap-x-7 lg:sticky lg:top-22 lg:flex-col lg:overflow-visible lg:border-b-0 lg:border-l"
      >
        {MENU.map(({ to, label }) => (
          <NavLink
            key={to}
            to={to}
            end
            className={({ isActive }) =>
              `relative inline-flex min-h-12 shrink-0 items-center border-b-2 font-semibold whitespace-nowrap focus-visible:-outline-offset-2 lg:-ml-px lg:min-h-11 lg:border-b-0 lg:border-l-3 lg:pl-4.5 ${isActive ? 'border-accent' : 'border-transparent text-dim hover:text-ink lg:font-normal'}`
            }
          >
            {label}{' '}
            {to === INQUIRIES && !!inquiries?.newAnswers && (
              <>
                {/* 좁은 화면은 다섯이 한 줄에 들어가야 해서 점만 글자 위에 얹는다 */}
                <span className="absolute top-2 -right-2 flex lg:hidden">
                  <NewAnswerDot />
                </span>
                <span className="ml-auto pl-2 max-lg:hidden">
                  <NewAnswer />
                </span>
              </>
            )}
          </NavLink>
        ))}
      </nav>
      <div className="min-w-0">
        <Outlet />
      </div>
    </div>
  )
}
