import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { signup } from '../api/auth'
import { buttonClass, Field, hintClass, NicknameField, Notice, passwordHint } from '../components/form'
import SignupTerms from '../components/SignupTerms'
import CodeVerification, { PhoneVerification } from '../components/CodeVerification'

/** 회원가입: 메일 인증을 마친 이메일과 휴대폰 인증을 마친 번호로만 가입된다 (CodeVerification) */
export default function SignupPage() {
  const navigate = useNavigate()
  const [form, setForm] = useState({ memberId: '', memberPw: '', memberPwConfirm: '', nickname: '', memberPhone: '' })
  const [verified, setVerified] = useState(false)
  const [emailVerified, setEmailVerified] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)

  const submit = useMutation({
    mutationFn: () => signup({ memberId: form.memberId, memberPw: form.memberPw, nickname: form.nickname, memberPhone: form.memberPhone }),
    onSuccess: () => navigate('/login', { state: { message: '회원가입이 완료되었습니다. 로그인해 주세요.' } }),
  })

  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value })

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    if (form.memberPw !== form.memberPwConfirm) {
      setFormError('비밀번호가 서로 다릅니다.')
      return
    }
    if (!emailVerified) {
      setFormError('이메일 인증을 먼저 완료해 주세요.')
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
      <h1 className="text-2xl font-semibold tracking-tight">회원가입</h1>
      <form onSubmit={onSubmit} className="space-y-4">
        <CodeVerification
          kind="email"
          value={form.memberId}
          onChange={(memberId) => setForm({ ...form, memberId })}
          verified={emailVerified}
          onVerified={() => setEmailVerified(true)}
          onProgress={() => setFormError(null)}
          required
        />
        <Field label="비밀번호" type="password" autoComplete="new-password" required maxLength={72} value={form.memberPw} onChange={set('memberPw')} />
        <p className={hintClass}>{passwordHint}</p>
        <Field label="비밀번호 확인" type="password" autoComplete="new-password" required value={form.memberPwConfirm} onChange={set('memberPwConfirm')} />
        <NicknameField value={form.nickname} onChange={(nickname) => setForm({ ...form, nickname })} />

        <PhoneVerification
          phone={form.memberPhone}
          onPhoneChange={(memberPhone) => setForm({ ...form, memberPhone })}
          verified={verified}
          onVerified={() => setVerified(true)}
          // 인증을 진행하면 '인증을 먼저 완료해 주세요' 같은 이전 안내는 지운다
          onProgress={() => setFormError(null)}
          required
        />

        {(formError || submit.error) && <Notice kind="error">{formError ?? submit.error?.message}</Notice>}
        <SignupTerms when="가입하면" />
        <button type="submit" disabled={submit.isPending} className={`${buttonClass} w-full`}>
          가입하기
        </button>
      </form>
    </section>
  )
}
