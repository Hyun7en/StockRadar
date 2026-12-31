import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { NotifyContext, type Notify } from './notify'

const SHOW_MS = 8000

export default function NotifyProvider({ children }: { children: ReactNode }) {
  const [current, setCurrent] = useState<{ id: number; message: string; quiet: boolean } | null>(null)
  // 같은 문구를 다시 알려도 새로 읽히고 시간도 새로 세도록 번호를 붙인다
  const notify = useCallback<Notify>(
    (message, { quiet = false } = {}) => setCurrent((old) => ({ id: (old?.id ?? 0) + 1, message, quiet })),
    [],
  )

  useEffect(() => {
    if (!current) return
    const timer = setTimeout(() => setCurrent(null), SHOW_MS)
    return () => clearTimeout(timer)
  }, [current])

  return (
    <NotifyContext value={notify}>
      {children}
      {/* 알림이 생기기 전부터 있어야 화면 읽기 프로그램이 바뀐 것을 읽는다 */}
      <div aria-live="polite" className="pointer-events-none fixed inset-x-4 bottom-4 z-10 flex justify-center">
        {current &&
          (current.quiet ? (
            <p key={current.id} className="sr-only">
              {current.message}
            </p>
          ) : (
            <div key={current.id} data-notice className="pointer-events-auto flex items-center gap-4 rounded-lg bg-ink py-1 pr-1 pl-4 text-sm text-page">
              <p className="break-keep">{current.message}</p>
              <button type="button" onClick={() => setCurrent(null)} className="min-h-11 shrink-0 px-3 font-semibold">
                닫기
              </button>
            </div>
          ))}
      </div>
    </NotifyContext>
  )
}
