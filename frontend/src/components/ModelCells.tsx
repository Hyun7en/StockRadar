import { Link } from 'react-router'
import { formatWon, soldOutText, type ProductModel } from '../api/products'
import { cellClass, selectedCellClass } from './form'

/** 모델 12개와 저마다의 최저가. 제품 목록의 위쪽과 따라오는 줄이 함께 쓴다 (#354). 모델을 바꿔도 조건과 순서는 둔다 */
export function ModelCells({ models, slug, search, state, onPick }: {
  models?: ProductModel[]
  slug: string
  search: string
  state?: object
  onPick: () => void
}) {
  return (
    <div className="grid grid-cols-2 gap-2 md:grid-cols-4 lg:grid-cols-6">
      {models?.map((m) => (
        <Link
          key={m.slug}
          to={{ pathname: `/products/${m.slug}`, search }}
          state={state}
          onClick={onPick}
          aria-current={m.slug === slug ? 'page' : undefined}
          className={m.slug === slug ? selectedCellClass : cellClass}
        >
          <span className="font-semibold">{m.displayName}</span>{' '}
          <span className={`text-sm tabular-nums ${m.slug === slug ? '' : 'text-dim'}`}>
            {m.inStockCount === 0 ? soldOutText(m) : m.lowestPrice ? formatWon(m.lowestPrice) : '가격 정보 없음'}
          </span>
        </Link>
      ))}
    </div>
  )
}

/** 모델 이름과 ▾. 누르면 모델 12개를 펼친다 */
export function ModelMenuButton({ name, open, onClick, className }: { name?: string; open: boolean; onClick: () => void; className: string }) {
  return (
    <button type="button" aria-label={name && `${name}, 모델 바꾸기`} aria-expanded={open} onClick={onClick} className={`flex items-center gap-2.5 text-lg font-semibold ${className}`}>
      <span className="truncate">{name}</span>
      <svg viewBox="0 0 12 8" aria-hidden="true" className={`h-2 w-3 shrink-0 fill-none stroke-current ${open ? 'rotate-180' : ''}`} strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
        <path d="M1.5 1.5L6 6L10.5 1.5" />
      </svg>
    </button>
  )
}
