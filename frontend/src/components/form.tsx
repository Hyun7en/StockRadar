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
