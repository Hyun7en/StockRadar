import { NavLink } from 'react-router'

/** 내 정보와 관리자 화면 위의 탭. end: 주소가 똑같을 때만 지금 탭으로 본다. 아니면 그 아래 주소도 그 탭이다 */
export default function Tabs({ label, end, tabs }: { label: string; end?: boolean; tabs: { to: string; label: string }[] }) {
  return (
    // 내 정보의 탭 넷은 360px에서 한 줄에 들어간다. 더 좁거나 글자를 키우면 이 줄만 옆으로 민다
    <nav aria-label={label} className="flex gap-x-4 overflow-x-auto border-b sm:gap-x-7">
      {tabs.map((tab) => (
        <NavLink
          key={tab.to}
          to={tab.to}
          end={end}
          className={({ isActive }) =>
            `inline-flex min-h-12 shrink-0 items-center border-b-2 font-semibold whitespace-nowrap focus-visible:-outline-offset-2 ${isActive ? 'border-accent' : 'border-transparent text-dim hover:text-ink'}`
          }
        >
          {tab.label}
        </NavLink>
      ))}
    </nav>
  )
}
