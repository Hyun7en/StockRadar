import { useId, type InputHTMLAttributes, type ReactNode } from 'react'

/** 라벨 + 입력 한 줄. hint는 칸 아래의 안내로, 칸의 이름에 섞이지 않게 label 밖에 두고 설명으로 잇는다 */
export function Field({ label, hint, ...input }: { label: string; hint?: string } & InputHTMLAttributes<HTMLInputElement>) {
  const hintId = useId()
  return (
    <div className="space-y-1">
      <label className="block space-y-1">
        <span className={labelClass}>{label}</span>
        <input aria-describedby={hint && hintId} {...input} className={`${inputClass} w-full ${input.readOnly ? 'bg-panel text-dim' : ''}`} />
      </label>
      {hint && (
        <p id={hintId} className={`break-keep ${hintClass}`}>
          {hint}
        </p>
      )}
    </div>
  )
}

const nicknameHint = '한글·영문·숫자·밑줄 2~12자'

/** 닉네임 입력 (가입·내 정보, #199). 규칙은 서버 NicknamePolicy와 같고, '관리자'처럼 쓸 수 없는 말은 서버가 알려 준다 */
export function NicknameField({ value, onChange, hint, readOnly }: {
  value: string
  onChange: (value: string) => void
  /** 규칙 앞에 붙일 안내. 바꿀 수 없을 때는 규칙 없이 이것만 보인다 */
  hint?: string
  readOnly?: boolean
}) {
  return (
    <Field
      label="닉네임"
      hint={readOnly ? hint : `${hint ?? '커뮤니티에 보이는 이름입니다.'} ${nicknameHint}`}
      readOnly={readOnly}
      autoComplete="off"
      required
      minLength={2}
      maxLength={12}
      pattern="[가-힣A-Za-z0-9_]+"
      title={nicknameHint}
      value={value}
      onChange={(e) => onChange(e.target.value)}
    />
  )
}

type PriceInputProps = { digits: string; onChange: (digits: string) => void } & Omit<InputHTMLAttributes<HTMLInputElement>, 'value' | 'onChange'>

/** 금액 입력 (원). digits는 숫자만 든 글자이고 쉼표는 화면에서 붙인다. 서버 한도(1억원)가 9자리다 */
export function PriceInput({ digits, onChange, ...input }: PriceInputProps) {
  return (
    <input
      {...input}
      inputMode="numeric"
      autoComplete="off"
      value={digits && Number(digits).toLocaleString('ko-KR')}
      onChange={(e) => onChange(e.target.value.replace(/\D/g, '').replace(/^0+/, '').slice(0, 9))}
    />
  )
}

export function Notice({ kind, children }: { kind: 'error' | 'success'; children: ReactNode }) {
  return (
    <p role={kind === 'error' ? 'alert' : 'status'} className={`text-sm ${kind === 'error' ? 'text-danger' : 'text-accent'}`}>
      {children}
    </p>
  )
}

/*
 * 화면에 쓰는 버튼·입력·링크·선택 모양은 여기에만 둔다 (ADR 0025). 파란 바탕(accent)은 화면의 주요 동작 하나에만 쓴다.
 * 모서리는 버튼과 입력칸 8px, 패널 12px이고 그림자와 그라데이션은 쓰지 않는다. 누르는 높이는 44px이다.
 */
const button = 'inline-flex min-h-11 items-center justify-center whitespace-nowrap rounded-lg border px-4.5 py-2 text-[15px] font-semibold disabled:opacity-50'
/** 표의 줄 안처럼 좁은 자리 */
const smallButton = 'inline-flex min-h-9 items-center justify-center whitespace-nowrap rounded-lg border px-3 py-1 text-sm disabled:opacity-50'
const solidHover = 'hover:brightness-95 dark:hover:brightness-110'

/** 화면의 주요 동작 (저장, 로그인, 글쓰기 등) */
export const buttonClass = `${button} ${solidHover} border-accent bg-accent text-on-accent`
/** 주요 동작 옆의 취소 */
export const outlineButtonClass = `${button} border-mute hover:border-ink`
/** 켜져 있는 알림 버튼. 크기는 outlineButtonClass와 같다 (#355) */
export const trackedButtonClass = `${button} bg-panel hover:border-mute`
/** 목록, 수정, 새로고침 같은 보조 동작 */
export const smallOutlineButtonClass = `${smallButton} border-mute hover:border-ink`
/** 글과 댓글의 수정, 삭제처럼 내용보다 눈에 띄면 안 되는 동작. 누르는 높이는 44px이고 줄 높이는 늘리지 않는다 */
export const textButtonClass = '-my-2.5 inline-flex min-h-11 items-center whitespace-nowrap text-sm text-dim hover:text-ink'
/** 되돌릴 수 없는 마지막 확인 (탈퇴하기) */
export const solidDangerButtonClass = `${button} ${solidHover} border-danger bg-danger text-on-accent`

const chip = 'inline-flex min-h-10 items-center whitespace-nowrap rounded-full border px-3.5 text-[15px] font-semibold'
/** 여럿 중 하나 고르기 (모델, 말머리, 그래프 기간). 고른 것은 색만이 아니라 aria-pressed나 aria-current로도 알린다 */
export const chipClass = `${chip} text-dim hover:border-mute hover:text-ink`
export const selectedChipClass = `${chip} border-ink bg-ink text-page`

const cell = 'flex flex-col rounded-lg border px-3.5 py-2.5 text-[15px] whitespace-nowrap'
/** 이름과 값 두 줄짜리 고르기 칸 (상품 목록의 모델, #354) */
export const cellClass = `${cell} bg-page hover:border-mute`
export const selectedCellClass = `${cell} border-ink bg-ink text-page`

/** 글 안의 링크와 글자처럼 보이는 버튼 (다시 시도, 가격 추이 등) */
export const linkClass = 'underline decoration-mute underline-offset-4 hover:decoration-ink'
const formLink = 'inline-flex min-h-11 items-center text-[15px] underline-offset-4 hover:underline'
/** 로그인과 계정 화면의 폼 아래에서 다른 화면으로 가는 링크 */
export const formLinkClass = `${formLink} text-dim`
/** 그중 먼저 고를 것 */
export const strongFormLinkClass = `${formLink} font-semibold text-ink`

export const labelClass = 'text-sm text-dim'
export const hintClass = 'text-sm text-dim'
export const inputClass = 'min-h-11 rounded-lg border px-3.5 py-2 disabled:bg-panel disabled:text-dim'

/** 새 비밀번호 규칙 안내 (서버 PasswordPolicy와 같은 내용, #81) */
export const passwordHint = '영문·숫자·특수문자 8~72자, 영문과 숫자를 하나 이상 넣어 주세요. (공백·한글 불가)'
