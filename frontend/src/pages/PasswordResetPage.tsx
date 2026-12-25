import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { resetPassword, sendPasswordResetMail } from '../api/auth'
import { isResetLinkExpired } from '../api/client'
import { buttonClass, Field, formLinkClass, linkClass, Notice, passwordHint } from '../components/form'

/** 비밀번호 재설정: 링크(?token=)로 들어오면 새 비밀번호 입력, 아니면 재설정 메일 요청 */
export default function PasswordResetPage() {
  const [params] = useSearchParams()
  const token = params.get('token')
  return (
    <section className="mx-auto max-w-100 space-y-6 break-keep">
      <div className="space-y-3">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">{token ? '새 비밀번호' : '비밀번호 재설정'}</h1>
        {!token && <p className="text-dim">가입한 이메일로 재설정 링크를 보내 드립니다.</p>}
      </div>
      {token ? <NewPasswordForm token={token} /> : <RequestMailForm />}
      {!token && (
        <Link to="/login" className={`-mt-2.5 ${formLinkClass}`}>
          로그인으로 돌아가기
        </Link>
      )}
    </section>
  )
}

function RequestMailForm() {
  const [email, setEmail] = useState('')
  const send = useMutation({ mutationFn: () => sendPasswordResetMail(email.trim()) })

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        send.mutate()
      }}
      className="space-y-4"
    >
      <Field
        label="이메일"
        type="email"
        autoComplete="username"
        required
        value={email}
        onChange={(e) => {
          send.reset()
          setEmail(e.target.value)
        }}
      />
      {send.isSuccess && (
        <Notice kind="success">입력하신 이메일이 가입되어 있다면 재설정 링크를 보냈습니다. 10분 안에 진행해 주세요.</Notice>
      )}
      {send.error && <Notice kind="error">{send.error.message}</Notice>}
      <button type="submit" disabled={send.isPending} className={`${buttonClass} w-full`}>
        재설정 메일 받기
      </button>
    </form>
  )
}

function NewPasswordForm({ token }: { token: string }) {
  const navigate = useNavigate()
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [formError, setFormError] = useState<string | null>(null)
  const reset = useMutation({
    mutationFn: () => resetPassword(token, password),
    onSuccess: () =>
      navigate('/login', { replace: true, state: { message: '비밀번호를 바꿨습니다. 새 비밀번호로 로그인해 주세요.' } }),
  })

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        if (password !== confirm) {
          setFormError('비밀번호가 서로 다릅니다.')
          return
        }
        setFormError(null)
        reset.mutate()
      }}
      className="space-y-4"
    >
      <Field label="새 비밀번호" hint={passwordHint} type="password" autoComplete="new-password" required maxLength={72} value={password} onChange={(e) => setPassword(e.target.value)} />
      <Field label="새 비밀번호 확인" type="password" autoComplete="new-password" required value={confirm} onChange={(e) => setConfirm(e.target.value)} />
      {(formError || reset.error) && (
        <div>
          <Notice kind="error">{formError ?? reset.error?.message}</Notice>
          {!formError && isResetLinkExpired(reset.error) && (
            <Link to="/password-reset" className={`inline-flex min-h-11 items-center text-[15px] ${linkClass}`}>
              재설정 메일 다시 받기
            </Link>
          )}
        </div>
      )}
      <button type="submit" disabled={reset.isPending} className={`${buttonClass} w-full`}>
        비밀번호 바꾸기
      </button>
    </form>
  )
}
