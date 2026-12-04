import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { Link } from 'react-router'
import { findIds } from '../api/auth'
import { buttonClass, Notice } from '../components/form'
import { PhoneVerification } from '../components/CodeVerification'

/** 아이디 찾기: 가입할 때 쓴 번호를 SMS로 인증하면 가린 아이디(이메일)를 보여 준다 */
export default function FindIdPage() {
  const [phone, setPhone] = useState('')
  const [verified, setVerified] = useState(false)
  const find = useMutation({ mutationFn: () => findIds(phone) })

  return (
    <section className="mx-auto max-w-sm space-y-6">
      <h1 className="text-2xl font-bold">아이디 찾기</h1>
      <p className="text-sm text-gray-600">가입할 때 쓴 휴대폰 번호를 인증해 주세요.</p>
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
          <div className="space-y-2 rounded border bg-white p-4">
            <p className="text-sm text-gray-600">이 번호로 가입한 아이디</p>
            <ul aria-label="찾은 아이디" className="list-inside list-disc font-medium">
              {find.data.map((id) => (
                <li key={id}>{id}</li>
              ))}
            </ul>
          </div>
        ))}
      <p className="flex justify-center gap-4 text-sm">
        <Link to="/login" className="text-blue-600 hover:underline">
          로그인
        </Link>
        <Link to="/password-reset" className="text-gray-600 hover:underline">
          비밀번호 재설정
        </Link>
      </p>
    </section>
  )
}
