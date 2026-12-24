import { Navigate, Outlet, useLocation } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import { buttonClass, Notice } from './form'

/**
 * 회원 전용 화면 묶음. 비로그인이면 로그인 화면으로 보내고, 로그인 뒤 이 주소로 돌아온다.
 * admin이면 관리자만 들어온다 (서버도 /api/v1/admin/**을 막으므로 화면은 안내만 한다).
 */
export default function RequireLogin({ admin = false }: { admin?: boolean }) {
  const { data: me, isError, refetch } = useMe()
  const { pathname, search } = useLocation()

  if (!me) return <MePending failed={isError} retry={() => refetch()} />
  if (!isLoggedIn(me)) return <Navigate to="/login" state={{ from: pathname + search }} replace />
  if (admin && me.role !== 'ADMIN') return <Notice kind="error">관리자만 볼 수 있는 화면입니다.</Notice>
  return <Outlet />
}

/**
 * 비회원도 쓰는 화면 묶음 (글쓰기·수정, #230). 로그인했는지 알기 전에는 그리지 않는다.
 * 모르는 채로 비회원 칸을 보여 주면 회원이 비회원으로 쓸 수 있다.
 */
export function WaitForMe() {
  const { data: me, isError, refetch } = useMe()
  if (!me) return <MePending failed={isError} retry={() => refetch()} />
  return <Outlet />
}

function MePending({ failed, retry }: { failed: boolean; retry: () => void }) {
  // 푸터가 화면 안에 보였다가 밀려나지 않게 한 화면 높이를 잡아 둔다
  if (!failed) return <p className="min-h-screen text-dim">불러오는 중…</p>
  return (
    <section role="alert" className="space-y-4 py-16">
      <h1 className="text-xl font-semibold">서버에 연결하지 못했습니다</h1>
      <p className="text-dim">잠시 후 다시 시도해 주세요.</p>
      <button type="button" onClick={retry} className={buttonClass}>
        다시 시도
      </button>
    </section>
  )
}
