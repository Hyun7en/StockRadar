import type { ButtonHTMLAttributes } from 'react'
import type { Page } from '../api/client'
import { pageItems } from './pageItems'

/** 이전 / 번호 / 다음. 한 페이지뿐이면 그리지 않는다 */
export default function Pagination({ page, onChange }: { page: Page<unknown>; onChange: (page: number) => void }) {
  if (page.totalPages <= 1) return null
  return (
    <nav aria-label="페이지" className="flex flex-wrap items-center justify-center gap-1 sm:gap-1.5">
      {/* 글자 대신 화살표: 끝 페이지(1 … 26~30)에서도 360px 폭 한 줄에 들어가게 (#224) */}
      <PageButton aria-label="이전" disabled={page.first} onClick={() => onChange(page.number - 1)}>
        ‹
      </PageButton>
      {pageItems(page.number, page.totalPages).map((i, slot) =>
        i === null ? (
          <span key={`gap-${slot}`} aria-hidden="true" className="px-1 text-dim">
            …
          </span>
        ) : (
          <PageButton key={i} current={i === page.number} onClick={() => onChange(i)}>
            {i + 1}
          </PageButton>
        ),
      )}
      <PageButton aria-label="다음" disabled={page.last} onClick={() => onChange(page.number + 1)}>
        ›
      </PageButton>
    </nav>
  )
}

function PageButton({ current, ...props }: { current?: boolean } & ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button
      type="button"
      aria-current={current ? 'page' : undefined}
      className={`h-11 min-w-8 rounded-lg border px-1.5 text-sm font-semibold tabular-nums disabled:opacity-40 sm:min-w-11 sm:text-base ${current ? 'border-ink bg-ink text-page' : 'text-dim enabled:hover:border-mute enabled:hover:text-ink'}`}
      {...props}
    />
  )
}
