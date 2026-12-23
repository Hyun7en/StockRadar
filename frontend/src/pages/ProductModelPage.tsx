import { useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, NavLink, useLocation, useNavigate, useParams } from 'react-router'
import { isLoggedIn, type Me } from '../api/auth'
import { ApiError } from '../api/client'
import {
  formatWon,
  lastChecked,
  lowestInStock,
  stockLabel,
  useProductModels,
  useProducts,
  useTrackProduct,
  type Product,
} from '../api/products'
import { linkClass, smallOutlineButtonClass } from '../components/form'
import PriceHistoryPanel from '../components/PriceHistoryPanel'
import { isTrialProduct } from '../demo'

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
            className={({ isActive }) =>
              `rounded-sm border px-3 py-1 text-sm ${isActive ? 'border-silk bg-silk font-semibold text-mask' : 'border-pad text-silk-dim hover:border-silk hover:text-silk'}`
            }
          >
            {m.displayName}
          </NavLink>
        ))}
      </nav>

      {/* 제품 사진 대신 모델 이름을 크게 쓴다 (ADR 0024) */}
      <header className="space-y-2">
        <h1 className="text-4xl font-semibold tracking-tight">NVIDIA {model?.displayName ?? slug}</h1>
        <p className="text-silk-dim">재입고 알림을 받으려면 상품의 알림 받기를 눌러 관심상품으로 등록하세요.</p>
        <p className="text-sm text-silk-dim">현재 {products?.length ?? 0}개 상품 추적 중</p>
      </header>

      <div className="flex flex-col gap-3 bg-board p-4 sm:flex-row sm:items-end sm:justify-between">
        {lowest ? (
          <div className="space-y-1">
            <p className="text-sm text-silk-dim">재고 있는 상품 중 최저가</p>
            <p className="text-2xl font-semibold tabular-nums text-gold">{formatWon(lowest.price!)}</p>
            <p className="text-sm">
              <a href={lowest.productUrl} target="_blank" rel="noopener" className={linkClass}>
                {lowest.productName}
              </a>
              {lowest.storeName && <span className="ml-2 text-silk-dim">{lowest.storeName}</span>}
            </p>
          </div>
        ) : (
          <p className="text-silk-dim">{products ? '재고 있는 상품이 없습니다.' : ''}</p>
        )}
        <div className="flex items-center gap-3 text-sm text-silk-dim">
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
  const message = isPending ? '불러오는 중…' : error ? error.message : products?.length === 0 ? '판매 중인 상품이 없습니다.' : null

  return (
    <table className="w-full border-collapse bg-board text-sm">
      <thead className="border-b text-left text-xs text-silk-dim">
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
            <td colSpan={5} className={`p-6 ${error ? 'text-alert' : 'text-silk-dim'}`}>
              {message}
            </td>
          </tr>
        ) : (
          products?.map((p) => <ProductRow key={p.productStoreId} product={p} />)
        )}
      </tbody>
    </table>
  )
}

function ProductRow({ product }: { product: Product }) {
  const stock = stockLabel(product)
  const [open, setOpen] = useState(false)
  const panelId = `price-history-${product.productStoreId}`
  return (
    <>
      <tr className="border-b last:border-0">
        <td className="hidden whitespace-nowrap p-2 sm:table-cell">{product.storeName ?? '-'}</td>
        <td className="p-2">
          {/* 휴대폰에서는 판매처 열을 숨기고 제품명 위에 보여 준다 */}
          <span className="block text-xs text-silk-dim sm:hidden">{product.storeName ?? '-'}</span>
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
                className={`whitespace-nowrap py-1 text-xs text-silk-dim ${linkClass}`}
              >
                가격 추이 <span aria-hidden>{open ? '▴' : '▾'}</span>
              </button>
            </>
          ) : (
            <span className="text-silk-dim">가격 정보 없음</span>
          )}
        </td>
        <td className="p-2">
          <TrackButton product={product} />
        </td>
      </tr>
      {open && (
        <tr id={panelId} className="border-b bg-mask last:border-0">
          <td colSpan={5} className="p-4">
            <PriceHistoryPanel productStoreId={product.productStoreId} />
          </td>
        </tr>
      )}
    </>
  )
}

function TrackButton({ product }: { product: Product }) {
  // 로그인 여부는 누를 때만 필요해서 캐시에서 읽는다. 행마다 useMe()로 구독하면, 목록이 그려진 뒤 붙는
  // 구독 때문에 auth/me를 한 번 더 요청한다 (#106). me는 Layout이 화면을 열 때 받아 둔다
  const client = useQueryClient()
  const track = useTrackProduct()
  const [notice, setNotice] = useState<string | null>(null)
  const navigate = useNavigate()
  const { pathname } = useLocation()
  // 로그인 뒤 이 화면으로 돌아온다
  const goLogin = () => navigate('/login', { state: { from: pathname } })

  const onClick = () => {
    if (!isLoggedIn(client.getQueryData<Me>(['me']))) {
      goLogin()
      return
    }
    track.mutate(product.productStoreId, {
      onSuccess: () =>
        setNotice(`관심상품에 등록했습니다.${isTrialProduct(product.productUrl) ? ' 재고가 들어오면 한 번 알리고 자동으로 해제합니다.' : ''}`),
      onError: (e) => (e instanceof ApiError && e.status === 401 ? goLogin() : setNotice(e.message)),
    })
  }

  return (
    <div className="flex items-center gap-2">
      <button
        type="button"
        onClick={onClick}
        disabled={track.isPending}
        className={smallOutlineButtonClass}
      >
        알림 받기
      </button>
      {notice && (
        <span role="status" className="text-xs text-silk-dim">
          {notice}
          {track.isSuccess && (
            <>
              {' '}
              <Link to="/wishlist" className={`whitespace-nowrap text-silk ${linkClass}`}>
                목표가 설정
              </Link>
            </>
          )}
        </span>
      )}
    </div>
  )
}
