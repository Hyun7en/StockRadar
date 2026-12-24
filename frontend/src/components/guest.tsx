import { useId } from 'react'
import { Link, useLocation } from 'react-router'
import { Field, hintClass, linkClass, NicknameField } from './form'

/** 작성자 닉네임. 비회원 글·댓글이면 "비회원"을 붙인다 (#230). 닉네임에는 '비회원'을 쓸 수 없어 흉내 낼 수 없다 */
export function WriterName({ nickname, guest }: { nickname: string; guest: boolean }) {
  return (
    <>
      {nickname}
      {guest && <span className="ml-1 inline-block whitespace-nowrap rounded-sm border px-1.5 text-xs font-normal text-dim">비회원</span>}
    </>
  )
}

export type GuestInfo = { guestNickname: string; guestPassword: string }

/**
 * 로그인하지 않고 글·댓글을 쓸 때의 닉네임과 비밀번호 (#230). 규칙은 서버 BoardWriteGuard와 같다.
 * 비밀번호는 이 글·댓글에만 쓰므로 브라우저가 계정 비밀번호를 채우거나 저장하지 않게 new-password로 둔다.
 */
export function GuestFields({ what, value, onChange }: { what: '글' | '댓글'; value: GuestInfo; onChange: (value: GuestInfo) => void }) {
  const { pathname, search } = useLocation()
  const titleId = useId()
  return (
    <div role="group" aria-labelledby={titleId} className="min-w-0 space-y-3.5 rounded-xl bg-panel px-6 py-5">
      <div className="flex flex-wrap justify-between gap-x-4 gap-y-1">
        <p id={titleId} className="font-semibold">
          비회원으로 쓰기
        </p>
        <p className="text-[15px] text-dim">
          회원이면{' '}
          <Link to="/login" state={{ from: pathname + search }} className={`text-ink ${linkClass}`}>
            로그인
          </Link>
          하고 쓰세요
        </p>
      </div>
      <div className="grid gap-3.5 sm:grid-cols-2">
        <NicknameField value={value.guestNickname} onChange={(guestNickname) => onChange({ ...value, guestNickname })} />
        <div className="space-y-1">
          <Field
            label={`${what} 비밀번호`}
            type="password"
            autoComplete="new-password"
            required
            minLength={4}
            maxLength={72}
            value={value.guestPassword}
            onChange={(e) => onChange({ ...value, guestPassword: e.target.value })}
          />
          <p className={hintClass}>4자 이상. {what === '글' ? '고치거나 지울' : '지울'} 때 씁니다.</p>
        </div>
      </div>
      <ul className="list-disc pl-4.5 text-sm break-keep text-dim">
        <li>비밀번호를 잊으면 {what === '글' ? '고치거나 지울' : '지울'} 수 없습니다.</li>
        <li>링크는 넣을 수 없습니다.</li>
        <li>
          작성 IP를 3개월 동안 보관합니다 (
          <Link to="/privacy" target="_blank" className={`text-ink ${linkClass}`}>
            개인정보 처리방침
          </Link>
          ).
        </li>
      </ul>
    </div>
  )
}
