import { Navigate, Outlet, useLocation } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'

/** 회원 전용 화면 묶음. 비로그인이면 로그인 화면으로 보내고, 로그인 뒤 이 주소로 돌아온다 */
export default function RequireLogin() {
  const { data: me } = useMe()
  const { pathname, search } = useLocation()

  if (!me) return <p className="text-gray-500">불러오는 중…</p>
  if (!isLoggedIn(me)) return <Navigate to="/login" state={{ from: pathname + search }} replace />
  return <Outlet />
}
