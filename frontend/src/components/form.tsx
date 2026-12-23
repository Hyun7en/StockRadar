import type { InputHTMLAttributes, ReactNode } from 'react'

/** 라벨 + 입력 한 줄 */
export function Field({ label, ...input }: { label: string } & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <label className="block space-y-1">
      <span className={labelClass}>{label}</span>
      <input {...input} className={`${inputClass} w-full`} />
    </label>
  )
}

const nicknameHint = '한글·영문·숫자·밑줄 2~12자'

/** 닉네임 입력 (가입·내 정보, #199). 규칙은 서버 NicknamePolicy와 같고, '관리자'처럼 쓸 수 없는 말은 서버가 알려 준다 */
export function NicknameField({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  return (
    <div className="space-y-1">
      <Field
        label="닉네임"
        autoComplete="off"
        required
        minLength={2}
        maxLength={12}
        pattern="[가-힣A-Za-z0-9_]+"
        title={nicknameHint}
        value={value}
        onChange={(e) => onChange(e.target.value)}
      />
      <p className={hintClass}>게시판에 보이는 이름입니다. {nicknameHint}</p>
    </div>
  )
}

export function Notice({ kind, children }: { kind: 'error' | 'success'; children: ReactNode }) {
  return (
    <p role={kind === 'error' ? 'alert' : 'status'} className={`text-sm ${kind === 'error' ? 'text-alert' : 'text-gold'}`}>
      {children}
    </p>
  )
}

/*
 * 화면에 쓰는 버튼·입력·링크 모양은 여기에만 둔다 (ADR 0024). 금색 바탕은 화면의 주요 동작 하나에만 쓴다.
 * 모서리는 기판 단자처럼 거의 각지게 두고, 그림자와 그라데이션은 쓰지 않는다.
 */
/** 화면의 주요 동작 (저장, 로그인, 글쓰기 등) */
export const buttonClass =
  'inline-block whitespace-nowrap rounded-sm bg-gold px-4 py-2 text-center font-semibold text-mask hover:brightness-110 disabled:opacity-50'
/** 좁은 자리의 주요 동작 (목표가 저장 등). 표의 행마다 반복되는 버튼은 금색이 재고 표시를 가리지 않게 테두리 버튼을 쓴다 */
export const smallButtonClass =
  'inline-block whitespace-nowrap rounded-sm bg-gold px-3 py-1 text-center text-sm font-semibold text-mask hover:brightness-110 disabled:opacity-50'
/** 주요 동작 옆의 취소 */
export const outlineButtonClass =
  'inline-block whitespace-nowrap rounded-sm border border-pad px-4 py-2 text-center hover:border-silk disabled:opacity-50'
/** 목록, 수정, 새로고침 같은 보조 동작 */
export const smallOutlineButtonClass =
  'inline-block whitespace-nowrap rounded-sm border border-pad px-3 py-1 text-center text-sm hover:border-silk disabled:opacity-50'
/** 삭제 */
export const dangerButtonClass =
  'inline-block whitespace-nowrap rounded-sm border border-alert px-3 py-1 text-center text-sm text-alert hover:bg-alert hover:text-mask disabled:opacity-50'
/** 되돌릴 수 없는 마지막 확인 (탈퇴하기) */
export const solidDangerButtonClass =
  'inline-block whitespace-nowrap rounded-sm bg-alert px-4 py-2 text-center font-semibold text-mask hover:brightness-110 disabled:opacity-50'

/** 글 안의 링크와 글자처럼 보이는 버튼 (다시 시도, 가격 추이 등) */
export const linkClass = 'underline decoration-pad underline-offset-4 hover:decoration-silk'

export const labelClass = 'text-sm text-silk-dim'
export const hintClass = 'text-xs text-silk-dim'
export const inputClass = 'rounded-sm border px-3 py-2 disabled:bg-mask disabled:text-silk-dim'

/** 새 비밀번호 규칙 안내 (서버 PasswordPolicy와 같은 내용, #81) */
export const passwordHint = '영문·숫자·특수문자 8~72자, 영문과 숫자를 하나 이상 넣어 주세요. (공백·한글 불가)'
