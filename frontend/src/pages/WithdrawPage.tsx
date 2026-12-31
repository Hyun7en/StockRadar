import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { isIdentityNeeded } from '../api/client'
import { useProfile, useStartWithdrawalCheck, useWithdraw, type Profile } from '../api/members'
import Character from '../components/Character'
import CodeVerification from '../components/CodeVerification'
import { LoadError } from '../components/Guide'
import { PasswordField } from '../components/AccountFields'
import { Notice, outlineButtonClass, solidDangerButtonClass } from '../components/form'

/** 회원 탈퇴 (#167): 지워지는 것과 남는 것을 먼저 보여 주고, 본인인지와 동의를 확인한다 (ADR 0017) */
export default function WithdrawPage() {
  const { data: profile, isPending, error } = useProfile()
  const withdraw = useWithdraw()
  const [password, setPassword] = useState('')
  const [leaveDiscordServer, setLeaveDiscordServer] = useState(false)
  const [agreed, setAgreed] = useState(false)
  const [params] = useSearchParams()
  // 비밀번호가 없는 회원의 본인 확인 (#366). 주소를 꾸며도 서버가 확인한 표시를 보고 거절한다
  const [confirmed, setConfirmed] = useState(params.get('social') === 'confirmed')

  return (
    <section className="mx-auto max-w-170 space-y-6 break-keep">
      <div className="space-y-3">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">회원 탈퇴</h1>
        <p className="flex items-center gap-3.5 text-lg font-semibold">
          <Character expression="sorry" className="w-21 shrink-0" />
          벌써 가시나요? 아쉬워요
        </p>
        <p>탈퇴하면 바로 처리되고 되돌릴 수 없습니다. 탈퇴하고 30일 동안은 같은 이메일이나 소셜 계정으로 다시 가입할 수 없습니다.</p>
      </div>

      <div className="grid gap-x-8 gap-y-5 rounded-xl bg-panel p-6 sm:grid-cols-2">
        <section className="space-y-2">
          <h2 className="text-lg font-semibold">지워집니다</h2>
          <ul className="list-disc pl-5 text-[15px] text-dim">
            <li>이메일, 비밀번호, 닉네임, 휴대폰 번호, 소셜 계정 연결</li>
            <li>알림 받는 상품과 목표가, 알림 설정과 발송 기록</li>
            <li>고객문의와 답변 (기다리던 답변도 받을 수 없습니다)</li>
          </ul>
        </section>
        <section className="space-y-2">
          <h2 className="text-lg font-semibold">남습니다</h2>
          <ul className="list-disc pl-5 text-[15px] text-dim">
            <li>커뮤니티에 쓴 글과 댓글, 글에 붙인 사진. 작성자 이름은 탈퇴한 회원으로 바뀝니다.</li>
            <li>탈퇴한 뒤에는 글과 사진을 직접 지울 수 없으니, 지울 글이 있으면 먼저 지워 주세요.</li>
            <li>다시 가입하는 것을 막으려고 이메일과 소셜 계정을 알아볼 수 없게 바꾼 값. 30일 동안 둡니다.</li>
          </ul>
        </section>
      </div>

      {isPending && <p className="text-dim">불러오는 중…</p>}
      {error && <LoadError error={error} />}
      {profile && (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            withdraw.mutate(
              { password: profile.hasPassword ? password : null, leaveDiscordServer },
              { onError: (e) => isIdentityNeeded(e) && setConfirmed(false) },
            )
          }}
          className="max-w-100 space-y-4"
        >
          {profile.memberId.includes('@') && <p className="text-[15px] text-dim">탈퇴가 끝나면 가입한 이메일로 알려 드립니다.</p>}
          {profile.hasPassword ? (
            <PasswordField
              label="비밀번호"
              autoComplete="current-password"
              required
              value={password}
              onChange={(e) => {
                withdraw.reset()
                setPassword(e.target.value)
              }}
            />
          ) : (
            <IdentityCheck
              profile={profile}
              confirmed={confirmed}
              onConfirmed={() => {
                withdraw.reset()
                setConfirmed(true)
              }}
              failed={params.get('social')}
            />
          )}
          {profile.canLeaveDiscordServer && (
            <label className="flex gap-2.5 text-[15px]">
              <input type="checkbox" className="mt-0.5 size-5 shrink-0" checked={leaveDiscordServer} onChange={(e) => setLeaveDiscordServer(e.target.checked)} />
              <span>
                디스코드 서버에서도 나가기
                <span className="block text-sm text-dim">StockRadar 디스코드 서버에서만 나갑니다.</span>
              </span>
            </label>
          )}
          <label className="flex gap-2.5 text-[15px] wrap-anywhere">
            <input type="checkbox" className="mt-0.5 size-5 shrink-0" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} />
            위 내용을 확인했고, {profile.memberId} 계정을 탈퇴합니다.
          </label>
          {withdraw.error && <Notice kind="error">{withdraw.error.message}</Notice>}
          <div className="flex gap-2.5">
            <button
              type="submit"
              disabled={!agreed || !(profile.hasPassword || confirmed) || withdraw.isPending || withdraw.isSuccess}
              className={solidDangerButtonClass}
            >
              탈퇴하기
            </button>
            <Link to="/profile" className={outlineButtonClass}>
              취소
            </Link>
          </div>
        </form>
      )}
    </section>
  )
}

const PROVIDERS: Record<string, string> = { google: '구글', discord: '디스코드' }

/** 비밀번호가 없는 회원의 본인 확인 (#366): 이메일로 받은 인증번호로, 이메일이 없으면 그 소셜 계정으로 다시 로그인해서 */
function IdentityCheck({ profile, confirmed, onConfirmed, failed }: { profile: Profile; confirmed: boolean; onConfirmed: () => void; failed: string | null }) {
  const start = useStartWithdrawalCheck()
  const byEmail = profile.memberId.includes('@')
  return (
    <section className="space-y-3">
      <h2 className="text-lg font-semibold">본인 확인</h2>
      {!confirmed && (
        <p className="text-[15px] text-dim">
          {byEmail ? '비밀번호가 없는 계정이라 이메일로 확인합니다.' : '이메일이 없는 계정이라 다시 로그인해서 확인합니다.'}
        </p>
      )}
      {byEmail ? (
        <CodeVerification kind="withdrawal" value={profile.memberId} verified={confirmed} onVerified={onConfirmed} />
      ) : confirmed ? (
        <p role="status" className="text-sm font-semibold text-accent">
          본인 확인을 마쳤습니다.
        </p>
      ) : (
        <>
          {failed && failed !== 'confirmed' && (
            <Notice kind="error">
              {failed === 'not_linked' ? '이 계정에 연결된 소셜 계정이 아닙니다.' : '본인 확인을 하지 못했습니다. 다시 시도해 주세요.'}
            </Notice>
          )}
          {start.error && <Notice kind="error">{start.error.message}</Notice>}
          <div className="flex flex-wrap gap-2.5">
            {profile.linkedProviders.map((provider) => (
              <button key={provider} type="button" disabled={start.isPending} className={outlineButtonClass} onClick={() => start.mutate(provider)}>
                {PROVIDERS[provider]}로 확인
              </button>
            ))}
          </div>
        </>
      )}
    </section>
  )
}
