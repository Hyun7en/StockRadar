import { useId, useRef, type ComponentType } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router'
import type { Page } from '../api/client'
import { outlineButtonClass } from './form'
import { LoadError } from './Guide'
import Pagination from './Pagination'

/**
 * 내 정보의 목록 (내 상품, 내가 쓴 글, 내가 쓴 댓글, #263): 불러오기, 비었을 때, 쪽 번호가 같다.
 * 쪽은 주소(?page=)에 있어 글을 보거나 고치고 돌아와도 그 쪽이다.
 */
export default function MyList<T>({ title, query, empty, itemKey, Row }: {
  /** 화면 읽기 프로그램에 개수와 함께 읽힌다 */
  title: string
  query: { data?: Page<T>; error: Error | null; isPlaceholderData: boolean }
  empty: { text: string; to: string; action: string }
  itemKey: (item: T) => number
  /** 목록의 한 줄(li). removed는 줄을 지운 뒤에 부른다 */
  Row: ComponentType<{ item: T; removed: () => void }>
}) {
  const [, setParams] = useSearchParams()
  const heading = useRef<HTMLHeadingElement>(null)
  const headingId = useId()
  const { data, error, isPlaceholderData } = query

  // 다시 받기에 실패해도 보던 목록은 둔다
  if (!data) return error ? <LoadError error={error} /> : <p className="min-h-screen text-dim">불러오는 중…</p>

  /** 누른 버튼이 줄과 함께 사라지므로 키보드 위치를 목록 앞으로 옮긴다. 그사이 다른 칸에 쓰고 있으면 그대로 둔다 */
  const removed = () => {
    if (!(document.activeElement instanceof HTMLInputElement)) heading.current?.focus({ preventScroll: true })
  }
  return (
    <section aria-labelledby={headingId} className="space-y-7">
      <h2 id={headingId} ref={heading} tabIndex={-1} className="sr-only">
        {title} {data.totalElements}개
      </h2>
      {/* 쪽의 마지막 것을 지웠거나 그사이 줄었으면 남은 마지막 쪽으로 */}
      {!isPlaceholderData && data.content.length === 0 && data.number > 0 && (
        <Navigate to={{ search: data.totalPages > 1 ? `?page=${data.totalPages - 1}` : '' }} replace />
      )}
      {data.totalElements === 0 ? (
        <div className="space-y-4 py-6">
          <p className="break-keep text-dim">{empty.text}</p>
          <Link to={empty.to} className={outlineButtonClass}>
            {empty.action}
          </Link>
        </div>
      ) : (
        <ul aria-labelledby={headingId} className="divide-y border-b">
          {data.content.map((item) => (
            <Row key={itemKey(item)} item={item} removed={removed} />
          ))}
        </ul>
      )}
      <Pagination
        page={data}
        onChange={(page) => {
          setParams(page ? { page: String(page) } : {})
          window.scrollTo(0, 0) // 번호가 목록 아래에 있어서, 그대로 두면 새 쪽의 끝이 보인다
        }}
      />
    </section>
  )
}
