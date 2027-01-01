import { useState } from 'react'
import { Link, NavLink, useLocation } from 'react-router'
import { useAdminTodo } from '../api/admin'
import { isLoggedIn, useMe } from '../api/auth'
import { useMyInquirySummary } from '../api/inquiries'
import { useCounts } from '../api/members'
import { changeTheme, currentTheme, type Theme } from '../theme'
import AdminFace from './AdminFace'
import { linkClass } from './form'
import Logo from './Logo'
import NewAnswer, { NewAnswerDot } from './NewAnswer'
import ThemeToggle from './ThemeToggle'
import { useMenu } from './useMenu'

/** "제품"을 누르면 펼쳐지는 줄 (#388). 다른 부품을 다루게 되면 그래픽카드 아래에 더한다 */
const products = [
  { to: '/products', label: '그래픽카드', screens: /^\/(products|product-stores)(\/|$)/ },
  { to: '/compare', label: '모델 비교', screens: /^\/compare(\/|$)/ },
  { to: '/ai', label: 'AI용 그래픽카드 고르기', screens: /^\/ai(\/|$)/ },
]
const menu = [
  { to: '/news', label: '뉴스' },
  { to: '/boards', label: '커뮤니티' },
]

/** 헤더의 링크와 버튼. 누르는 높이 44px, 지금 화면은 굵은 글자 (NavLink가 aria-current도 붙인다) */
const barLink = ({ isActive }: { isActive: boolean }) =>
  `inline-flex min-h-11 shrink-0 items-center text-[15px] ${isActive ? 'font-semibold' : 'text-dim hover:text-ink'}`
const rowLink = ({ isActive }: { isActive: boolean }) => `flex min-h-11 items-center ${isActive ? 'font-semibold' : ''}`

/** 모든 화면 위에 붙어 따라오는 헤더 (#322). 768px부터 메뉴를 펼치고, 더 좁으면 ☰ 하나에 모은다 */
export default function Header() {
  const { data: me } = useMe()
  const { pathname } = useLocation()
  const [theme, setTheme] = useState(currentTheme)
  const product = useMenu()
  const mine = useMenu()
  const all = useMenu()

  const member = isLoggedIn(me) ? me : undefined
  const newAnswers = useMyInquirySummary({ enabled: !!member }).data?.newAnswers
  const isAdmin = member?.role === 'ADMIN'
  const { data: todo } = useAdminTodo({ enabled: isAdmin })
  const hasTodo = !!(todo?.inquiries || todo?.reports)
  const adminName = hasTodo ? '관리자 화면, 처리할 문의나 신고 있음' : '관리자 화면'
  const allName = ['전체 메뉴', newAnswers && '새 답변 있음', hasTodo && '처리할 문의나 신고 있음'].filter(Boolean).join(', ')
  const inProducts = products.some((item) => item.screens.test(pathname))
  const inAdmin = pathname.startsWith('/admin/')
  // 내 정보의 화면들(/wishlist, /profile...)과 탈퇴 화면 (#263)
  const inMyPage = /^\/(wishlist|profile)(\/|$)/.test(pathname)
  const changeTo = (next: Theme) => {
    changeTheme(next)
    setTheme(next)
  }

  return (
    <header className="sticky top-0 z-20 border-b bg-page whitespace-nowrap">
      <div className="mx-auto flex h-16 max-w-280 items-center gap-x-7 px-6 max-md:gap-x-1 max-md:pr-3">
        <Link to="/" aria-label="StockRadar 홈" className="inline-flex min-h-11 shrink-0 items-center">
          <Logo />
        </Link>
        <nav aria-label="메뉴" className="flex gap-x-7 max-md:hidden">
          <div ref={product.box} className="relative">
            <button
              type="button"
              aria-expanded={product.open}
              aria-current={inProducts ? 'page' : undefined}
              onClick={product.toggle}
              className={`${barLink({ isActive: inProducts })} gap-2`}
            >
              제품
              <Chevron open={product.open} />
            </button>
            {product.open && (
              <div className="absolute top-14.5 -left-4 w-62 rounded-xl border border-mute bg-page px-4 py-2 text-[15px]">
                <ProductLinks />
              </div>
            )}
          </div>
          {menu.map((item) => (
            <NavLink key={item.to} to={item.to} className={barLink}>
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="ml-auto flex min-w-0 items-center gap-x-7 max-md:gap-x-1">
          {isAdmin && (
            <Link
              to="/admin/inquiries"
              aria-label={adminName}
              title={adminName}
              aria-current={inAdmin ? 'page' : undefined}
              className={`grid size-11 shrink-0 place-items-center rounded-xl border-[1.5px] max-md:hidden ${inAdmin ? 'border-accent bg-panel' : 'border-transparent'}`}
            >
              <AdminFace surprised={hasTodo} className="size-9" />
            </Link>
          )}
          {member && (
            <div ref={mine.box} className="relative min-w-0 max-md:hidden">
              <button
                type="button"
                aria-expanded={mine.open}
                aria-current={inMyPage ? 'page' : undefined}
                onClick={mine.toggle}
                className={`flex min-h-11 w-full items-center gap-2 text-[15px] ${inMyPage ? 'font-semibold' : ''}`}
              >
                <span className="truncate">{member.nickname}</span>{' '}
                {!!newAnswers && (
                  <span className="relative flex shrink-0">
                    <NewAnswerDot />
                  </span>
                )}
                <Chevron open={mine.open} />
              </button>
              {mine.open && (
                <div className="absolute top-14.5 right-0 w-75 rounded-xl border border-mute bg-page p-4 pb-2 text-[15px]">
                  <Counts />
                  <div className="mt-2">
                    <MyInquiriesLink newAnswers={newAnswers} />
                    <Link to="/profile" className={rowLink({ isActive: false })}>
                      내 정보
                    </Link>
                    <Link to="/logout" className={rowLink({ isActive: false })}>
                      로그아웃
                    </Link>
                  </div>
                </div>
              )}
            </div>
          )}
          {/* 사용자 정보를 받기 전에는 그리지 않는다 (깜빡임 방지) */}
          {me && !member && (
            <NavLink to="/login" className={(state) => `${barLink(state)} max-md:px-2`}>
              로그인
            </NavLink>
          )}
          <span className="shrink-0 max-md:hidden">
            <ThemeToggle theme={theme} onChange={changeTo} />
          </span>
          <div ref={all.box} className="md:hidden">
            <button type="button" aria-label={allName} aria-expanded={all.open} onClick={all.toggle} className="relative grid size-11 place-items-center">
              <svg viewBox="0 0 24 24" aria-hidden="true" className="size-6 stroke-current" strokeWidth="2" strokeLinecap="round">
                <path d={all.open ? 'M6 6L18 18M18 6L6 18' : 'M4 7H20M4 12H20M4 17H20'} />
              </svg>
              {(!!newAnswers || hasTodo) && <span aria-hidden="true" className="absolute top-2 right-1.5 size-1.75 rounded-full bg-accent" />}
            </button>
            {all.open && (
              <div className="absolute inset-x-0 top-full max-h-[calc(100dvh-4rem)] overflow-y-auto border-b border-mute bg-page px-6 pt-2 pb-4 text-[15px]">
                {member && (
                  <div className="pt-2 pb-3">
                    <div className="mb-1 flex min-h-11 items-center justify-between gap-4">
                      <span className="truncate text-lg font-semibold">{member.nickname}</span>
                      <Link to="/profile" className={`inline-flex min-h-11 items-center ${linkClass}`}>
                        내 정보
                      </Link>
                    </div>
                    <Counts />
                    <div className="mt-2 -mb-3">
                      <MyInquiriesLink newAnswers={newAnswers} />
                    </div>
                  </div>
                )}
                <nav aria-label="메뉴">
                  <NavLink to="/" end className={rowLink}>
                    홈
                  </NavLink>
                  <ProductRow inProducts={inProducts} />
                  {menu.map((item) => (
                    <NavLink key={item.to} to={item.to} className={rowLink}>
                      {item.label}
                    </NavLink>
                  ))}
                </nav>
                <div className="mt-2 border-t pt-2">
                  {isAdmin && (
                    <Link to="/admin/inquiries" aria-label={adminName} aria-current={inAdmin ? 'page' : undefined} className={`${rowLink({ isActive: inAdmin })} gap-2.5`}>
                      <AdminFace surprised={hasTodo} className="size-7.5" />
                      관리자 화면
                    </Link>
                  )}
                  <ThemeToggle row theme={theme} onChange={changeTo} />
                  {member && (
                    <Link to="/logout" className={rowLink({ isActive: false })}>
                      로그아웃
                    </Link>
                  )}
                </div>
              </div>
            )}
          </div>
        </div>
      </div>
    </header>
  )
}

function Chevron({ open }: { open: boolean }) {
  return (
    <svg viewBox="0 0 12 8" aria-hidden="true" className={`h-2 w-3 shrink-0 fill-none stroke-current ${open ? 'rotate-180' : ''}`} strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <path d="M1.5 1.5L6 6L10.5 1.5" />
    </svg>
  )
}

/** 제품 메뉴의 줄들. 상품 상세에 있어도 그래픽카드가 굵다 */
function ProductLinks() {
  const { pathname } = useLocation()
  return products.map(({ to, label, screens }) => {
    const isActive = screens.test(pathname)
    return (
      <Link key={to} to={to} aria-current={isActive ? 'page' : undefined} className={rowLink({ isActive })}>
        {label}
      </Link>
    )
  })
}

/** 휴대폰 메뉴의 제품 줄. 그 자리에서 펼치고, 제품 쪽 화면에 있으면 처음부터 펼쳐 둔다 */
function ProductRow({ inProducts }: { inProducts: boolean }) {
  const [open, setOpen] = useState(inProducts)
  return (
    <>
      <button
        type="button"
        aria-expanded={open}
        aria-current={inProducts ? 'page' : undefined}
        onClick={() => setOpen(!open)}
        className={`${rowLink({ isActive: inProducts })} w-full justify-between`}
      >
        제품
        <Chevron open={open} />
      </button>
      {open && (
        <div className="pl-4">
          <ProductLinks />
        </div>
      )}
    </>
  )
}

/** 메뉴의 내 문의 줄. 새 답변이 있으면 수를 적는다 (#342) */
function MyInquiriesLink({ newAnswers }: { newAnswers?: number }) {
  return (
    <Link to="/profile/inquiries" className={`${rowLink({ isActive: false })} justify-between gap-4`}>
      내 문의{' '}
      {!!newAnswers && <NewAnswer count={newAnswers} />}
    </Link>
  )
}

/** 내 숫자 네 개. 메뉴를 열 때마다 새로 받고, 받는 동안에는 전에 받은 숫자를 보여 준다 */
function Counts() {
  const { data, isError } = useCounts()
  const tiles = [
    { to: '/wishlist', label: '알림 받는 제품', count: data?.tracked },
    { to: '/wishlist', label: '지금 재고 있음', count: data?.inStock, accent: true },
    { to: '/profile/posts', label: '내 글', count: data?.boards },
    { to: '/profile/comments', label: '내 댓글', count: data?.comments },
  ]
  return (
    <div className="grid grid-cols-2 gap-2">
      {tiles.map(({ to, label, count, accent }) => (
        <Link key={label} to={to} className="rounded-lg bg-panel px-3 py-2.5">
          {/* 받기 전에도 칸의 높이가 같게 빈칸을 둔다 */}
          <span className={`block text-xl leading-normal font-semibold tabular-nums ${accent ? 'text-accent' : ''}`}>{count ?? (isError ? '–' : '\u00a0')}</span>{' '}
          <span className="block text-sm text-dim">{label}</span>
        </Link>
      ))}
    </div>
  )
}
