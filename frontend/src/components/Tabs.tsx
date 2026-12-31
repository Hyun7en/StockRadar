import { NavLink } from 'react-router'

/** 관리자 화면 위의 탭. 그 아래 주소도 그 탭으로 본다 */
export default function Tabs({ label, tabs }: { label: string; tabs: { to: string; label: string }[] }) {
  return (
    // 좁거나 글자를 키우면 이 줄만 옆으로 민다
    <nav aria-label={label} className="flex gap-x-4 overflow-x-auto border-b sm:gap-x-7">
      {tabs.map((tab) => (
        <NavLink
          key={tab.to}
          to={tab.to}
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
