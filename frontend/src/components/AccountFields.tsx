import { useEffect, useId, useRef, useState, type InputHTMLAttributes, type ReactNode, type Ref } from 'react'
import { hintClass, inputClass, labelClass, Notice } from './form'

type InputProps = InputHTMLAttributes<HTMLInputElement> & { ref?: Ref<HTMLInputElement> }

/**
 * 비밀번호 칸 (#328). 눈 버튼을 누르면 보이고 다시 누르면 가려진다. 칸마다 따로이고 처음에는 늘 가려져 있다.
 * 엣지가 스스로 붙이는 눈은 숨겨 두 개가 되지 않게 한다
 */
export function PasswordField({ label, hint, children, ...input }: { label: string; hint?: string; children?: ReactNode } & InputProps) {
  const id = useId()
  const hintId = useId()
  const [visible, setVisible] = useState(false)
  return (
    <div className="space-y-1">
      <label htmlFor={id} className={`block ${labelClass}`}>
        {label}
      </label>
      <div className="relative">
        <input
          aria-describedby={hint && hintId}
          {...input}
          id={id}
          type={visible ? 'text' : 'password'}
          // 보이게 해도 맞춤법 검사로 밖에 보내거나 첫 글자를 대문자로 바꾸지 않게
          spellCheck={false}
          autoCapitalize="none"
          className={`${inputClass} w-full pr-12 [&::-ms-reveal]:hidden`}
        />
        <button
          type="button"
          aria-label={visible ? '비밀번호 숨기기' : '비밀번호 보기'}
          aria-controls={id}
          onClick={() => setVisible(!visible)}
          className="absolute inset-y-0 right-0 grid w-11 place-items-center rounded-lg text-dim hover:text-ink"
        >
          <svg viewBox="0 0 24 24" aria-hidden="true" className="size-5 fill-none stroke-current" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
            <path d="M2.5 12C4.5 8 8 5.8 12 5.8S19.5 8 21.5 12C19.5 16 16 18.2 12 18.2S4.5 16 2.5 12Z" />
            <circle cx="12" cy="12" r="3" />
            {visible && <path d="M4.5 19.5L19.5 4.5" />}
          </svg>
        </button>
      </div>
      {hint && (
        <p id={hintId} className={`break-keep ${hintClass}`}>
          {hint}
        </p>
      )}
      {children}
    </div>
  )
}

/** 비밀번호 확인 칸 (#328). 쓰기 시작하면 위 칸과 같은지 바로 알리고, 다르면 폼이 보내지지 않고 이 칸으로 온다 */
export function PasswordConfirmField({ label, password, value, onChange }: { label: string; password: string; value: string; onChange: (value: string) => void }) {
  const input = useRef<HTMLInputElement>(null)
  const statusId = useId()
  // 빈 칸은 required가 맡아 브라우저가 알린다
  const different = value !== '' && password !== value
  useEffect(() => input.current!.setCustomValidity(different ? '비밀번호가 서로 다릅니다.' : ''), [different])
  return (
    <PasswordField
      ref={input}
      label={label}
      autoComplete="new-password"
      required
      aria-invalid={different}
      aria-describedby={statusId}
      value={value}
      onChange={(e) => onChange(e.target.value)}
      // 이유는 아래에 이미 있으므로 브라우저의 말풍선으로 가리지 않는다. 앞의 칸이 모두 맞을 때만 이 칸으로 온다
      onInvalid={(e) => {
        const field = e.currentTarget
        if (!field.validity.customError) return
        e.preventDefault()
        const fields = Array.from((field.form?.elements ?? []) as HTMLCollectionOf<HTMLInputElement>)
        if (fields.find((el) => !el.validity.valid) === field) field.focus()
      }}
    >
      {/* 글자가 생기기 전부터 있어야 화면 읽기 프로그램이 바뀐 것을 읽는다 */}
      <p id={statusId} role="status" className={`text-sm font-semibold ${different ? 'text-danger' : 'text-accent'}`}>
        {value && (different ? '비밀번호가 서로 다릅니다.' : '비밀번호가 일치합니다.')}
      </p>
    </PasswordField>
  )
}

const DOMAINS = ['gmail.com', 'naver.com', 'daum.net', 'kakao.com', 'outlook.com']

/** "@"까지 썼을 때 고를 주소. 다 썼거나 목록에 없는 주소를 쓰고 있으면 없다 */
function suggest(value: string) {
  const [id, domain, ...rest] = value.trim().split('@')
  if (!id || domain === undefined || rest.length) return []
  return DOMAINS.filter((d) => d.startsWith(domain.toLowerCase()) && d !== domain.toLowerCase()).map((d) => `${id}@${d}`)
}

/**
 * 이메일 칸 (#328). "@"를 치면 자주 쓰는 주소가 아래에 나오고, 누르거나 화살표와 엔터로 고른다. 목록에 없으면 그냥 계속 쓴다.
 * 칸을 둘로 나누지 않아 브라우저 자동 완성과 붙여넣기가 그대로 된다
 */
export function EmailField({ label, error, value, onChange, ...input }: { label: string; error?: string; value: string; onChange: (value: string) => void } & Omit<InputProps, 'value' | 'onChange'>) {
  const listId = useId()
  const errorId = useId()
  const [open, setOpen] = useState(false)
  const [active, setActive] = useState(-1)
  const list = open ? suggest(value) : []
  const describedBy = [error && errorId, input['aria-describedby']].filter(Boolean).join(' ')
  const pick = (address: string) => {
    onChange(address)
    setOpen(false)
  }

  return (
    <div className="space-y-1">
      <div className="relative">
        <label className="block space-y-1">
          <span className={labelClass}>{label}</span>
          <input
            {...input}
            type="email"
            role="combobox"
            aria-autocomplete="list"
            aria-expanded={list.length > 0}
            aria-controls={listId}
            aria-activedescendant={list[active] && `${listId}-${active}`}
            aria-invalid={error ? true : undefined}
            aria-describedby={describedBy || undefined}
            value={value}
            onChange={(e) => {
              onChange(e.target.value)
              setOpen(true)
              setActive(-1)
            }}
            onBlur={() => setOpen(false)}
            onKeyDown={(e) => {
              if (!list.length) return
              if (e.key === 'ArrowDown') setActive((active + 1) % list.length)
              else if (e.key === 'ArrowUp') setActive(active <= 0 ? list.length - 1 : active - 1)
              else if (e.key === 'Enter' && list[active]) pick(list[active])
              else if (e.key === 'Escape') setOpen(false)
              else return
              e.preventDefault() // 화살표로 커서가 움직이거나, 엔터로 폼을 보내거나, Esc로 창이 닫히지 않게
            }}
            className={`${inputClass} w-full`}
          />
        </label>
        {list.length > 0 && (
          <ul id={listId} role="listbox" aria-label="이메일 주소 고르기" className="absolute inset-x-0 top-full z-10 mt-1 rounded-lg border border-mute bg-page p-1">
            {list.map((address, i) => (
              <li
                key={address}
                id={`${listId}-${i}`}
                role="option"
                aria-selected={i === active}
                // 누르는 동안 칸이 커서를 잃으면 목록이 먼저 닫혀 고를 수 없다
                onPointerDown={(e) => e.preventDefault()}
                onMouseDown={(e) => e.preventDefault()}
                onClick={() => pick(address)}
                className={`flex min-h-11 cursor-pointer items-center rounded-md px-2.5 wrap-anywhere hover:bg-panel ${i === active ? 'bg-panel' : ''}`}
              >
                {address}
              </li>
            ))}
          </ul>
        )}
      </div>
      {error && (
        <div id={errorId}>
          <Notice kind="error">{error}</Notice>
        </div>
      )}
    </div>
  )
}
