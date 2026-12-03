import { useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { useLogin } from '../api/auth'
import { buttonClass, Field, Notice } from '../components/form'

/** 다른 화면이 넘겨 준 state: from(로그인 뒤 돌아갈 경로), message(가입 완료 안내 등) */
type LoginState = { from?: string; message?: string } | null

export default function LoginPage() {
  const navigate = useNavigate()
  const state = useLocation().state as LoginState
  const login = useLogin()
  const [memberId, setMemberId] = useState('')
  const [memberPw, setMemberPw] = useState('')

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    login.mutate({ memberId, memberPw }, { onSuccess: () => navigate(state?.from ?? '/', { replace: true }) })
  }

  return (
    <section className="mx-auto max-w-sm space-y-6">
      <h1 className="text-2xl font-bold">로그인</h1>
      {state?.message && <Notice kind="success">{state.message}</Notice>}
      <form onSubmit={onSubmit} className="space-y-4">
        <Field label="이메일" type="email" autoComplete="username" required value={memberId} onChange={(e) => setMemberId(e.target.value)} />
        <Field label="비밀번호" type="password" autoComplete="current-password" required value={memberPw} onChange={(e) => setMemberPw(e.target.value)} />
        {login.error && <Notice kind="error">{login.error.message}</Notice>}
        <button type="submit" disabled={login.isPending} className={`${buttonClass} w-full`}>
          로그인
        </button>
      </form>
      <p className="flex justify-center gap-4 text-sm">
        <Link to="/find-id" className="text-gray-600 hover:underline">
          아이디 찾기
        </Link>
        <Link to="/password-reset" className="text-gray-600 hover:underline">
          비밀번호 재설정
        </Link>
      </p>
      <p className="text-center text-sm text-gray-600">
        계정이 없으신가요?{' '}
        <Link to="/signup" className="text-blue-600 hover:underline">
          회원가입
        </Link>
      </p>
    </section>
  )
}
