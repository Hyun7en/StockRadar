import { useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router'
import { useDemoLogin, useLogin } from '../api/auth'
import { buttonClass, Field, Notice } from '../components/form'
import { isDemo, isProviderHidden } from '../demo'

/** 다른 화면이 넘겨 준 state: from(로그인 뒤 돌아갈 경로), message(가입 완료 안내 등) */
type LoginState = { from?: string; message?: string } | null

/** 소셜 로그인: 백엔드 OAuth2 시작 주소로 페이지를 옮긴다 (개발 서버·배포 모두 같은 사이트로 프록시, ADR 0010) */
const socialLogins = [
  { id: 'naver', label: '네이버로 로그인', className: 'bg-[#03C75A] text-white' },
  { id: 'google', label: '구글로 로그인', className: 'border bg-white text-gray-800' },
  { id: 'discord', label: '디스코드로 로그인', className: 'bg-[#5865F2] text-white' },
]

export default function LoginPage() {
  const navigate = useNavigate()
  const state = useLocation().state as LoginState
  // 소셜 로그인이 실패하면 백엔드가 /login?error=oauth(또는 email_exists)로 보낸다 (OAuth2LoginFailureHandler)
  const [params] = useSearchParams()
  const login = useLogin()
  const demoLogin = useDemoLogin()
  const [memberId, setMemberId] = useState('')
  const [memberPw, setMemberPw] = useState('')
  const [rememberMe, setRememberMe] = useState(false)

  const goBack = () => navigate(state?.from ?? '/', { replace: true })
  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    login.mutate({ memberId, memberPw, rememberMe }, { onSuccess: goBack })
  }

  return (
    <section className="mx-auto max-w-sm space-y-6">
      <h1 className="text-2xl font-bold">로그인</h1>
      {state?.message && <Notice kind="success">{state.message}</Notice>}
      {params.has('withdrawn') && <Notice kind="success">탈퇴했습니다. 그동안 이용해 주셔서 감사합니다.</Notice>}
      {params.get('error') === 'oauth' && <Notice kind="error">소셜 로그인에 실패했습니다. 다시 시도해 주세요.</Notice>}
      {params.get('error') === 'email_exists' && (
        <Notice kind="error">
          같은 이메일로 가입한 계정이 있습니다. 그 계정으로 로그인한 뒤 내 정보에서 소셜 계정을 연결해 주세요. 비밀번호를 모르면 비밀번호
          재설정을 이용하세요.
        </Notice>
      )}
      {isDemo() && (
        <div className="space-y-2 rounded border border-amber-300 bg-amber-50 p-4 text-sm break-keep">
          <button type="button" disabled={demoLogin.isPending} onClick={() => demoLogin.mutate(undefined, { onSuccess: goBack })} className={`${buttonClass} w-full text-base`}>
            체험 계정으로 둘러보기
          </button>
          {demoLogin.error && <Notice kind="error">{demoLogin.error.message}</Notice>}
          <p>가입 없이 바로 쓸 수 있고, 하루가 지나면 쓴 글까지 지워집니다.</p>
          <p>체험 계정에는 이메일이 없어 알림이 가지 않습니다. 재고 알림을 받아 보려면 구글이나 디스코드로 로그인하세요.</p>
        </div>
      )}
      <form onSubmit={onSubmit} className="space-y-4">
        <Field label="이메일" type="email" autoComplete="username" required value={memberId} onChange={(e) => setMemberId(e.target.value)} />
        <Field label="비밀번호" type="password" autoComplete="current-password" required value={memberPw} onChange={(e) => setMemberPw(e.target.value)} />
        <label className="flex gap-2">
          <input type="checkbox" className="mt-1 size-4 shrink-0" aria-describedby="remember-hint" checked={rememberMe} onChange={(e) => setRememberMe(e.target.checked)} />
          <span className="text-sm">
            <span className="block">로그인 상태 유지</span>
            <span id="remember-hint" className="text-gray-600">14일 유지됩니다. 공용 PC에서는 쓰지 마세요.</span>
          </span>
        </label>
        {login.error && <Notice kind="error">{login.error.message}</Notice>}
        <button type="submit" disabled={login.isPending} className={`${buttonClass} w-full`}>
          로그인
        </button>
      </form>
      <div className="space-y-2">
        {socialLogins.filter(({ id }) => !isProviderHidden(id)).map(({ id, label, className }) => (
          // 라우터 이동이 아니라 페이지 이동 (서버가 소셜 로그인 화면으로 리다이렉트)
          <a key={id} href={`/oauth2/authorization/${id}${rememberMe ? '?remember=true' : ''}`} className={`block rounded px-4 py-2 text-center font-medium hover:opacity-90 ${className}`}>
            {label}
          </a>
        ))}
      </div>
      <p className="flex justify-center gap-4 text-sm">
        {!isDemo() && (
          <Link to="/find-id" className="text-gray-600 hover:underline">
            아이디 찾기
          </Link>
        )}
        <Link to="/password-reset" className="text-gray-600 hover:underline">
          비밀번호 재설정
        </Link>
      </p>
      {/* 회원가입과 아이디 찾기는 문자 인증이 필요한데, 체험 사이트에서는 문자를 보내지 않는다 (ADR 0021) */}
      {!isDemo() && (
        <p className="text-center text-sm text-gray-600">
          계정이 없으신가요?{' '}
          <Link to="/signup" className="text-blue-600 hover:underline">
            회원가입
          </Link>
        </p>
      )}
    </section>
  )
}
