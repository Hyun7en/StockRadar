import { useEffect } from 'react'
import { useNavigate } from 'react-router'
import { useLogout } from '../api/auth'

/** 로그아웃하고 홈으로 간다. 헤더의 로그아웃이 여기로 온다. 회원 전용 화면에서 바로 로그아웃하면 홈이 아니라 로그인 화면으로 먼저 넘어간다 */
export default function LogoutPage() {
  const navigate = useNavigate()
  const { mutate } = useLogout()

  useEffect(() => {
    mutate(undefined, { onSettled: () => navigate('/', { replace: true }) })
  }, [mutate, navigate])

  return <p className="text-dim">로그아웃 중…</p>
}
