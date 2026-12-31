import { Link, Navigate, Outlet, useLocation } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import { buttonClass } from './form'
import Guide, { ServerDown } from './Guide'

/**
 * 회원 전용 화면 묶음. 비로그인이면 로그인 화면으로 보내고, 로그인 뒤 이 주소로 돌아온다.
 * admin이면 관리자만 들어온다 (서버도 /api/v1/admin/**을 막으므로 화면은 안내만 한다).
 */
export default function RequireLogin({ admin = false }: { admin?: boolean }) {
  const { data: me, isError } = useMe()
  const { pathname, search } = useLocation()

  if (!me) return <MePending failed={isError} />
  if (!isLoggedIn(me)) return <Navigate to="/login" state={{ from: pathname + search }} replace />
  if (admin && me.role !== 'ADMIN') {
    return (
      <Guide
        role="alert"
        expression="block"
        title="여기는 관리자만 들어올 수 있어요"
        action={
          <Link to="/" className={buttonClass}>
            홈으로
          </Link>
        }
      />
    )
  }
  return <Outlet />
}

/**
 * 비회원도 쓰는 화면 묶음 (글쓰기·수정, #230). 로그인했는지 알기 전에는 그리지 않는다.
 * 모르는 채로 비회원 칸을 보여 주면 회원이 비회원으로 쓸 수 있다.
 */
export function WaitForMe() {
  const { data: me, isError } = useMe()
  if (!me) return <MePending failed={isError} />
  return <Outlet />
}

function MePending({ failed }: { failed: boolean }) {
  if (failed) return <ServerDown />
  // 푸터가 화면 안에 보였다가 밀려나지 않게 한 화면 높이를 잡아 둔다
  return <p className="min-h-screen text-dim">불러오는 중…</p>
}
