import type { ReactNode } from 'react'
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
