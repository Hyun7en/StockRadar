import { useId, useRef, type ComponentType, type ReactNode } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router'
import type { Page } from '../api/client'
import { outlineButtonClass } from './form'
import { LoadError } from './Guide'
import Pagination from './Pagination'

/**
 * 내 정보의 목록 (내 상품, 내 글, 내 댓글, 내 문의, #263): 불러오기, 비었을 때, 쪽 번호가 같다.
 * 쪽은 주소(?page=)에 있어 글을 보거나 고치고 돌아와도 그 쪽이다.
 */
export default function MyList<T>({ title, action, filter, query, empty, itemKey, Row }: {
  /** 화면 읽기 프로그램에 개수와 함께 읽힌다. action이 있으면 눈에도 보인다 */
  title: string
  /** 제목 옆의 버튼. 목록이 비었으면 empty의 버튼만 보인다 */
  action?: ReactNode
  /** 제목과 목록 사이의 고르기 */
  filter?: ReactNode
  query: { data?: Page<T>; error: Error | null; isPlaceholderData: boolean }
  empty: { text: string; to: string; action: string }
  itemKey: (item: T) => number
  /** 목록의 한 줄(li). removed는 줄을 지운 뒤에 부른다 */
  Row: ComponentType<{ item: T; removed: () => void }>
}) {
  const [params, setParams] = useSearchParams()
  const heading = useRef<HTMLHeadingElement>(null)
  const headingId = useId()
  const { data, error, isPlaceholderData } = query

  // 다시 받기에 실패해도 보던 목록은 둔다
  if (!data) return error ? <LoadError error={error} /> : <p className="min-h-screen text-dim">불러오는 중…</p>

  /** 누른 버튼이 줄과 함께 사라지므로 키보드 위치를 목록 앞으로 옮긴다. 그사이 다른 칸에 쓰고 있으면 그대로 둔다 */
  const removed = () => {
    if (!(document.activeElement instanceof HTMLInputElement)) heading.current?.focus({ preventScroll: true })
  }
  /** 고른 분류처럼 주소에 있는 다른 것은 그대로 두고 쪽만 바꾼다 */
  const toPage = (page: number) => {
    const next = new URLSearchParams(params)
    if (page) next.set('page', String(page))
    else next.delete('page')
    return next
  }
  const headed = action !== undefined && data.totalElements > 0
  return (
    <section aria-labelledby={headingId} className="space-y-7">
      <div className={headed ? 'flex items-center justify-between gap-4' : 'sr-only'}>
        <h2 id={headingId} ref={heading} tabIndex={-1} className="text-xl font-semibold outline-none">
          {title} {data.totalElements}개
        </h2>
        {headed && action}
      </div>
      {filter}
      {/* 쪽의 마지막 것을 지웠거나 그사이 줄었으면 남은 마지막 쪽으로 */}
      {!isPlaceholderData && data.content.length === 0 && data.number > 0 && (
        <Navigate to={{ search: toPage(Math.max(data.totalPages - 1, 0)).toString() }} replace />
      )}
      {data.totalElements === 0 ? (
        <div className="space-y-4 py-6">
          <p className="break-keep text-dim">{empty.text}</p>
          <Link to={empty.to} className={outlineButtonClass}>
            {empty.action}
          </Link>
        </div>
      ) : (
        <ul aria-labelledby={headingId} className="divide-y border-y">
          {data.content.map((item) => (
            <Row key={itemKey(item)} item={item} removed={removed} />
          ))}
        </ul>
      )}
      <Pagination
        page={data}
        onChange={(page) => {
          setParams(toPage(page))
          window.scrollTo(0, 0) // 번호가 목록 아래에 있어서, 그대로 두면 새 쪽의 끝이 보인다
        }}
      />
    </section>
  )
}
