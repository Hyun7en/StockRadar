import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { sendSmsCode, signup, verifySmsCode } from '../api/auth'
import { buttonClass, Field, Notice } from '../components/form'

/**
 * 회원가입: 휴대폰 인증(번호 → 인증번호 발송 → 확인)을 마친 번호로만 가입된다.
 * 서버가 인증한 번호와 가입 번호를 대조하므로, 인증 뒤에는 번호를 바꿀 수 없게 막는다.
 */
export default function SignupPage() {
  const navigate = useNavigate()
  const [form, setForm] = useState({ memberId: '', memberPw: '', memberPwConfirm: '', userName: '', memberPhone: '' })
  const [code, setCode] = useState('')
  const [verified, setVerified] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)

  // 인증을 진행하면 '인증을 먼저 완료해 주세요' 같은 이전 안내는 지운다
  const send = useMutation({ mutationFn: () => sendSmsCode(form.memberPhone), onSuccess: () => setFormError(null) })
  const verify = useMutation({
    mutationFn: () => verifySmsCode(form.memberPhone, code),
    onSuccess: () => {
      setVerified(true)
      setFormError(null)
    },
  })
  const submit = useMutation({
    mutationFn: () => signup({ memberId: form.memberId, memberPw: form.memberPw, userName: form.userName, memberPhone: form.memberPhone }),
    onSuccess: () => navigate('/login', { state: { message: '회원가입이 완료되었습니다. 로그인해 주세요.' } }),
  })

  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value })

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    if (form.memberPw !== form.memberPwConfirm) {
      setFormError('비밀번호가 서로 다릅니다.')
      return
    }
    if (!verified) {
      setFormError('휴대폰 인증을 먼저 완료해 주세요.')
      return
    }
    setFormError(null)
    submit.mutate()
  }

  return (
    <section className="mx-auto max-w-sm space-y-6">
      <h1 className="text-2xl font-bold">회원가입</h1>
      <form onSubmit={onSubmit} className="space-y-4">
        <Field label="이메일" type="email" autoComplete="username" required value={form.memberId} onChange={set('memberId')} />
        <Field label="비밀번호" type="password" autoComplete="new-password" required value={form.memberPw} onChange={set('memberPw')} />
        <Field label="비밀번호 확인" type="password" autoComplete="new-password" required value={form.memberPwConfirm} onChange={set('memberPwConfirm')} />
        <Field label="이름" required value={form.userName} onChange={set('userName')} />

        <div className="space-y-2 rounded border bg-white p-3">
          <div className="flex items-end gap-2">
            <div className="flex-1">
              <Field label="휴대폰 번호" type="tel" placeholder="01012345678" required disabled={verified} value={form.memberPhone} onChange={set('memberPhone')} />
            </div>
            <button type="button" disabled={verified || !form.memberPhone || send.isPending} onClick={() => send.mutate()} className={buttonClass}>
              인증번호 받기
            </button>
          </div>
          {send.isSuccess && !verified && (
            <div className="flex items-end gap-2">
              <div className="flex-1">
                <Field label="인증번호" inputMode="numeric" maxLength={6} value={code} onChange={(e) => setCode(e.target.value)} />
              </div>
              <button type="button" disabled={!code || verify.isPending} onClick={() => verify.mutate()} className={buttonClass}>
                확인
              </button>
            </div>
          )}
          {send.isSuccess && !verified && !verify.error && <Notice kind="success">인증번호를 보냈습니다. 3분 안에 입력해 주세요.</Notice>}
          {verified && <Notice kind="success">휴대폰 인증이 완료되었습니다.</Notice>}
          {send.error && <Notice kind="error">{send.error.message}</Notice>}
          {verify.error && !verified && <Notice kind="error">{verify.error.message}</Notice>}
        </div>

        {(formError || submit.error) && <Notice kind="error">{formError ?? submit.error?.message}</Notice>}
        <button type="submit" disabled={submit.isPending} className={`${buttonClass} w-full`}>
          가입하기
        </button>
      </form>
    </section>
  )
}
