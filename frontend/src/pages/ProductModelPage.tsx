import { useEffect, useRef, useState } from 'react'
import { Link, Navigate, useLocation, useNavigationType, useParams, useSearchParams } from 'react-router'
import { memoryChoices, useCards } from '../api/cards'
import { ApiError, isServerDown } from '../api/client'
import { useTracking, type Tracking } from '../api/interests'
import {
  arrange,
  cardKind,
  formatWon,
  isInStock,
  lastChecked,
  priceDrop,
  priceTrend,
  stockLabel,
  timeAgo,
  trendArea,
  trendLow,
  trendPath,
  usePriceTrends,
  useProductModels,
  useProducts,
  type ListSort,
  type ProductItem,
  type ProductModel,
} from '../api/products'
import { CardTile } from '../components/CardArt'
import FollowBar from '../components/FollowBar'
import { buttonClass, inputClass, outlineButtonClass, smallOutlineButtonClass } from '../components/form'
import Guide, { LoadError, ServerDown } from '../components/Guide'
import { ModelCells, ModelMenuButton } from '../components/ModelCells'
import { ModelPrice, ModelStock } from '../components/ModelSummary'
import StockStrip from '../components/StockStrip'
import TrackButton from '../components/TrackButton'

const STEP = 12

/**
 * 모델별 상품 목록 (#249, #354). /products는 첫 모델로 보낸다.
 * 조건, 순서, 몇 개까지 펼쳤는지는 주소(?stock=1&memory=16&sort=recent&show=24)에 둬서 상세에 갔다가 돌아와도 그대로다.
 */
export default function ProductModelPage() {
  const { slug = '' } = useParams()
  const [params, setParams] = useSearchParams()
  const { key, state } = useLocation()
  const { data: models, error: modelsError, refetch: refetchModels } = useProductModels()
  const { data: cards, isPending: cardsPending, refetch: refetchCards } = useCards()
  const trends = usePriceTrends()
  const { data: items, isPending: itemsPending, error, refetch, isFetching } = useProducts(slug)
  const list = useRef<HTMLDivElement>(null)

  // 따라오는 줄에서 모델을 바꾸면 새 목록의 첫 카드가 줄 바로 아래에 온다
  const toList = useNavigationType() !== 'POP' && state?.toList
  useEffect(() => {
    if (toList) list.current?.scrollIntoView()
  }, [key, toList])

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
  // 예전 주소의 sort=price, sort=stock, page는 무시하고 기본(가격 낮은 순)으로 연다
  const sort = SORTS.find((s) => s.value === params.get('sort'))?.value ?? 'price'
  // 용량이 둘인 모델에서만 고른다. 이 모델에 없는 용량이 주소에 있으면 무시한다
  const memories = memoryChoices(cards ?? [], slug)
  const memory = memories.find((gb) => String(gb) === params.get('memory')) ?? null
  // 용량 목록을 받기 전에 다 보여 줬다가 줄이지 않는다
  const memoryPending = params.has('memory') && cardsPending
  const isPending = itemsPending || memoryPending
  /** 조건이나 모델을 바꾸면 처음 12개로 돌아간다 */
  const query = (next: { onlyInStock?: boolean; memory?: number | null; sort?: ListSort; show?: number }) => {
    const q = new URLSearchParams()
    if (next.onlyInStock ?? onlyInStock) q.set('stock', '1')
    const nextMemory = next.memory === undefined ? memory : next.memory
    if (nextMemory) q.set('memory', String(nextMemory))
    const nextSort = next.sort ?? sort
    if (nextSort !== 'price') q.set('sort', nextSort)
    if (next.show) q.set('show', String(next.show))
    return q
  }
  const change = (next: Parameters<typeof query>[0]) => setParams(query(next), { replace: true })

  const shown = isPending ? undefined : items && arrange(items, onlyInStock, sort, memory)
  const show = Math.max(Number.parseInt(params.get('show') ?? '') || 0, STEP)
  const checkedAt = items && lastChecked(items)
  const refresh = () => Promise.all([refetch(), refetchModels(), refetchCards(), trends.refetch()])

  const model = models?.find((m) => m.slug === slug)
  const card = cards?.find((c) => c.slug === slug && c.memoryGb === memory)
  const search = query({}).toString()
  const stockFilter = (
    <label className="flex min-h-11 cursor-pointer items-center gap-2 text-[15px] whitespace-nowrap">
      <input type="checkbox" className="size-4.5" checked={onlyInStock} onChange={(e) => change({ onlyInStock: e.target.checked })} />
      재고 있는 것만
    </label>
  )
  const sortSelect = (
    <select aria-label="순서" value={sort} onChange={(e) => change({ sort: e.target.value as ListSort })} className={`${inputClass} text-[15px]`}>
      {SORTS.map((s) => (
        <option key={s.value} value={s.value}>
          {s.label}
        </option>
      ))}
    </select>
  )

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
        <>
          <ModelPicker name={model?.displayName} models={models} slug={slug} search={search} />
          <div>
            <Summary name={card?.name ?? model?.displayName} model={memoryPending ? undefined : (card ?? model)} slug={slug} memoryGb={card?.memoryGb} />
            {model && !memoryPending && (
              <FollowBar name={card?.name ?? model.displayName} model={card ?? model} models={models!} slug={slug} search={search}>
                {stockFilter}
                {sortSelect}
              </FollowBar>
            )}
          </div>
        </>
      )}

      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-[15px]">
        <div className="flex w-full items-center justify-between gap-4 md:mr-auto md:w-auto">
          <p className="text-dim">
            {shown && `상품 ${shown.length}개`}
            {checkedAt && `, ${timeAgo(checkedAt)} 확인`}
          </p>
          <button type="button" onClick={refresh} disabled={isFetching} className={smallOutlineButtonClass}>
            새로고침
          </button>
        </div>
        {stockFilter}
        {memories.length > 0 && (
          <label className="flex items-center gap-2">
            메모리
            <select value={memory ?? ''} onChange={(e) => change({ memory: Number(e.target.value) || null })} className={inputClass}>
              <option value="">전체</option>
              {memories.map((gb) => (
                <option key={gb} value={gb}>
                  {gb}GB
                </option>
              ))}
            </select>
          </label>
        )}
        <div className="max-md:ml-auto">{sortSelect}</div>
      </div>

      <div ref={list}>
        {error ? (
          <LoadError error={error} />
        ) : !shown ? (
          !modelsError && <Placeholders />
        ) : shown.length ? (
          <ProductList cards={shown} show={show} sort={sort} onMore={() => change({ show: show + STEP })} />
        ) : (
          <p className="py-10 break-keep text-dim">
            {!items?.length
              ? '판매 중인 상품이 없습니다.'
              : onlyInStock
                ? '지금은 모두 품절입니다. "재고 있는 것만"을 끄고 알림을 받아 보세요.'
                : `${memory}GB 상품이 없습니다.`}
          </p>
        )}
      </div>
    </section>
  )
}

const SORTS: { value: ListSort; label: string }[] = [
  { value: 'price', label: '가격 낮은 순' },
  { value: 'recent', label: '최근 들어온 순' },
  { value: 'drop', label: '가격 많이 내린 순' },
]

/** 모델 12개. 휴대폰에서는 버튼 하나이고 누르면 그 자리에 펼친다 */
function ModelPicker({ name, models, slug, search }: { name?: string; models?: ProductModel[]; slug: string; search: string }) {
  const [open, setOpen] = useState(false)
  const box = useRef<HTMLDivElement>(null)
  return (
    <div ref={box}>
      <ModelMenuButton
        name={name}
        open={open}
        onClick={() => setOpen(!open)}
        className="min-h-11.5 w-full justify-between rounded-lg border border-mute px-3.5 md:hidden"
      />
      <nav aria-label="모델" className={`max-md:mt-2 md:min-h-55.5 lg:min-h-36.5 ${open ? '' : 'max-md:hidden'}`}>
        <ModelCells
          models={models}
          slug={slug}
          search={search}
          onPick={() => {
            setOpen(false)
            box.current!.querySelector('button')!.focus()
          }}
        />
      </nav>
    </div>
  )
}

/**
 * 재고 수, 지금 최저가, 30일 시세. 홈과 같은 API 값이라 숫자가 늘 같고, 체험 상품은 빠진다. 불러오는 동안에도 같은 자리를 둔다.
 * 용량을 고르면(memoryGb) 모두 그 용량의 값이다 (#288)
 */
function Summary({ name, model, slug, memoryGb }: { name?: string; model?: Pick<ProductModel, 'inStockCount' | 'lowestPrice'>; slug: string; memoryGb?: number }) {
  const { data: trends, isError } = usePriceTrends()
  const trend = model && priceTrend(trends, slug, memoryGb)
  const { lowestPrice: low, highestPrice: high } = trend ?? {}
  const now = model?.inStockCount ? model.lowestPrice : null
  return (
    <section aria-label="모델 요약" className="flex flex-col gap-x-8 gap-y-5 rounded-xl bg-panel p-5 md:flex-row md:items-center md:p-6">
      <div className="min-h-27 shrink-0 space-y-1 md:w-60">
        {model && (
          <>
            <p className="flex items-center gap-2.5 text-[15px] font-semibold whitespace-nowrap">
              <span className="text-lg">{name}</span> <ModelStock model={model} />
            </p>
            <p className="text-[32px] leading-tight font-semibold tracking-[-0.02em] tabular-nums">
              <ModelPrice model={model} />
            </p>
            <p className="text-[15px] break-keep">
              {isError
                ? '시세를 불러오지 못했습니다.'
                : trend && !low
                  ? '최근 30일 동안 재고가 없었습니다.'
                  : now && low && (now > low ? `30일 중 가장 쌀 때보다 ${formatWon(now - low)} 비쌉니다.` : '최근 30일 중 가장 쌉니다.')}
            </p>
          </>
        )}
      </div>
      <div className="min-h-38.5 min-w-0 flex-1 text-sm text-dim">
        {trend && low && high && (
          <div className="space-y-2">
            <p className="flex flex-wrap justify-between gap-x-3">
              <span>최근 30일 최저가</span>{' '}
              <span className="tabular-nums">
                {formatWon(low)} ~ {formatWon(high)}
              </span>
            </p>
            <TrendChart days={trend.dailyLowestPrices} soldOut={!model?.inStockCount} />
            <p className="flex justify-between gap-3">
              <span>30일 전</span> <span>점선은 가장 쌌던 값</span> <span>오늘</span>
            </p>
          </div>
        )}
      </div>
    </section>
  )
}

/** 30일 최저가 그림. 값은 위아래에 글자로 있으므로 장식이다 */
function TrendChart({ days, soldOut }: { days: (number | null)[]; soldOut: boolean }) {
  const line = trendPath(days)
  const low = trendLow(days)
  return (
    <svg viewBox="0 0 300 66" preserveAspectRatio="none" aria-hidden="true" className={`block h-24 w-full ${soldOut ? 'text-dim' : 'text-accent'}`}>
      <path d={trendArea(line)} className="fill-current opacity-10" />
      <path d={`M0 ${low}H300`} className="fill-none stroke-mute" strokeDasharray="4 4" vectorEffect="non-scaling-stroke" />
      <path d={line} className="fill-none stroke-current" strokeWidth="2" vectorEffect="non-scaling-stroke" />
    </svg>
  )
}

const gridClass = 'grid gap-4 md:grid-cols-2 lg:grid-cols-3'

function Placeholders() {
  return (
    <ul className={gridClass}>
      {Array.from({ length: 6 }, (_, i) => (
        <li key={i} className="h-75 rounded-xl border md:h-118">
          {i === 0 && <span className="sr-only">불러오는 중…</span>}
        </li>
      ))}
    </ul>
  )
}

function ProductList({ cards, show, sort, onMore }: { cards: ProductItem[][]; show: number; sort: ListSort; onMore: () => void }) {
  const tracking = useTracking()
  const list = useRef<HTMLUListElement>(null)
  // 더 보기를 누르면 새로 나온 첫 카드로 초점을 옮긴다
  const firstNew = useRef<number | null>(null)
  useEffect(() => {
    if (firstNew.current === null) return
    list.current!.children[firstNew.current]?.querySelector('a')!.focus()
    firstNew.current = null
  }, [show])

  return (
    <>
      <ul ref={list} aria-label="상품" className={gridClass}>
        {cards.slice(0, show).map((sellers) => (
          <ProductCard key={sellers[0].product.productId} sellers={sellers} sort={sort} tracking={tracking} />
        ))}
      </ul>
      <div className="mt-7 flex flex-col items-center gap-2 text-sm text-dim">
        {cards.length > show && (
          <button
            type="button"
            onClick={() => {
              firstNew.current = show
              onMore()
            }}
            className={`${outlineButtonClass} text-ink max-md:w-full md:min-w-60`}
          >
            더 보기
          </button>
        )}
        <p>{cards.length > show ? `${cards.length}개 중 ${show}개를 봤습니다.` : `상품 ${cards.length}개를 모두 봤습니다.`}</p>
      </div>
      <p className="mt-7 text-sm break-keep text-dim">작은 막대는 최근 14일 재고입니다. 오른쪽 끝이 오늘이고, 재고가 있던 시간만큼 찹니다.</p>
    </>
  )
}

/** 같은 카드를 파는 판매처를 한 칸에 모은다. 이름은 첫 판매처(재고 있는 곳 중 가장 싼 곳)의 상세로 간다 */
function ProductCard({ sellers, sort, tracking }: { sellers: ProductItem[]; sort: ListSort; tracking: Tracking }) {
  const { product } = sellers[0]
  return (
    <li className="overflow-hidden rounded-xl border">
      {/* 휴대폰에서는 그림을 이름 옆에 작게 둔다 */}
      <div className="flex items-center gap-3.5 p-4 pb-3.5 md:block md:p-0">
        <div className="w-28 shrink-0 rounded-lg bg-panel p-2 md:w-auto md:rounded-none md:p-5">
          <div className="mx-auto max-w-57.5">
            <CardTile kind={cardKind(product.productName)} />
          </div>
        </div>
        <div className="min-w-0 space-y-0.5 md:px-5 md:pt-4.5 md:pb-3.5">
          <h2 className="text-lg font-semibold break-keep">
            <Link to={`/product-stores/${product.productStoreId}`} className="underline-offset-4 hover:underline">
              {product.productName ?? '제품명 없음'}
            </Link>
          </h2>
          <p className="text-sm text-dim">
            {product.memoryGb && `${product.memoryGb}GB, `}판매처 {sellers.length}곳
          </p>
        </div>
      </div>
      <ul className="px-4 pb-0.5 md:px-5 md:pb-1.5">
        {sellers.map((item) => (
          <Seller key={item.product.productStoreId} item={item} sort={sort} tracking={tracking} />
        ))}
      </ul>
    </li>
  )
}

function Seller({ item, sort, tracking }: { item: ProductItem; sort: ListSort; tracking: Tracking }) {
  const { product, dailyStock, lowestIn90Days, restockedAt } = item
  const stock = stockLabel(product)
  const drop = priceDrop(item)
  // 고른 순서의 까닭을 함께 보여 준다. 없으면 순서가 틀려 보인다
  const reason =
    sort === 'recent' && restockedAt
      ? `${timeAgo(restockedAt)} 들어옴`
      : sort === 'drop' && drop && drop > 0
        ? `30일 전보다 ${formatWon(drop)} 내림`
        : null
  return (
    // 320px 화면에서만 버튼이 아래로 내려간다
    <li className="flex flex-wrap items-center gap-2.5 border-t py-3.5">
      <div className="min-w-0 flex-1 basis-31 space-y-1 text-sm">
        <Link to={`/product-stores/${product.productStoreId}`} className="text-dim underline-offset-4 hover:underline">
          {product.storeName ?? '판매처 모름'}
        </Link>
        <p className="flex flex-wrap items-baseline gap-x-2 font-semibold whitespace-nowrap">
          {product.price ? <span className="text-lg tabular-nums">{formatWon(product.price)}</span> : isInStock(product) && '가격 정보 없음'}{' '}
          <span className={stock.className}>{stock.text}</span>
        </p>
        {lowestIn90Days && <p className="font-semibold text-accent">90일 최저가</p>}
        {reason && <p>{reason}</p>}
        <StockStrip days={dailyStock} now={stock.text} />
      </div>
      <TrackButton product={product} tracking={tracking} seller={product.storeName} className={`${outlineButtonClass} w-32.5 shrink-0`} />
    </li>
  )
}
