import { Outlet } from 'react-router'
import Tabs from './Tabs'

const TABS = [
  { to: '/admin/inquiries', label: '문의' },
  { to: '/admin/reports', label: '신고' },
  { to: '/admin/news', label: '뉴스' },
]

/** 관리자 화면이 함께 쓰는 탭 (#267) */
export default function AdminLayout() {
  return (
    <div className="space-y-7">
      <Tabs label="관리자 메뉴" tabs={TABS} />
      <Outlet />
    </div>
  )
}
