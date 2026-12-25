import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { findIds } from '../api/auth'
import { buttonClass, formLinkClass, Notice, strongFormLinkClass } from '../components/form'
import { PhoneVerification } from '../components/CodeVerification'

/** 아이디 찾기: 가입할 때 쓴 번호를 SMS로 인증하면 가린 아이디(이메일)를 보여 준다 */
export default function FindIdPage() {
  const [phone, setPhone] = useState('')
  const [verified, setVerified] = useState(false)
  const find = useMutation({ mutationFn: () => findIds(phone) })

  return (
    <section className="mx-auto max-w-100 space-y-6 break-keep">
      <div className="space-y-3">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">아이디 찾기</h1>
        <p className="text-dim">가입할 때 쓴 휴대폰 번호를 인증해 주세요.</p>
      </div>
      <PhoneVerification phone={phone} onPhoneChange={setPhone} verified={verified} onVerified={() => setVerified(true)} required />
      {!find.data && (
        <button type="button" disabled={!verified || find.isPending} onClick={() => find.mutate()} className={`${buttonClass} w-full`}>
          아이디 찾기
        </button>
      )}
      {find.error && <Notice kind="error">{find.error.message}</Notice>}
      {find.data &&
        (find.data.length === 0 ? (
          <Notice kind="error">이 번호로 가입한 아이디가 없습니다.</Notice>
        ) : (
          <div className="space-y-1 rounded-xl bg-panel px-5 py-4.5">
            <p className="text-sm text-dim">이 번호로 가입한 아이디</p>
            <ul aria-label="찾은 아이디" className="text-lg font-semibold wrap-anywhere">
              {find.data.map((id) => (
                <li key={id}>{id}</li>
              ))}
            </ul>
          </div>
        ))}
      <div className="-mt-2.5 flex gap-5">
        <Link to="/login" className={strongFormLinkClass}>
          로그인
        </Link>
        <Link to="/password-reset" className={formLinkClass}>
          비밀번호 재설정
        </Link>
      </div>
    </section>
  )
}
