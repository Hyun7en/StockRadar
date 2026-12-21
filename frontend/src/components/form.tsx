import type { InputHTMLAttributes, ReactNode } from 'react'

/** 라벨 + 입력 한 줄 */
export function Field({ label, ...input }: { label: string } & InputHTMLAttributes<HTMLInputElement>) {
  return (
    <label className="block space-y-1">
      <span className="text-sm font-medium">{label}</span>
      <input
        {...input}
        className="w-full rounded border px-3 py-2 disabled:bg-gray-100 disabled:text-gray-500"
      />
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
      <p className="text-xs text-gray-500">게시판에 보이는 이름입니다. {nicknameHint}</p>
    </div>
  )
}

export function Notice({ kind, children }: { kind: 'error' | 'success'; children: ReactNode }) {
  return (
    <p role={kind === 'error' ? 'alert' : 'status'} className={`text-sm ${kind === 'error' ? 'text-red-600' : 'text-green-700'}`}>
      {children}
    </p>
  )
}

export const buttonClass = 'rounded bg-blue-600 px-4 py-2 text-white hover:bg-blue-700 disabled:opacity-50'

/** 새 비밀번호 규칙 안내 (서버 PasswordPolicy와 같은 내용, #81) */
export const passwordHint = '영문·숫자·특수문자 8~72자, 영문과 숫자를 하나 이상 넣어 주세요. (공백·한글 불가)'
