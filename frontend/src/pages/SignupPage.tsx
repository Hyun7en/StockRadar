import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { signup } from '../api/auth'
import { PasswordConfirmField, PasswordField } from '../components/AccountFields'
import { buttonClass, linkClass, NicknameField, Notice, passwordHint } from '../components/form'
import SignupTerms from '../components/SignupTerms'
import CodeVerification, { PhoneVerification } from '../components/CodeVerification'
import { isDemo } from '../demo'

/**
 * 회원가입: 메일 인증을 마친 이메일로만 가입된다 (CodeVerification). 휴대폰 번호는 비울 수 있고, 적으면 문자 인증을 마쳐야 한다.
 * 공개 사이트에서는 문자를 보내지 않으므로 번호 칸이 없다 (ADR 0021)
 */
export default function SignupPage() {
  const navigate = useNavigate()
  const [form, setForm] = useState({ memberId: '', memberPw: '', memberPwConfirm: '', nickname: '', memberPhone: '' })
  const [verified, setVerified] = useState(false)
  const [emailVerified, setEmailVerified] = useState(false)
  const [agreed, setAgreed] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)

  const submit = useMutation({
    mutationFn: () => signup({ memberId: form.memberId, memberPw: form.memberPw, nickname: form.nickname, memberPhone: form.memberPhone || null, agreed }),
    onSuccess: () => navigate('/login', { state: { message: '회원가입이 완료되었습니다. 로그인해 주세요.' } }),
  })

  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => setForm({ ...form, [key]: e.target.value })

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    if (!emailVerified) {
      setFormError('이메일 인증을 먼저 완료해 주세요.')
      return
    }
    if (form.memberPhone && !verified) {
      setFormError('휴대폰 인증을 완료하거나 번호를 지워 주세요.')
      return
    }
    setFormError(null)
    submit.mutate()
  }

  return (
    <section className="mx-auto max-w-100 space-y-6 break-keep">
      <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">회원가입</h1>
      <form onSubmit={onSubmit} className="space-y-5">
        <CodeVerification
          kind="email"
          value={form.memberId}
          onChange={(memberId) => setForm({ ...form, memberId })}
          verified={emailVerified}
          onVerified={() => setEmailVerified(true)}
          onProgress={() => setFormError(null)}
          required
        />
        <PasswordField label="비밀번호" hint={passwordHint} autoComplete="new-password" required maxLength={72} value={form.memberPw} onChange={set('memberPw')} />
        <PasswordConfirmField label="비밀번호 확인" password={form.memberPw} value={form.memberPwConfirm} onChange={(memberPwConfirm) => setForm({ ...form, memberPwConfirm })} />
        <NicknameField value={form.nickname} onChange={(nickname) => setForm({ ...form, nickname })} />

        {!isDemo() && (
          <PhoneVerification
            phone={form.memberPhone}
            onPhoneChange={(memberPhone) => setForm({ ...form, memberPhone })}
            verified={verified}
            onVerified={() => setVerified(true)}
            // 인증을 진행하면 '인증을 먼저 완료해 주세요' 같은 이전 안내는 지운다
            onProgress={() => setFormError(null)}
            hint="문자 알림을 받을 때만 필요합니다. 비워 두어도 됩니다."
          />
        )}

        {(formError || submit.error) && <Notice kind="error">{formError ?? submit.error?.message}</Notice>}
        <SignupTerms agreed={agreed} onChange={setAgreed} />
        <button type="submit" disabled={submit.isPending} className={`${buttonClass} w-full`}>
          가입하기
        </button>
      </form>
      <p className="-mt-2.5 text-center text-[15px] text-dim">
        이미 계정이 있으면{' '}
        <Link to="/login" className={`inline-flex min-h-11 items-center text-ink ${linkClass}`}>
          로그인
        </Link>
      </p>
    </section>
  )
}
