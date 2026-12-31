import type { ReactNode } from 'react'
import { formatDay } from '../api/boards'
import type { News } from '../api/news'

/** 기사를 쓴 매체로 가는 링크. 새 탭으로 연다 (#271) */
export function NewsLink({ news, className, children }: { news: News; className: string; children: ReactNode }) {
  return (
    <a href={news.url} target="_blank" rel="noopener" className={className}>
      {children}
      <span className="sr-only"> (새 탭)</span>
    </a>
  )
}

/** 매체와 기사가 나온 날짜. 예: 예시 매체, 12월 31일 */
export function NewsSource({ news }: { news: News }) {
  return (
    <>
      {news.source},{' '}
      <time dateTime={news.publishedOn} className="whitespace-nowrap">
        {formatDay(news.publishedOn)}
      </time>
    </>
  )
}

/** 관리자 화면의 날짜. 예: 2026.12.31 */
export function NewsDate({ value }: { value: string }) {
  return (
    <time dateTime={value} className="whitespace-nowrap tabular-nums">
      {value.replaceAll('-', '.')}
    </time>
  )
}
