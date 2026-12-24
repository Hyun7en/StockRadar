import { useEffect } from 'react'
import { useNavigate } from 'react-router'
import { useLogout } from '../api/auth'

/** 로그아웃하고 홈으로 간다. 내 정보의 로그아웃이 여기로 온다 (#263) */
export default function LogoutPage() {
  const navigate = useNavigate()
  const { mutate } = useLogout()

  useEffect(() => {
    mutate(undefined, { onSettled: () => navigate('/', { replace: true }) })
  }, [mutate, navigate])

  return <p className="text-dim">로그아웃 중…</p>
}
