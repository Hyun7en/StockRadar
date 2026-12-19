import { useState } from 'react'
import { Link } from 'react-router'
import { useProfile, useWithdraw } from '../api/members'
import { Field, Notice } from '../components/form'

/** 회원 탈퇴 (#167): 지워지는 것과 남는 것을 먼저 보여 주고, 비밀번호와 동의를 확인한다 (ADR 0017) */
export default function WithdrawPage() {
  const { data: profile, isPending, error } = useProfile()
  const withdraw = useWithdraw()
  const [password, setPassword] = useState('')
  const [agreed, setAgreed] = useState(false)

  return (
    <section className="mx-auto max-w-sm space-y-6 break-keep">
      <h1 className="text-2xl font-bold">회원 탈퇴</h1>
      <p>탈퇴하면 바로 처리되고 되돌릴 수 없습니다.</p>

      <div className="space-y-2 rounded border bg-white p-4 text-sm">
        <h2 className="font-semibold">지워집니다</h2>
        <ul className="list-disc space-y-1 pl-5 text-gray-700">
          <li>이메일, 비밀번호, 이름, 휴대폰 번호, 소셜 계정 연결</li>
          <li>관심상품과 목표가, 알림 설정과 발송 기록</li>
          <li>고객문의와 답변 (기다리던 답변도 받을 수 없습니다)</li>
        </ul>
      </div>
      <div className="space-y-2 rounded border bg-white p-4 text-sm">
        <h2 className="font-semibold">남습니다</h2>
        <ul className="list-disc space-y-1 pl-5 text-gray-700">
          <li>커뮤니티에 쓴 글과 댓글. 작성자 이름은 탈퇴한 회원으로 바뀝니다.</li>
          <li>탈퇴한 뒤에는 지울 수 없으니, 지울 글이 있으면 먼저 지워 주세요.</li>
        </ul>
      </div>

      {isPending && <p className="text-gray-500">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {profile && (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            withdraw.mutate(profile.hasPassword ? password : null)
          }}
          className="space-y-4"
        >
          {profile.hasPassword && (
            <Field
              label="비밀번호"
              type="password"
              autoComplete="current-password"
              required
              value={password}
              onChange={(e) => {
                withdraw.reset()
                setPassword(e.target.value)
              }}
            />
          )}
          <label className="flex gap-2 text-sm">
            <input type="checkbox" className="mt-0.5 size-4 shrink-0" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} />
            위 내용을 확인했고, {profile.memberId} 계정을 탈퇴합니다.
          </label>
          {withdraw.error && <Notice kind="error">{withdraw.error.message}</Notice>}
          <div className="flex gap-2">
            <button
              type="submit"
              disabled={!agreed || withdraw.isPending || withdraw.isSuccess}
              className="flex-1 rounded bg-red-600 px-4 py-2 text-white hover:bg-red-700 disabled:opacity-50"
            >
              탈퇴하기
            </button>
            <Link to="/profile" className="rounded border bg-white px-4 py-2 hover:bg-gray-50">
              취소
            </Link>
          </div>
        </form>
      )}
    </section>
  )
}
