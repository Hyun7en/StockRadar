import { useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, NavLink, useLocation, useNavigate, useParams } from 'react-router'
import { isLoggedIn, type Me } from '../api/auth'
import { ApiError } from '../api/client'
import {
  formatWon,
  lastChecked,
  lowestInStock,
  modelImage,
  stockLabel,
  useProductModels,
  useProducts,
  useTrackProduct,
  type Product,
} from '../api/products'
import PriceHistoryPanel from '../components/PriceHistoryPanel'
import { isTrialProduct } from '../demo'

export default function ProductModelPage() {
  const { slug = '' } = useParams()
  const { data: models } = useProductModels()
  const { data: products, isPending, error, refetch, isFetching } = useProducts(slug)
  const model = models?.find((m) => m.slug === slug)

  if (error instanceof ApiError && error.status === 404) {
    return (
      <section className="space-y-4 text-center">
        <p>추적하지 않는 모델입니다.</p>
        <Link to="/products" className="text-blue-600 hover:underline">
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
              `rounded-full border px-3 py-1 text-sm ${isActive ? 'border-blue-600 bg-blue-600 text-white' : 'bg-white hover:border-blue-500'}`
            }
          >
            {m.displayName}
          </NavLink>
        ))}
      </nav>

      <header className="flex gap-6">
        <img src={modelImage(slug)} alt="" className="h-32 w-48 rounded bg-white object-contain" />
        <div className="space-y-1">
          <h1 className="text-2xl font-bold">NVIDIA {model?.displayName ?? slug}</h1>
          <p className="text-gray-600">재입고 알림을 받으려면 상품의 알림 받기를 눌러 관심상품으로 등록하세요.</p>
          <p className="text-sm text-gray-500">현재 {products?.length ?? 0}개 상품 추적 중</p>
        </div>
      </header>

      <div className="flex flex-col gap-3 rounded border bg-white p-4 sm:flex-row sm:items-end sm:justify-between">
        {lowest ? (
          <div>
            <p className="text-sm text-gray-500">재고 있는 상품 중 최저가</p>
            <p className="text-xl font-bold">
              {formatWon(lowest.price!)}{' '}
              <a href={lowest.productUrl} target="_blank" rel="noopener" className="text-sm font-normal text-blue-600 hover:underline">
                ({lowest.storeName ? `${lowest.storeName} · ` : ''}
                {lowest.productName})
              </a>
            </p>
          </div>
        ) : (
          <p className="text-gray-500">{products ? '재고 있는 상품이 없습니다.' : ''}</p>
        )}
        <button type="button" onClick={() => refetch()} disabled={isFetching} className="self-start whitespace-nowrap text-sm text-gray-600 hover:text-blue-600 sm:self-auto">
          {isFetching ? '불러오는 중…' : `${checkedAt ? `${checkedAt} 재고 확인 · ` : ''}새로고침`}
        </button>
      </div>

      <ProductTable products={products} isPending={isPending} error={error} />
    </section>
  )
}

function ProductTable({ products, isPending, error }: { products?: Product[]; isPending: boolean; error: Error | null }) {
  const message = isPending ? '불러오는 중…' : error ? error.message : products?.length === 0 ? '판매 중인 상품이 없습니다.' : null

  return (
    <table className="w-full border-collapse bg-white text-sm">
      <thead className="border-b bg-gray-100 text-left">
        <tr>
          <th className="hidden whitespace-nowrap p-2 sm:table-cell">판매처</th>
          <th className="p-2">제품명</th>
          <th className="whitespace-nowrap p-2">재고</th>
          <th className="p-2">가격</th>
          <th className="p-2">알림</th>
        </tr>
      </thead>
      <tbody>
        {message ? (
          <tr>
            <td colSpan={5} className={`p-6 text-center ${error ? 'text-red-600' : 'text-gray-500'}`}>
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
          <span className="block text-xs text-gray-500 sm:hidden">{product.storeName ?? '-'}</span>
          <a href={product.productUrl} target="_blank" rel="noopener" className="hover:text-blue-600 hover:underline">
            {product.productName ?? '제품명 없음'}
          </a>
        </td>
        <td className={`whitespace-nowrap p-2 font-semibold ${stock.className}`}>{stock.text}</td>
        <td className="p-2">
          {product.price ? (
            <>
              <span className="block">{formatWon(product.price)}</span>
              <button
                type="button"
                aria-expanded={open}
                aria-controls={panelId}
                onClick={() => setOpen(!open)}
                className="whitespace-nowrap py-1 text-xs text-blue-600 hover:underline"
              >
                가격 추이 <span aria-hidden>{open ? '▴' : '▾'}</span>
              </button>
            </>
          ) : (
            <span className="text-gray-400">가격 정보 없음</span>
          )}
        </td>
        <td className="p-2">
          <TrackButton product={product} />
        </td>
      </tr>
      {open && (
        <tr id={panelId} className="border-b bg-gray-50 last:border-0">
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
        className="whitespace-nowrap rounded bg-blue-600 px-3 py-1 text-white hover:bg-blue-700 disabled:opacity-50"
      >
        알림 받기
      </button>
      {notice && (
        <span role="status" className="text-xs text-gray-600">
          {notice}
          {track.isSuccess && (
            <>
              {' '}
              <Link to="/wishlist" className="whitespace-nowrap text-blue-600 hover:underline">
                목표가 설정
              </Link>
            </>
          )}
        </span>
      )}
    </div>
  )
}
