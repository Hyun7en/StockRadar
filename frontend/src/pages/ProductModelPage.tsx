import { useState } from 'react'
import { Link, NavLink, useParams } from 'react-router'
import { ApiError } from '../api/client'
import { useTracking, type Tracking } from '../api/interests'
import {
  formatWon,
  lastChecked,
  lowestInStock,
  stockLabel,
  useProductModels,
  useProducts,
  type Product,
} from '../api/products'
import { chipClass, linkClass, selectedChipClass, smallOutlineButtonClass } from '../components/form'
import PriceHistoryPanel from '../components/PriceHistoryPanel'
import TrackButton from '../components/TrackButton'

export default function ProductModelPage() {
  const { slug = '' } = useParams()
  const { data: models } = useProductModels()
  const { data: products, isPending, error, refetch, isFetching } = useProducts(slug)
  const model = models?.find((m) => m.slug === slug)

  if (error instanceof ApiError && error.status === 404) {
    return (
      <section className="space-y-4">
        <p>추적하지 않는 모델입니다.</p>
        <Link to="/products" className={linkClass}>
          상품 목록으로
        </Link>
      </section>
    )
  }

  const lowest = products && lowestInStock(products)
  const checkedAt = products && lastChecked(products)

  return (
    <section className="space-y-6">
      <nav className="flex flex-wrap gap-2">
        {models?.map((m) => (
          <NavLink
            key={m.slug}
            to={`/products/${m.slug}`}
            className={({ isActive }) => (isActive ? selectedChipClass : chipClass)}
          >
            {m.displayName}
          </NavLink>
        ))}
      </nav>

      {/* 제품 사진 대신 모델 이름을 크게 쓴다 (ADR 0025) */}
      <header className="space-y-2">
        <h1 className="text-4xl font-semibold tracking-tight">NVIDIA {model?.displayName ?? slug}</h1>
        <p className="text-dim">재입고 알림을 받으려면 상품의 알림 받기를 눌러 관심상품으로 등록하세요.</p>
        <p className="text-sm text-dim">현재 {products?.length ?? 0}개 상품 추적 중</p>
      </header>

      <div className="flex flex-col gap-3 rounded-xl bg-panel p-4 sm:flex-row sm:items-end sm:justify-between">
        {lowest ? (
          <div className="space-y-1">
            <p className="text-sm text-dim">재고 있는 상품 중 최저가</p>
            <p className="text-2xl font-semibold tabular-nums text-accent">{formatWon(lowest.price!)}</p>
            <p className="text-sm">
              <a href={lowest.productUrl} target="_blank" rel="noopener" className={linkClass}>
                {lowest.productName}
              </a>
              {lowest.storeName && <span className="ml-2 text-dim">{lowest.storeName}</span>}
            </p>
          </div>
        ) : (
          <p className="text-dim">{products ? '재고 있는 상품이 없습니다.' : ''}</p>
        )}
        <div className="flex items-center gap-3 text-sm text-dim">
          {checkedAt && <span>{checkedAt} 재고 확인</span>}
          <button type="button" onClick={() => refetch()} disabled={isFetching} className={smallOutlineButtonClass}>
            {isFetching ? '불러오는 중…' : '새로고침'}
          </button>
        </div>
      </div>

      <ProductTable products={products} isPending={isPending} error={error} />
    </section>
  )
}

function ProductTable({ products, isPending, error }: { products?: Product[]; isPending: boolean; error: Error | null }) {
  const tracking = useTracking()
  const message = isPending ? '불러오는 중…' : error ? error.message : products?.length === 0 ? '판매 중인 상품이 없습니다.' : null

  return (
    <table className="w-full border-collapse bg-panel text-sm">
      <thead className="border-b text-left text-xs text-dim">
        <tr>
          <th className="hidden whitespace-nowrap p-2 font-normal sm:table-cell">판매처</th>
          <th className="p-2 font-normal">제품명</th>
          <th className="whitespace-nowrap p-2 font-normal">재고</th>
          <th className="p-2 font-normal">가격</th>
          <th className="p-2 font-normal">알림</th>
        </tr>
      </thead>
      <tbody>
        {message ? (
          <tr>
            <td colSpan={5} className={`p-6 ${error ? 'text-danger' : 'text-dim'}`}>
              {message}
            </td>
          </tr>
        ) : (
          products?.map((p) => <ProductRow key={p.productStoreId} product={p} tracking={tracking} />)
        )}
      </tbody>
    </table>
  )
}

function ProductRow({ product, tracking }: { product: Product; tracking: Tracking }) {
  const stock = stockLabel(product)
  const [open, setOpen] = useState(false)
  const panelId = `price-history-${product.productStoreId}`
  return (
    <>
      <tr className="border-b last:border-0">
        <td className="hidden whitespace-nowrap p-2 sm:table-cell">{product.storeName ?? '-'}</td>
        <td className="p-2">
          {/* 휴대폰에서는 판매처 열을 숨기고 제품명 위에 보여 준다 */}
          <span className="block text-xs text-dim sm:hidden">{product.storeName ?? '-'}</span>
          <a href={product.productUrl} target="_blank" rel="noopener" className="underline-offset-4 hover:underline">
            {product.productName ?? '제품명 없음'}
          </a>
        </td>
        <td className={`whitespace-nowrap p-2 font-semibold ${stock.className}`}>{stock.text}</td>
        <td className="p-2">
          {product.price ? (
            <>
              <span className="block tabular-nums">{formatWon(product.price)}</span>
              <button
                type="button"
                aria-expanded={open}
                aria-controls={panelId}
                onClick={() => setOpen(!open)}
                className={`whitespace-nowrap py-1 text-xs text-dim ${linkClass}`}
              >
                가격 추이 <span aria-hidden>{open ? '▴' : '▾'}</span>
              </button>
            </>
          ) : (
            <span className="text-dim">가격 정보 없음</span>
          )}
        </td>
        <td className="p-2">
          <TrackButton product={product} tracking={tracking} />
        </td>
      </tr>
      {open && (
        <tr id={panelId} className="border-b bg-page last:border-0">
          <td colSpan={5} className="p-4">
            <PriceHistoryPanel productStoreId={product.productStoreId} />
          </td>
        </tr>
      )}
    </>
  )
}
