import { useEffect, useRef, type ReactNode, type RefObject } from 'react'
import { Link } from 'react-router'
import { linkClass } from './form'

/**
 * 관리자의 문의와 신고 (#267): 왼쪽 목록에서 고르면 오른쪽에 내용이 나온다. 좁은 화면은 목록과 내용을 하나씩만 보여 준다.
 * 고른 것은 주소에 있어 새로고침해도 그대로다
 */
export default function AdminSplit({ title, left, tabs, detailLabel, selected, listTo, list, pick, detailRef, children }: {
  title: string
  /** 제목 옆의 남은 개수. 받기 전에는 비운다 */
  left?: string
  /** 제목 오른쪽의 미처리, 처리 완료 */
  tabs?: ReactNode
  detailLabel: string
  /** 고른 줄의 rowKey */
  selected?: string
  /** "목록으로"가 가는 곳 */
  listTo: string
  list: ReactNode
  /** 고르지 않았을 때 오른쪽에 적는 말. 목록이 비었으면 없다 */
  pick?: string
  detailRef: RefObject<HTMLElement | null>
  /** 고른 것의 내용 */
  children: ReactNode
}) {
  const listBox = useRef<HTMLDivElement>(null)
  const shown = useRef(selected)

  // 좁은 화면에서는 누른 줄이나 "목록으로"가 사라지므로 키보드 위치를 새로 나온 쪽으로 옮긴다
  useEffect(() => {
    const before = shown.current
    if (before === selected) return
    shown.current = selected
    if (selected) {
      const narrow = getComputedStyle(listBox.current!).display === 'none'
      if (narrow) window.scrollTo(0, 0)
      // 넓은 화면에서도 내용 안의 "다음 문의 보기"처럼 누른 것이 사라졌으면 옮긴다
      if (narrow || document.activeElement === document.body) detailRef.current!.focus({ preventScroll: true })
    } else listBox.current!.querySelector<HTMLElement>(`[data-row="${before}"]`)?.focus()
  }, [selected, detailRef])

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-baseline gap-x-3">
          <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">{title}</h1>
          {left && <p className="text-dim tabular-nums">{left}</p>}
        </div>
        {tabs}
      </div>
      <div className="items-start gap-8 lg:grid lg:grid-cols-[minmax(0,2fr)_minmax(0,3.4fr)]">
        <div ref={listBox} className={selected ? 'max-lg:hidden' : ''}>
          {list}
        </div>
        {selected ? (
          // 긴 목록의 아래쪽 줄을 눌러도 내용이 보이게 따라온다
          <section
            ref={detailRef}
            data-shown={selected}
            tabIndex={-1}
            aria-label={detailLabel}
            className="space-y-5 rounded-xl bg-panel p-5 sm:p-7 lg:sticky lg:top-22 lg:max-h-[calc(100dvh-7rem)] lg:overflow-y-auto"
          >
            <Link to={listTo} state={{ keepScroll: true }} className={`-mt-2.5 mb-1 inline-flex min-h-11 items-center text-sm lg:hidden ${linkClass}`}>
              목록으로
            </Link>
            {children}
          </section>
        ) : (
          pick && <p className="rounded-xl bg-panel p-7 text-dim max-lg:hidden">{pick}</p>
        )}
      </div>
    </div>
  )
}

/** 목록의 한 줄. 줄 전체가 링크다 */
export function AdminRow({ to, rowKey, selected, title, status, done, failed, children }: {
  to: string
  rowKey: string
  selected: boolean
  title: string
  status: string
  /** 처리해서 할 일이 없는 줄 */
  done: boolean
  /** 처리했지만 알려야 할 문제가 있는 줄 */
  failed?: boolean
  children: ReactNode
}) {
  return (
    <li>
      <Link
        to={to}
        state={{ keepScroll: true }}
        data-row={rowKey}
        aria-current={selected || undefined}
        className={`flex min-h-19 flex-col gap-1 rounded-xl border px-4 py-3.5 ${selected ? 'border-accent bg-panel' : 'hover:border-mute'}`}
      >
        <span className="flex justify-between gap-3">
          <span className="line-clamp-2 min-w-0 font-semibold wrap-anywhere">{title}</span>
          <span className={`shrink-0 text-[13px] leading-6 font-semibold ${failed ? 'text-danger' : done ? 'text-dim' : 'text-accent'}`}>{status}</span>
        </span>
        <span className="flex flex-wrap gap-x-3 text-sm text-dim tabular-nums wrap-anywhere">{children}</span>
      </Link>
    </li>
  )
}
