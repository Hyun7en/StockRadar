import { useState } from 'react'
import { Link } from 'react-router'
import { LoadError } from '../components/Guide'
import { useProfile, useWithdraw } from '../api/members'
import { PasswordField } from '../components/AccountFields'
import { Notice, outlineButtonClass, solidDangerButtonClass } from '../components/form'

/** 회원 탈퇴 (#167): 지워지는 것과 남는 것을 먼저 보여 주고, 비밀번호와 동의를 확인한다 (ADR 0017) */
export default function WithdrawPage() {
  const { data: profile, isPending, error } = useProfile()
  const withdraw = useWithdraw()
  const [password, setPassword] = useState('')
  const [agreed, setAgreed] = useState(false)

  return (
    <section className="mx-auto max-w-170 space-y-6 break-keep">
      <div className="space-y-3">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">회원 탈퇴</h1>
        <p>탈퇴하면 바로 처리되고 되돌릴 수 없습니다.</p>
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
          </ul>
        </section>
      </div>

      {isPending && <p className="text-dim">불러오는 중…</p>}
      {error && <LoadError error={error} />}
      {profile && (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            withdraw.mutate(profile.hasPassword ? password : null)
          }}
          className="max-w-100 space-y-4"
        >
          {profile.hasPassword && (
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
          )}
          <label className="flex gap-2.5 text-[15px] wrap-anywhere">
            <input type="checkbox" className="mt-0.5 size-5 shrink-0" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} />
            위 내용을 확인했고, {profile.memberId} 계정을 탈퇴합니다.
          </label>
          {withdraw.error && <Notice kind="error">{withdraw.error.message}</Notice>}
          <div className="flex gap-2.5">
            <button
              type="submit"
              disabled={!agreed || withdraw.isPending || withdraw.isSuccess}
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
