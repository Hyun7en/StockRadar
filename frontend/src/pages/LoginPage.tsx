import { useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router'
import { useLogin } from '../api/auth'
import { buttonClass, Field, formLinkClass, hintClass, Notice, strongFormLinkClass } from '../components/form'
import SignupTerms from '../components/SignupTerms'
import { isDemo, isProviderHidden } from '../demo'

/** 다른 화면이 넘겨 준 state: from(로그인 뒤 돌아갈 경로), message(가입 완료 안내 등) */
type LoginState = { from?: string; message?: string } | null

/**
 * 소셜 로그인: 백엔드 OAuth2 시작 주소로 페이지를 옮긴다 (개발 서버·배포 모두 같은 사이트로 프록시, ADR 0010).
 * 버튼 그림은 각 회사가 공식으로 주는 파일을 고치지 않고 쓴다(public/social). 사이트 색과 달라도 바꾸지 않는다 (ADR 0025).
 * 네이버(아이콘형)와 구글은 동그란 버튼 그림 그대로다. 구글은 밝은 화면용과 어두운 화면용이 따로 있다. 디스코드는 동그란 버튼 그림이 없어
 * 디스코드 색 원(circle)에 흰색 심볼을 올린다. 글자가 없으므로 이름은 aria-label과 title로 준다.
 */
const socialLogins: { id: string; label: string; image: string; darkImage?: string; circle?: string }[] = [
  { id: 'naver', label: '네이버로 로그인', image: '/social/naver.png' },
  { id: 'google', label: '구글로 로그인', image: '/social/google-light.png', darkImage: '/social/google-dark.png' },
  { id: 'discord', label: '디스코드로 로그인', image: '/social/discord.svg', circle: 'bg-[#5865F2]' },
]

export default function LoginPage() {
  const navigate = useNavigate()
  const state = useLocation().state as LoginState
  // 소셜 로그인이 실패하면 백엔드가 /login?error=oauth(또는 email_exists)로 보낸다 (OAuth2LoginFailureHandler)
  const [params] = useSearchParams()
  const login = useLogin()
  const [memberId, setMemberId] = useState('')
  const [memberPw, setMemberPw] = useState('')
  const [rememberMe, setRememberMe] = useState(false)

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    login.mutate({ memberId, memberPw, rememberMe }, { onSuccess: () => navigate(state?.from ?? '/', { replace: true }) })
  }

  return (
    <section className="mx-auto max-w-100 space-y-6 break-keep">
      <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">로그인</h1>
      {state?.message && <Notice kind="success">{state.message}</Notice>}
      {params.has('withdrawn') && <Notice kind="success">탈퇴했습니다. 그동안 이용해 주셔서 감사합니다.</Notice>}
      {params.get('error') === 'oauth' && <Notice kind="error">소셜 로그인에 실패했습니다. 다시 시도해 주세요.</Notice>}
      {params.get('error') === 'email_exists' && (
        <Notice kind="error">
          같은 이메일로 가입한 계정이 있습니다. 그 계정으로 로그인한 뒤 내 정보에서 소셜 계정을 연결해 주세요. 비밀번호를 모르면 비밀번호
          재설정을 이용하세요.
        </Notice>
      )}
      <form onSubmit={onSubmit} className="space-y-4">
        <Field label="이메일" type="email" autoComplete="username" required value={memberId} onChange={(e) => setMemberId(e.target.value)} />
        <Field label="비밀번호" type="password" autoComplete="current-password" required value={memberPw} onChange={(e) => setMemberPw(e.target.value)} />
        <label className="flex gap-2.5">
          <input type="checkbox" className="mt-0.5 size-5 shrink-0" aria-describedby="remember-hint" checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} />
          <span>
            <span className="block text-[15px]">로그인 상태 유지</span>
            <span id="remember-hint" className={`block ${hintClass}`}>14일 유지됩니다. 공용 PC에서는 쓰지 마세요.</span>
          </span>
        </label>
        {login.error && <Notice kind="error">{login.error.message}</Notice>}
        <button type="submit" disabled={login.isPending} className={`${buttonClass} w-full`}>
          로그인
        </button>
      </form>
      <div className="flex justify-center gap-4">
        {socialLogins.filter(({ id }) => !isProviderHidden(id)).map(({ id, label, image, darkImage, circle }) => (
          // 라우터 이동이 아니라 페이지 이동 (서버가 소셜 로그인 화면으로 리다이렉트)
          <a
            key={id}
            href={`/oauth2/authorization/${id}${rememberMe ? '?remember=true' : ''}`}
            aria-label={label}
            title={label}
            className={`flex size-12 items-center justify-center rounded-full hover:opacity-90 ${circle ?? ''}`}
          >
            <img src={image} alt="" className={`${circle ? 'w-7' : 'size-12'} ${darkImage ? 'dark:hidden' : ''}`} />
            {darkImage && <img src={darkImage} alt="" className="hidden size-12 dark:block" />}
          </a>
        ))}
      </div>
      {isDemo() && <p className="text-center text-[15px] text-dim">계정이 없으면 구글이나 디스코드로 로그인하세요.</p>}
      <SignupTerms when="처음 로그인하면 가입되고," />
      {/* 회원가입과 아이디 찾기는 문자 인증이 필요한데, 공개 사이트에서는 문자를 보내지 않는다 (ADR 0021) */}
      <div className="flex flex-wrap justify-center gap-x-5 border-t pt-2.5">
        {!isDemo() && (
          <>
            <Link to="/signup" className={strongFormLinkClass}>
              회원가입
            </Link>
            <Link to="/find-id" className={formLinkClass}>
              아이디 찾기
            </Link>
          </>
        )}
        <Link to="/password-reset" className={formLinkClass}>
          비밀번호 재설정
        </Link>
      </div>
    </section>
  )
}
