import { useState } from 'react'
import { Link } from 'react-router'
import { useSocialSignup } from '../api/auth'
import { isSocialSignupExpired } from '../api/client'
import { buttonClass, formLinkClass, linkClass, NicknameField, Notice } from '../components/form'
import SignupTerms from '../components/SignupTerms'

const providers: Record<string, string> = { google: '구글', discord: '디스코드' }

/** 처음 소셜 로그인한 사람의 가입 화면. 가입하기를 눌러야 회원이 된다 (ADR 0033, OAuth2LoginSuccessHandler가 여기로 보낸다) */
export default function SocialSignupPage() {
  const { account, submit } = useSocialSignup()
  const [typed, setTyped] = useState<string | null>(null)
  const [agreed, setAgreed] = useState(false)
  const nickname = typed ?? account.data?.suggestedNickname ?? ''
  const expired = [account.error, submit.error].find(isSocialSignupExpired)

  return (
    <section className="mx-auto max-w-100 space-y-6 break-keep">
      <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">회원가입</h1>
      {expired ? (
        <Notice kind="error">{expired.message}</Notice>
      ) : account.error ? (
        <div>
          <Notice kind="error">{account.error.message}</Notice>
          <button type="button" onClick={() => account.refetch()} className={`min-h-11 ${linkClass}`}>
            다시 시도
          </button>
        </div>
      ) : !account.data ? (
        <p className="text-dim">불러오는 중…</p>
      ) : (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            submit.mutate({ nickname, agreed })
          }}
          className="space-y-5"
        >
          <p>
            {providers[account.data.provider]} 계정으로 가입합니다.
            {account.data.email && <span className="block text-[15px] wrap-anywhere text-dim">{account.data.email}</span>}
          </p>
          <NicknameField value={nickname} onChange={setTyped} />
          <SignupTerms agreed={agreed} onChange={setAgreed} />
          {submit.error && <Notice kind="error">{submit.error.message}</Notice>}
          <button type="submit" disabled={submit.isPending} className={`${buttonClass} w-full`}>
            가입하기
          </button>
        </form>
      )}
      <Link to="/login" className={`-mt-2.5 ${formLinkClass}`}>
        로그인으로 돌아가기
      </Link>
    </section>
  )
}
