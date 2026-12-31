import { useCallback, useEffect, useState, type ReactNode } from 'react'
import Character from './Character'
import { NotifyContext, type Notify, type NotifyOptions } from './notify'

const SHOW_MS = 8000
const CHARACTER_MS = 4000

export default function NotifyProvider({ children }: { children: ReactNode }) {
  const [current, setCurrent] = useState<({ id: number; message: string } & NotifyOptions) | null>(null)
  // 같은 문구를 다시 알려도 새로 읽히고 시간도 새로 세도록 번호를 붙인다
  const notify = useCallback<Notify>(
    (message, options) => setCurrent((old) => ({ id: (old?.id ?? 0) + 1, message, ...options })),
    [],
  )

  useEffect(() => {
    if (!current) return
    const timer = setTimeout(() => setCurrent(null), current.expression ? CHARACTER_MS : SHOW_MS)
    return () => clearTimeout(timer)
  }, [current])

  return (
    <NotifyContext value={notify}>
      {children}
      {/* 알림이 생기기 전부터 있어야 화면 읽기 프로그램이 바뀐 것을 읽는다 */}
      <div aria-live="polite" className="pointer-events-none fixed inset-x-4 bottom-4 z-10 flex justify-center max-lg:group-has-data-bottom-bar/page:bottom-20">
        {current &&
          (current.quiet ? (
            <p key={current.id} className="sr-only">
              {current.message}
            </p>
          ) : current.expression ? (
            <div key={current.id} data-notice className="flex items-center gap-3.5 rounded-xl border border-mute bg-page py-3 pr-5 pl-3.5">
              <Character expression={current.expression} className="h-11 w-14 shrink-0" />
              <div className="break-keep">
                <p className="font-semibold">{current.message}</p>
                {current.detail && <p className="text-sm text-dim">{current.detail}</p>}
              </div>
            </div>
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
