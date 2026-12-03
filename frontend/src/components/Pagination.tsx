import type { ButtonHTMLAttributes } from 'react'
import type { Page } from '../api/client'

/** 이전 / 번호 / 다음. 한 페이지뿐이면 그리지 않는다 */
export default function Pagination({ page, onChange }: { page: Page<unknown>; onChange: (page: number) => void }) {
  if (page.totalPages <= 1) return null
  return (
    <nav aria-label="페이지" className="flex justify-center gap-1">
      <PageButton disabled={page.first} onClick={() => onChange(page.number - 1)}>
        이전
      </PageButton>
      {Array.from({ length: page.totalPages }, (_, i) => (
        <PageButton key={i} current={i === page.number} onClick={() => onChange(i)}>
          {i + 1}
        </PageButton>
      ))}
      <PageButton disabled={page.last} onClick={() => onChange(page.number + 1)}>
        다음
      </PageButton>
    </nav>
  )
}

function PageButton({ current, ...props }: { current?: boolean } & ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button
      type="button"
      aria-current={current ? 'page' : undefined}
      className={`rounded border px-3 py-1 disabled:opacity-40 ${current ? 'border-blue-600 bg-blue-600 text-white' : 'bg-white'}`}
      {...props}
    />
  )
}
