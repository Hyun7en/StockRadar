import { useState } from 'react'
import { Link, Navigate, useParams, useSearchParams } from 'react-router'
import { memoryChoices, useCards, type ModelCard } from '../api/cards'
import { ApiError, isServerDown } from '../api/client'
import { useTracking, type Tracking } from '../api/interests'
import {
  arrange,
  cardKind,
  formatWon,
  lastChecked,
  priceTrend,
  stockLabel,
  timeAgo,
  usePriceTrends,
  useProductModels,
  useProducts,
  type ListSort,
  type ProductItem,
} from '../api/products'
import { CardTile } from '../components/CardArt'
import { buttonClass, chipClass, inputClass, linkClass, outlineButtonClass, selectedChipClass, smallOutlineButtonClass } from '../components/form'
import Guide, { LoadError, ServerDown } from '../components/Guide'
import { ModelPrice, ModelStock, TrendLine } from '../components/ModelSummary'
import Pagination from '../components/Pagination'
import PriceHistoryPanel from '../components/PriceHistoryPanel'
import StockStrip from '../components/StockStrip'
import TrackButton from '../components/TrackButton'

const PAGE_SIZE = 10

/**
 * 모델별 상품 목록 (#249). /products는 첫 모델로 보낸다.
 * 조건, 순서, 쪽은 주소(?stock=1&memory=16&sort=price&page=2)에 둬서 상세에 갔다가 돌아와도 그대로다.
 */
export default function ProductModelPage() {
  const { slug = '' } = useParams()
  const [params, setParams] = useSearchParams()
  const { data: models, error: modelsError, refetch: refetchModels } = useProductModels()
  const { data: cards, isPending: cardsPending, refetch: refetchCards } = useCards()
  const trends = usePriceTrends()
  const { data: items, isPending: itemsPending, error, refetch, isFetching } = useProducts(slug)

  if (!slug && models?.length) return <Navigate replace to={`/products/${models[0].slug}`} />
  if (error instanceof ApiError && error.status === 404) {
    return (
      <Guide
        expression="find"
        title="아직 다루지 않는 그래픽카드예요"
        description="주소를 다시 확인하거나 다른 모델을 둘러보세요."
        action={
          <Link to="/products" className={buttonClass}>
            상품 보기
          </Link>
        }
      />
    )
  }
  if (isServerDown(error) || (!slug && isServerDown(modelsError))) return <ServerDown />

  const onlyInStock = params.get('stock') === '1'
  const sort: ListSort = params.get('sort') === 'price' ? 'price' : 'stock'
  // 용량이 둘인 모델에서만 고른다. 이 모델에 없는 용량이 주소에 있으면 무시한다
  const memories = memoryChoices(cards ?? [], slug)
  const memory = memories.find((gb) => String(gb) === params.get('memory')) ?? null
  // 용량 목록을 받기 전에 다 보여 줬다가 줄이지 않는다
  const memoryPending = params.has('memory') && cardsPending
  const isPending = itemsPending || memoryPending
  /** 조건을 바꾸면 1쪽으로 간다 */
  const query = (next: { onlyInStock?: boolean; memory?: number | null; sort?: ListSort; page?: number }) => {
    const q = new URLSearchParams()
    if (next.onlyInStock ?? onlyInStock) q.set('stock', '1')
    const nextMemory = next.memory === undefined ? memory : next.memory
    if (nextMemory) q.set('memory', String(nextMemory))
    if ((next.sort ?? sort) === 'price') q.set('sort', 'price')
    if (next.page) q.set('page', String(next.page + 1))
    return q
  }

  const shown = isPending ? undefined : items && arrange(items, onlyInStock, sort, memory)
  const totalPages = Math.max(Math.ceil((shown?.length ?? 0) / PAGE_SIZE), 1)
  const page = Math.min(Math.max((Number.parseInt(params.get('page') ?? '') || 1) - 1, 0), totalPages - 1)
  const content = shown?.slice(page * PAGE_SIZE, (page + 1) * PAGE_SIZE)
  const checkedAt = items && lastChecked(items)
  const refresh = () => Promise.all([refetch(), refetchModels(), refetchCards(), trends.refetch()])

  return (
    <section className="space-y-7">
      <div className="flex items-center justify-between gap-4">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">그래픽카드</h1>
        {/* 보고 있던 모델이 첫 칸에 온다 */}
        <Link to={`/compare?card=${slug}${memory ? `-${memory}` : ''}`} className={outlineButtonClass}>
          모델 비교하기
        </Link>
      </div>

      {modelsError ? (
        <LoadError error={modelsError} small />
      ) : (
        // 불러오기 전에도 줄 수만큼 자리를 둔다. 좁은 화면은 칸을 맞춰 폭이 달라도 줄 수가 같다 (모델 12개: 3칸씩 4줄, 4칸씩 3줄, 넓으면 2줄)
        <nav aria-label="모델" className="grid min-h-46 grid-cols-3 gap-2 max-md:*:justify-center max-md:*:px-1 max-sm:*:text-sm sm:min-h-34 sm:grid-cols-4 md:flex md:min-h-22 md:flex-wrap">
          {models?.map((m) => (
            // 모델을 바꿔도 조건과 순서는 둔다
            <Link
              key={m.slug}
              to={{ pathname: `/products/${m.slug}`, search: query({}).toString() }}
              aria-current={m.slug === slug ? 'page' : undefined}
              className={m.slug === slug ? selectedChipClass : chipClass}
            >
              {m.displayName}
            </Link>
          ))}
        </nav>
      )}

      {!modelsError && <Summary slug={slug} card={cards?.find((c) => c.slug === slug && c.memoryGb === memory)} isPending={memoryPending} />}

      <div className="flex flex-wrap items-center gap-x-5 gap-y-3 text-[15px]">
        <div className="flex w-full items-center justify-between gap-3 sm:mr-auto sm:w-auto">
          <p className="text-dim">
            {shown && `상품 ${shown.length}개`}
            {checkedAt && `, ${timeAgo(checkedAt)} 확인`}
          </p>
          <button type="button" onClick={refresh} disabled={isFetching} className={smallOutlineButtonClass}>
            새로고침
          </button>
        </div>
        <label className="flex min-h-11 cursor-pointer items-center gap-2">
          <input
            type="checkbox"
            className="size-4.5"
            checked={onlyInStock}
            onChange={(e) => setParams(query({ onlyInStock: e.target.checked }), { replace: true })}
          />
          재고 있는 것만
        </label>
        {memories.length > 0 && (
          <label className="flex items-center gap-2">
            메모리
            <select
              value={memory ?? ''}
              onChange={(e) => setParams(query({ memory: Number(e.target.value) || null }), { replace: true })}
              className={`${inputClass} bg-page`}
            >
              <option value="">전체</option>
              {memories.map((gb) => (
                <option key={gb} value={gb}>
                  {gb}GB
                </option>
              ))}
            </select>
          </label>
        )}
        <label className="flex items-center gap-2">
          순서
          <select
            value={sort}
            onChange={(e) => setParams(query({ sort: e.target.value as ListSort }), { replace: true })}
            className={`${inputClass} bg-page`}
          >
            <option value="stock">재고 먼저</option>
            <option value="price">가격 낮은 순</option>
          </select>
        </label>
      </div>

      {error ? (
        <LoadError error={error} />
      ) : isPending ? (
        !modelsError && <Placeholders />
      ) : content?.length ? (
        <ProductList items={content} />
      ) : (
        <p className="py-10 break-keep text-dim">
          {!items?.length
            ? '판매 중인 상품이 없습니다.'
            : onlyInStock
              ? '지금은 모두 품절입니다. "재고 있는 것만"을 끄고 알림을 받아 보세요.'
              : `${memory}GB 상품이 없습니다.`}
        </p>
      )}

      <Pagination
        page={{ content: content ?? [], number: page, size: PAGE_SIZE, totalElements: shown?.length ?? 0, totalPages, first: page === 0, last: page === totalPages - 1 }}
        onChange={(p) => {
          setParams(query({ page: p }))
          window.scrollTo(0, 0) // 번호가 목록 아래에 있어서, 그대로 두면 새 쪽의 끝이 보인다
        }}
      />
    </section>
  )
}

/**
 * 재고 수, 지금 최저가, 30일 시세. 홈과 같은 API 값이라 숫자가 늘 같고, 체험 상품은 빠진다. 불러오는 동안에도 같은 자리를 둔다.
 * 용량을 고르면(card) 모두 그 용량의 값이다 (#288)
 */
function Summary({ slug, card, isPending }: { slug: string; card?: ModelCard; isPending: boolean }) {
  const { data: models } = useProductModels()
  const { data: trends, isError } = usePriceTrends()
  const whole = models?.find((m) => m.slug === slug)
  const model = isPending ? undefined : (card ?? whole)
  const trend = priceTrend(trends, slug, card?.memoryGb)
  const known = trend?.lowestPrice && trend.highestPrice
  return (
    <section
      aria-label="모델 요약"
      className="grid items-center gap-x-12 gap-y-5 rounded-xl bg-panel p-6 md:grid-cols-[minmax(0,2fr)_minmax(0,3fr)]"
    >
      <div className="min-h-25">
        {model && (
          <>
            <p className="space-x-2.5 font-semibold">
              <span>{card?.name ?? whole?.displayName}</span> <ModelStock model={model} />
            </p>
            <p className="text-[34px] leading-tight font-semibold tracking-tight tabular-nums">
              <ModelPrice model={model} />
            </p>
            <p className="mt-1 text-sm tabular-nums text-dim">
              {known
                ? `최근 30일 ${formatWon(trend.lowestPrice!)} ~ ${formatWon(trend.highestPrice!)}`
                : isError
                  ? '시세를 불러오지 못했습니다.'
                  : trend && '최근 30일 동안 재고가 없었습니다.'}
            </p>
          </>
        )}
      </div>
      <div className="h-20">{model && known && <TrendLine trend={trend} soldOut={model.inStockCount === 0} className="h-full" />}</div>
    </section>
  )
}

const listClass = 'divide-y border-y'

function Placeholders() {
  return (
    <ul className={listClass}>
      {Array.from({ length: 6 }, (_, i) => (
        <li key={i} className="h-60 md:h-28">
          {i === 0 && <span className="sr-only">불러오는 중…</span>}
        </li>
      ))}
    </ul>
  )
}

function ProductList({ items }: { items: ProductItem[] }) {
  const tracking = useTracking()
  return (
    <ul aria-label="상품" className={listClass}>
      {items.map((item) => (
        <ProductRow key={item.product.productStoreId} item={item} tracking={tracking} />
      ))}
    </ul>
  )
}

function ProductRow({ item: { product, dailyStock, lowestIn90Days }, tracking }: { item: ProductItem; tracking: Tracking }) {
  const stock = stockLabel(product)
  const [open, setOpen] = useState(false)
  const panelId = `price-history-${product.productStoreId}`
  return (
    <li className="py-4">
      {/* 휴대폰에서는 그림과 이름, 재고와 가격, 버튼을 세 줄로 쌓는다 */}
      <div className="grid grid-cols-[124px_minmax(0,1fr)] items-center gap-x-4 gap-y-3 md:grid-cols-[116px_minmax(0,1fr)_124px_124px_136px] md:gap-x-6">
        <div className="rounded-lg bg-panel px-1.5 py-2">
          <CardTile kind={cardKind(product.productName)} />
        </div>
        <div>
          <Link to={`/product-stores/${product.productStoreId}`} className="text-[17px] font-semibold break-keep underline-offset-4 hover:underline">
            {product.productName ?? '제품명 없음'}
          </Link>
          <p className="space-x-2 text-sm text-dim">
            <span>{product.storeName}</span> {product.memoryGb && <span>{product.memoryGb}GB</span>}
          </p>
        </div>
        <div className="space-y-1.5">
          <StockStrip days={dailyStock} now={stock.text} />
          <p className={`text-sm font-semibold ${stock.className}`}>{stock.text}</p>
        </div>
        <div>
          {product.price ? (
            <>
              <p className="text-lg font-semibold tabular-nums">{formatWon(product.price)}</p>
              {lowestIn90Days && <p className="text-sm font-semibold text-accent">90일 최저가</p>}
              <button
                type="button"
                aria-expanded={open}
                aria-controls={panelId}
                onClick={() => setOpen(!open)}
                className={`py-1 text-sm whitespace-nowrap text-dim ${linkClass}`}
              >
                가격 추이 <span aria-hidden>{open ? '▴' : '▾'}</span>
              </button>
            </>
          ) : (
            <p className="text-sm text-dim">가격 정보 없음</p>
          )}
        </div>
        <TrackButton product={product} tracking={tracking} className={`${outlineButtonClass} w-34`} />
      </div>
      {open && (
        <div id={panelId} className="mt-4 rounded-xl bg-panel p-5">
          <PriceHistoryPanel productStoreId={product.productStoreId} />
        </div>
      )}
    </li>
  )
}
