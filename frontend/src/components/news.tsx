import type { ReactNode } from 'react'
import { formatDateTime } from '../api/boards'
import type { News } from '../api/news'
import { timeAgo } from '../api/products'

/** 기사를 쓴 매체로 가는 링크. 새 탭으로 연다 (#271) */
export function NewsLink({ news, className, children }: { news: News; className: string; children: ReactNode }) {
  return (
    <a href={news.url} target="_blank" rel="noopener" className={className}>
      {children}
      <span className="sr-only"> (새 탭)</span>
    </a>
  )
}

/** 올린 지 지난 시간. 정확한 시각은 마우스를 올리면 보인다 */
export function NewsTime({ value }: { value: string }) {
  return (
    <time dateTime={value} title={formatDateTime(value)} className="whitespace-nowrap tabular-nums">
      {timeAgo(value)}
    </time>
  )
}

/** 기사가 나온 날짜. 예: 2026.12.31 */
export function NewsDate({ value }: { value: string }) {
  return (
    <time dateTime={value} className="whitespace-nowrap tabular-nums">
      {value.replaceAll('-', '.')}
    </time>
  )
}
