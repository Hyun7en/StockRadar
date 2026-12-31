import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { useBoards, usePopularBoards } from '../api/boards'
import { isServerDown } from '../api/client'
import { useTracking, type Tracking } from '../api/interests'
import {
  cardKind,
  formatWon,
  isInStock,
  stockDaysLabel,
  stockLabel,
  timeAgo,
  priceTrend,
  usePriceTrends,
  useProductModels,
  useRestocks,
  type PriceTrend,
  type ProductModel,
  type ProductItem,
} from '../api/products'
import { NEWS_CATEGORY_NAMES, useLatestNews, type News } from '../api/news'
import { CompactPostRow, PostRow, PostRowPlaceholders } from '../components/board'
import { CardTile, HeroCard } from '../components/CardArt'
import { buttonClass, outlineButtonClass } from '../components/form'
import { LoadError, ServerDown } from '../components/Guide'
import { NewsLink, NewsTime } from '../components/news'
import { ModelPrice, ModelStock, TrendLine } from '../components/ModelSummary'
import StockStrip from '../components/StockStrip'
import TrackButton from '../components/TrackButton'

const MODELS_PER_PAGE = 4
const RESTOCKS = 6
const POSTS = 5
/** 인기글이 이보다 적으면 칸이 비어 보여 새 글을 보여 준다 (#257) */
const MIN_POPULAR = 3

/** 홈 (#247): 배너, 모델별 시세, 최근 다시 들어온 상품, 지금 살 수 있는 상품, AI용 추천 입구, 테크 뉴스, 커뮤니티 인기글이나 새 글. 칸마다 따로 불러와 하나가 실패해도 나머지는 보이고, 서버가 꺼졌으면 안내를 한 번만 보여 준다 (#326) */
export default function HomePage() {
  const tracking = useTracking()
  const { error: modelsError } = useProductModels()
  const { error: restocksError } = useRestocks()
  if (isServerDown(modelsError) && isServerDown(restocksError)) {
    return (
      <div className="px-6">
        <ServerDown />
      </div>
    )
  }
  return (
    <>
      <Hero tracking={tracking} />
      <div className="mx-auto max-w-280 space-y-15 px-6 pt-13 pb-16">
        <div className="grid gap-12 lg:grid-cols-[minmax(0,1fr)_300px]">
          <Models />
          <Restocks />
        </div>
        <Available tracking={tracking} />
        <AiBand />
        <NewsAndPosts />
      </div>
    </>
  )
}

/** 가장 최근에 다시 들어왔고 지금도 재고가 있는 상품. 없으면 지금 살 수 있는 상품의 첫 번째 */
function Hero({ tracking }: { tracking: Tracking }) {
  const { data, isPending } = useRestocks()
  const item = data && (data.restocks.find((r) => isInStock(r.product)) ?? data.available[0])
  return (
    <section className="bg-panel">
      <div className="mx-auto grid max-w-280 items-center gap-x-12 gap-y-8 px-6 py-12 md:grid-cols-[minmax(0,5fr)_minmax(0,6fr)]">
        <div className="space-y-6.5">
          <h1 className="text-[clamp(32px,4.5vw+14px,44px)] leading-[1.22] font-semibold tracking-[-0.03em] break-keep">
            기다리던 그래픽카드,
            <br />
            들어오면 알려 드려요
          </h1>
          {item ? (
            <HeroProduct item={item} tracking={tracking} />
          ) : (
            // 불러오는 동안에는 상품 설명 자리를 비워 두고, 보여 줄 상품이 없으면 버튼만 둔다
            <>
              {isPending && <div className="h-21" />}
              <Link to="/products" className={buttonClass}>
                상품 보기
              </Link>
            </>
          )}
        </div>
        <div className="space-y-2.5 text-center text-[13px] text-dim">
          <HeroCard days={item?.dailyStock} label={item && stockDaysLabel(item.dailyStock, stockLabel(item.product).text)} />
          {/* 자리는 늘 잡아 둔다 */}
          <p className={`break-keep ${item ? '' : 'invisible'}`}>단자 하나가 하루입니다. 최근 14일 동안 재고가 있던 만큼 찹니다.</p>
        </div>
      </div>
    </section>
  )
}

function HeroProduct({ item: { product, restockedAt }, tracking }: { item: ProductItem; tracking: Tracking }) {
  const stock = stockLabel(product)
  const ago = restockedAt && timeAgo(restockedAt)
  return (
    <>
      <div className="space-y-0.5">
        <p className="text-[15px] text-dim">{ago ? `${ago === '방금' ? ago : `${ago}에`} 다시 들어왔어요` : '지금 살 수 있어요'}</p>
        <p className="text-xl font-semibold break-keep">
          <Link to={`/product-stores/${product.productStoreId}`} className="underline-offset-4 hover:underline">
            {product.productName ?? '제품명 없음'}
          </Link>
        </p>
        <p className="flex flex-wrap gap-x-3">
          <span className={`font-semibold ${stock.className}`}>{stock.text}</span>
          {product.price && <span className="tabular-nums">{formatWon(product.price)}</span>}
          <span className="text-dim">{product.storeName}</span>
        </p>
      </div>
      <div className="flex flex-wrap gap-3">
        <a href={product.productUrl} target="_blank" rel="noopener" className={buttonClass}>
          판매처에서 보기
        </a>
        <TrackButton product={product} tracking={tracking} className={outlineButtonClass} />
      </div>
    </>
  )
}

const heading = 'text-[22px] font-semibold tracking-tight'

function SectionTitle({ title, to }: { title: string; to?: string }) {
  return (
    <div className="mb-3 flex items-center justify-between">
      <h2 className={heading}>{title}</h2>
      {to && (
        <Link to={to} aria-label={`${title} 모두 보기`} className="inline-flex min-h-11 items-center text-[15px] text-dim hover:text-ink">
          모두 보기
        </Link>
      )}
    </div>
  )
}

/** 불러오는 동안 같은 크기의 빈자리를 둬서, 불러온 뒤 아래가 밀리지 않게 한다 */
function Placeholders({ count, className }: { count: number; className: string }) {
  return Array.from({ length: count }, (_, i) => (
    <li key={i} className={className}>
      {i === 0 && <span className="sr-only">불러오는 중…</span>}
    </li>
  ))
}

function Models() {
  const { data: models, error } = useProductModels()
  const trends = usePriceTrends()
  const [page, setPage] = useState(0)
  const pages = Math.ceil((models?.length ?? 0) / MODELS_PER_PAGE)
  return (
    <section aria-labelledby="home-models">
      <div className="mb-3.5 flex min-h-11 items-center gap-2">
        <h2 id="home-models" className={`mr-auto ${heading}`}>
          모델별 시세
        </h2>
        {pages > 1 && (
          <>
            <span aria-live="polite" className="mr-1.5 text-sm tabular-nums text-dim">
              {page + 1} / {pages}
            </span>
            <PageButton label="이전 모델" path="M11 3L5 9L11 15" disabled={page === 0} onClick={() => setPage(page - 1)} />
            <PageButton label="다음 모델" path="M7 3L13 9L7 15" disabled={page === pages - 1} onClick={() => setPage(page + 1)} />
          </>
        )}
      </div>
      {error ? (
        <LoadError error={error} small />
      ) : (
        <ul className="grid gap-4 sm:grid-cols-2">
          {models ? (
            models.slice(page * MODELS_PER_PAGE, (page + 1) * MODELS_PER_PAGE).map((model) => (
              <li key={model.slug}>
                <ModelCard model={model} trend={priceTrend(trends.data, model.slug)} failed={trends.isError} />
              </li>
            ))
          ) : (
            <Placeholders count={MODELS_PER_PAGE} className="h-54 rounded-xl bg-panel" />
          )}
        </ul>
      )}
    </section>
  )
}

function PageButton({ label, path, ...button }: { label: string; path: string; disabled: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      aria-label={label}
      {...button}
      className="grid size-11 place-items-center rounded-lg border border-mute hover:border-ink disabled:opacity-40 disabled:hover:border-mute"
    >
      <svg viewBox="0 0 18 18" aria-hidden="true" className="size-4.5 fill-none stroke-current" strokeWidth="2">
        <path d={path} />
      </svg>
    </button>
  )
}

function ModelCard({ model, trend, failed }: { model: ProductModel; trend?: PriceTrend; failed: boolean }) {
  const soldOut = model.inStockCount === 0
  return (
    <Link to={`/products/${model.slug}`} className="block h-54 rounded-xl bg-panel p-5 hover:outline hover:outline-mute">
      <span className="flex items-baseline justify-between">
        <span className="font-semibold">{model.displayName}</span>
        <span className="text-sm font-semibold">
          <ModelStock model={model} />
        </span>
      </span>
      <span className="mt-1 block text-[26px] leading-10 font-semibold tracking-tight tabular-nums">
        <ModelPrice model={model} />
      </span>
      {trend?.lowestPrice && trend.highestPrice ? (
        <>
          <TrendLine trend={trend} soldOut={soldOut} className="mt-2.5 mb-2 h-16.5" />
          <span className="flex justify-between text-[13px] tabular-nums text-dim">
            <span>30일 최저 {formatWon(trend.lowestPrice)}</span> <span>최고 {formatWon(trend.highestPrice)}</span>
          </span>
        </>
      ) : (
        <span className="mt-2.5 block text-[13px] text-dim">
          {failed ? '시세를 불러오지 못했습니다.' : trend && '최근 30일 동안 재고가 없었습니다.'}
        </span>
      )}
    </Link>
  )
}

function Restocks() {
  const { data, error } = useRestocks()
  return (
    <section>
      <h2 className={`mb-3.5 leading-11 ${heading}`}>최근 다시 들어온 상품</h2>
      {error ? (
        <LoadError error={error} small />
      ) : data?.restocks.length === 0 ? (
        <Empty>최근 14일 동안 다시 들어온 상품이 없습니다.</Empty>
      ) : (
        <ul className="divide-y border-t">
          {data ? (
            data.restocks.slice(0, RESTOCKS).map((item) => <RestockRow key={item.product.productStoreId} item={item} />)
          ) : (
            <Placeholders count={RESTOCKS} className="h-[75px]" />
          )}
        </ul>
      )}
    </section>
  )
}

function RestockRow({ item: { product, restockedAt, dailyStock } }: { item: ProductItem }) {
  const stock = stockLabel(product)
  // 들어왔다가 다시 빠진 상품
  const text = stock.text === '품절' ? '다시 품절' : stock.text
  return (
    <li className="space-y-2 py-3">
      <div className="flex items-baseline justify-between gap-3">
        <Link
          to={`/product-stores/${product.productStoreId}`}
          className="line-clamp-2 min-w-0 text-[15px] font-semibold break-keep underline-offset-4 hover:underline"
        >
          {product.productName ?? '제품명 없음'}
        </Link>
        {restockedAt && (
          <time dateTime={restockedAt} className="shrink-0 text-[13px] tabular-nums text-dim">
            {timeAgo(restockedAt)}
          </time>
        )}
      </div>
      <div className="flex items-center justify-between">
        <StockStrip days={dailyStock} now={text} />
        <span className={`text-[13px] font-semibold ${stock.className}`}>{text}</span>
      </div>
    </li>
  )
}

function Available({ tracking }: { tracking: Tracking }) {
  const { data, error } = useRestocks()
  return (
    <section>
      <SectionTitle title="지금 살 수 있는 상품" to="/products" />
      {error ? (
        <LoadError error={error} small />
      ) : data?.available.length === 0 ? (
        <Empty>지금 재고가 있는 상품이 없습니다. 상품 화면에서 알림 받기를 누르면 들어올 때 알려 드립니다.</Empty>
      ) : (
        <ul className="grid grid-cols-2 gap-x-4 gap-y-8 lg:grid-cols-4 lg:gap-x-5">
          {data ? (
            data.available.map((item) => <AvailableCard key={item.product.productStoreId} item={item} tracking={tracking} />)
          ) : (
            <Placeholders count={4} className="h-70 rounded-xl bg-panel lg:h-82" />
          )}
        </ul>
      )}
    </section>
  )
}

function AvailableCard({ item: { product, lowestIn90Days }, tracking }: { item: ProductItem; tracking: Tracking }) {
  return (
    <li className="flex min-w-0 flex-col gap-3.5">
      <div className="rounded-xl bg-panel px-3 py-4 sm:px-4 sm:py-5">
        <CardTile kind={cardKind(product.productName)} />
      </div>
      <div className="flex-1 space-y-1">
        <Link to={`/product-stores/${product.productStoreId}`} className="block font-semibold break-keep underline-offset-4 hover:underline">
          {product.productName ?? '제품명 없음'}
        </Link>
        <p className="text-sm text-dim">{product.storeName}</p>
        <p className="flex flex-wrap items-baseline gap-x-2 text-xl font-semibold tabular-nums">
          {product.price ? formatWon(product.price) : '가격 정보 없음'}
          {lowestIn90Days && <span className="text-sm text-accent">90일 최저가</span>}
        </p>
      </div>
      <TrackButton product={product} tracking={tracking} className={`${outlineButtonClass} w-full`} />
    </li>
  )
}

/** AI용 그래픽카드 고르기로 가는 입구 (#253) */
function AiBand() {
  return (
    <section className="flex flex-wrap items-center justify-between gap-x-8 gap-y-4 rounded-xl bg-panel px-8 py-7">
      <div className="space-y-1 break-keep">
        <h2 className={heading}>내 PC에서 AI를 돌리고 싶다면</h2>
        <p className="text-dim">글쓰기, 그림 만들기에 맞는 그래픽카드를 메모리로 골라 드려요.</p>
      </div>
      <Link to="/ai" className={outlineButtonClass}>
        AI용 그래픽카드 고르기
      </Link>
    </section>
  )
}

/** 뉴스와 커뮤니티를 나란히 둔다 (#271). 올린 뉴스가 없으면 커뮤니티가 전체 폭을 쓴다. 뉴스가 있는지 안 뒤에 커뮤니티의 모양을 정한다 */
function NewsAndPosts() {
  const { data: news, error, isPending } = useLatestNews()
  // 뉴스는 다시 시도하지 않아 먼저 실패한다. 서버가 꺼졌으면 곧 화면 전체가 안내로 바뀌므로 이 칸의 오류를 먼저 보이지 않는다
  const { isPending: checking } = useRestocks()
  const waiting = isPending || (isServerDown(error) && checking)
  const beside = news ? news.length > 0 : !!error && !waiting
  return (
    <div className={beside ? 'grid gap-x-12 gap-y-15 lg:grid-cols-2' : undefined}>
      {beside && (
        <section>
          <SectionTitle title="테크 뉴스" to="/news" />
          {news ? (
            <ul className="divide-y border-t">
              {news.map((item) => (
                <NewsItem key={item.newsId} news={item} />
              ))}
            </ul>
          ) : (
            error && <LoadError error={error} small />
          )}
        </section>
      )}
      <Posts waiting={waiting} compact={beside} />
    </div>
  )
}

function NewsItem({ news }: { news: News }) {
  return (
    <li className="space-y-0.5 py-4 break-keep wrap-anywhere">
      <NewsLink news={news} className="text-[17px] font-semibold underline-offset-4 hover:underline">
        {news.title}
      </NewsLink>
      <p className="text-[15px] text-dim">{news.summary}</p>
      <p className="flex gap-3 text-[13px] text-dim">
        <span>{NEWS_CATEGORY_NAMES[news.category]}</span>
        <NewsTime value={news.createdAt} />
      </p>
    </li>
  )
}

/**
 * 인기글이 충분하면 인기글, 아니면 새 글 (#257). 무엇을 보여 줄지 정해질 때까지 제목을 비워 둬서 바뀌는 것이 보이지 않는다.
 * waiting: 옆에 뉴스를 둘지 아직 모른다. compact: 뉴스 옆 좁은 칸
 */
function Posts({ waiting, compact }: { waiting: boolean; compact: boolean }) {
  const popular = usePopularBoards()
  const showPopular = (popular.data?.length ?? 0) >= MIN_POPULAR
  const { data: recent, error } = useBoards({}, { enabled: !popular.isPending && !showPopular })
  const boards = waiting ? undefined : showPopular ? popular.data : recent?.content
  return (
    <section>
      {waiting || popular.isPending ? (
        <div className="mb-3 h-11" />
      ) : (
        <SectionTitle title={showPopular ? '커뮤니티 인기글' : '커뮤니티 새 글'} to="/boards" />
      )}
      {error && !waiting && !showPopular ? (
        <LoadError error={error} small />
      ) : boards?.length === 0 ? (
        <Empty>아직 게시글이 없습니다.</Empty>
      ) : (
        <ul className="divide-y border-t">
          {boards ? (
            boards
              .slice(0, POSTS)
              .map((board) => (compact ? <CompactPostRow key={board.boardId} board={board} popular={showPopular} /> : <PostRow key={board.boardId} board={board} />))
          ) : (
            <PostRowPlaceholders count={POSTS} />
          )}
        </ul>
      )}
    </section>
  )
}

function Empty({ children }: { children: ReactNode }) {
  return <p className="border-t py-4 break-keep text-dim">{children}</p>
}
