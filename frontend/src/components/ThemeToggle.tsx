import type { Theme } from '../theme'

/** 밝은 화면·어두운 화면 전환. 그림과 이름은 누르면 바뀔 화면을 가리킨다. row: 휴대폰 메뉴 안의 한 줄 */
export default function ThemeToggle({ theme, onChange, row = false }: { theme: Theme; onChange: (next: Theme) => void; row?: boolean }) {
  const next = theme === 'dark' ? 'light' : 'dark'
  const label = next === 'dark' ? '어두운 화면으로' : '밝은 화면으로'
  return (
    <button
      type="button"
      aria-label={row ? undefined : label}
      title={row ? undefined : label}
      onClick={() => onChange(next)}
      className={row ? 'flex min-h-11 w-full items-center justify-between' : '-mr-3 inline-grid size-11 shrink-0 place-items-center'}
    >
      {row && label}
      <svg viewBox="0 0 18 18" aria-hidden="true" className="size-5 fill-none stroke-current" strokeWidth="1.6" strokeLinejoin="round" strokeLinecap="round">
        {next === 'dark' ? (
          <path d="M14.5 10.8A6 6 0 0 1 7.2 3.5 6 6 0 1 0 14.5 10.8Z" />
        ) : (
          <>
            <circle cx="9" cy="9" r="3.4" />
            <path d="M9 1.5V3M9 15V16.5M1.5 9H3M15 9H16.5M3.7 3.7L4.8 4.8M13.2 13.2L14.3 14.3M3.7 14.3L4.8 13.2M13.2 4.8L14.3 3.7" />
          </>
        )}
      </svg>
    </button>
  )
}
