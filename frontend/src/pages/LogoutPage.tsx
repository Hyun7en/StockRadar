import { useEffect } from 'react'
import { useNavigate } from 'react-router'
import { useLogout } from '../api/auth'

/** 남은 Thymeleaf 메뉴의 로그아웃 링크(GET /auth/logout → 여기)용. #68에서 Thymeleaf와 같이 지운다 */
export default function LogoutPage() {
  const navigate = useNavigate()
  const { mutate } = useLogout()

  useEffect(() => {
    mutate(undefined, { onSettled: () => navigate('/', { replace: true }) })
  }, [mutate, navigate])

  return <p className="text-gray-500">로그아웃 중…</p>
}
