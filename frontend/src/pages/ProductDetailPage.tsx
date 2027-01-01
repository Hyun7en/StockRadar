import { Link, useParams } from 'react-router'
import { CATEGORY_NAMES, useBoards } from '../api/boards'
import { useCards } from '../api/cards'
import { ApiError, isServerDown, type Schemas } from '../api/client'
import { useTracking, type Tracking } from '../api/interests'
import { useModelNews } from '../api/news'
import { PERIODS, recordTime, stockRecords, stockSummary, useProductHistory } from '../api/priceHistory'
import { cardKind, formatWon, stockLabel, timeAgo, useProduct, type Product, type ProductItem } from '../api/products'
import { PostTitle } from '../components/board'
import { sideClass } from '../components/BoardSide'
import { CardTile } from '../components/CardArt'
import { buttonClass, linkClass, Notice, textButtonClass } from '../components/form'
import Guide, { LoadError, ServerDown } from '../components/Guide'
import { NewsLink, NewsSource } from '../components/news'
import { CategoryIcon } from '../components/PostIcons'
import PriceHistoryPanel from '../components/PriceHistoryPanel'
import StockStrip from '../components/StockStrip'
import TargetPrice from '../components/TargetPrice'
import TrackButton from '../components/TrackButton'
import { usePassed } from '../components/usePassed'

const RECORDS = 5
const POSTS = 5

/** 판매처 제품 하나의 상세 (#249) */
export default function ProductDetailPage() {
  const { productStoreId = '' } = useParams()
  const { data, error } = useProduct(productStoreId)

  // 번호가 아닌 주소는 400으로 온다
  if (error instanceof ApiError && (error.status === 404 || error.status === 400)) {
    return (
      <Guide
        expression="find"
        title="없는 제품이에요"
        description="판매가 끝나 지워졌을 수 있어요."
        action={
          <Link to="/products" className={buttonClass}>
            제품 보기
          </Link>
        }
      />
    )
  }
  if (isServerDown(error)) return <ServerDown />
  if (error) return <LoadError error={error} />
  if (!data) {
    // 푸터가 화면 안에 보였다가 밀려나지 않게 한 화면 높이를 잡아 둔다
    return (
      <div className="min-h-screen pt-13">
        <p className="sr-only">불러오는 중…</p>
        <div aria-hidden="true" className="lg:pr-95">
          <div className="h-48 rounded-xl bg-panel md:w-58.5 md:h-37.5" />
        </div>
      </div>
    )
  }
  // key: 같은 화면에서 다른 제품으로 옮기면 입력하던 목표가와 고른 기간을 남기지 않는다
  return <Detail key={productStoreId} detail={data} />
}

/** 넓은 화면에서는 상자가 오른쪽에 붙어 따라온다. 읽는 순서는 어디서나 소개, 상자, 나머지다 */
function Detail({ detail: { item, modelSlug, modelName, sellers, others } }: { detail: Schemas['ProductDetailDto'] }) {
  const { product } = item
  const tracking = useTracking()
  const { ref: box, passed } = usePassed<HTMLDivElement>()
  return (
    <div className="space-y-7">
      {modelSlug && (
        <p className="flex flex-wrap gap-x-5.5 gap-y-1 text-[15px]">
          <Link to={`/products/${modelSlug}`} className={linkClass}>
            {modelName} 모두 보기
          </Link>
          <Link to={`/compare?card=${modelSlug}${product.memoryGb ? `-${product.memoryGb}` : ''}`} className={linkClass}>
            다른 모델과 비교하기
          </Link>
        </p>
      )}
      <div className="grid gap-x-10 gap-y-7 lg:grid-cols-[minmax(0,1fr)_340px] lg:grid-rows-[auto_1fr] lg:gap-y-10">
        <Intro product={product} sellerCount={sellers.length + 1} modelSlug={modelSlug} />
        <aside aria-label="가격과 알림" className={`${sideClass} lg:row-span-2`}>
          <div ref={box}>
            <BuyBox item={item} tracking={tracking} sellers={sellers} />
          </div>
        </aside>
        <div className="min-w-0 space-y-10">
          <section className="space-y-3.5">
            <h2 className={headingClass}>가격 추이</h2>
            <PriceHistoryPanel productStoreId={product.productStoreId} />
          </section>
          <StockRecords item={item} />
          {modelSlug && <ModelNews slug={modelSlug} name={modelName ?? modelSlug} />}
          {modelSlug && <ModelPosts slug={modelSlug} name={modelName ?? modelSlug} />}
          {others.length > 0 && <Others products={others} />}
        </div>
      </div>
      {passed && <BottomBar product={product} tracking={tracking} />}
    </div>
  )
}

const headingClass = 'text-xl font-semibold tracking-tight'

/** 그림, 이름, 사양. 모르는 사양은 뺀다 */
function Intro({ product, sellerCount, modelSlug }: { product: Product; sellerCount: number; modelSlug: string | null }) {
  const { data: cards } = useCards()
  const card = cards?.find((c) => c.slug === modelSlug && c.memoryGb === product.memoryGb)
  const specs = [
    ['메모리', product.memoryGb && `${product.memoryGb}GB`],
    ['쓰는 전력', card && `${card.powerWatts}W`],
    ['권장 파워', card && `${card.recommendedPsuWatts}W`],
  ].filter(([, value]) => value)
  return (
    <div className="flex flex-col gap-x-6 gap-y-4.5 md:flex-row md:items-center">
      <div className="flex shrink-0 justify-center rounded-xl bg-panel p-6 md:px-5.5 md:py-4.5">
        <div className="w-60 md:w-47.5">
          <CardTile kind={cardKind(product.productName)} />
        </div>
      </div>
      <div className="min-w-0 space-y-1">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em] break-keep">{product.productName ?? '제품명 없음'}</h1>
        <p className="text-[15px] text-dim">판매처 {sellerCount}곳에서 팝니다.</p>
        {/* 사양을 받기 전에도 자리를 둬서 아래가 밀리지 않는다 */}
        <dl className="flex min-h-14 gap-7 pt-3">
          {specs.map(([label, value]) => (
            <div key={label}>
              <dt className="text-sm text-dim">{label}</dt>
              <dd className="font-semibold tabular-nums">{value}</dd>
            </div>
          ))}
        </dl>
      </div>
    </div>
  )
}

function BuyBox({ item: { product, lowestIn90Days }, tracking, sellers }: { item: ProductItem; tracking: Tracking; sellers: Product[] }) {
  const stock = stockLabel(product)
  return (
    <div className="space-y-4 rounded-xl border border-mute p-5 lg:p-5.5">
      <div className="space-y-0.5">
        <p className="flex flex-wrap gap-x-2 text-[15px] font-semibold">
          <span>{product.storeName}</span> <span className={stock.className}>{stock.text}</span>
        </p>
        {stock.text === '품절' ? (
          <p className="text-xl leading-relaxed font-semibold break-keep">다시 들어오면 알려 드립니다</p>
        ) : (
          <p className="text-[32px] leading-tight font-semibold tracking-tight tabular-nums">{product.price ? formatWon(product.price) : '가격 정보 없음'}</p>
        )}
        {lowestIn90Days && <p className="text-[15px] font-semibold text-accent">최근 90일 중 가장 쌉니다.</p>}
        {product.lastUpdated && <p className="text-sm text-dim">{timeAgo(product.lastUpdated)} 확인했습니다.</p>}
      </div>
      <div className="grid gap-2.5">
        <a href={product.productUrl} target="_blank" rel="noopener" className={buttonClass}>
          판매처에서 보기
        </a>
        <TrackButton product={product} tracking={tracking} />
      </div>
      <div className="border-t pt-4">
        <TargetPrice product={product} tracking={tracking} />
      </div>
      {sellers.length > 0 && (
        <ul aria-label="다른 판매처" className="divide-y border-t">
          {sellers.map((seller) => {
            const sellerStock = stockLabel(seller)
            return (
              <li key={seller.productStoreId} className="flex items-center justify-between gap-2.5 py-4 last:pb-0">
                <div>
                  <p className="flex flex-wrap gap-x-2 text-[15px] font-semibold">
                    <span>{seller.storeName}</span> <span className={sellerStock.className}>{sellerStock.text}</span>
                  </p>
                  {seller.price && <p className="font-semibold tabular-nums">{formatWon(seller.price)}</p>}
                </div>
                <Link to={`/product-stores/${seller.productStoreId}`} aria-label={`${seller.storeName ?? '다른 판매처'}, 이 판매처로 보기`} className={`shrink-0 py-2 text-sm ${linkClass}`}>
                  이 판매처로 보기
                </Link>
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}

/** 휴대폰에서 상자가 위로 지나간 동안 화면 아래에 붙는 줄. 맨 위로 버튼과 안내는 이 줄만큼 올라간다 (TopButton, NotifyProvider, Layout) */
function BottomBar({ product, tracking }: { product: Product; tracking: Tracking }) {
  const stock = stockLabel(product)
  return (
    <section aria-label="보고 있는 제품" data-bottom-bar className="fixed inset-x-0 bottom-0 z-10 flex min-h-17 items-center gap-2.5 border-t border-mute bg-page px-6 lg:hidden">
      <div className="min-w-0 flex-1 leading-snug font-semibold">
        {product.price && stock.text !== '품절' && <p className="tabular-nums">{formatWon(product.price)}</p>}
        <p className={`text-sm ${stock.className}`}>{stock.text}</p>
      </div>
      <TrackButton product={product} tracking={tracking} iconOnly className="size-11 px-0!" />
      <a href={product.productUrl} target="_blank" rel="noopener" className={buttonClass}>
        판매처에서 보기
      </a>
    </section>
  )
}

const stackedList = 'divide-y border-t'

/** 14일 막대, 30일 요약 한 문장, 최근에 바뀐 것 5개 */
function StockRecords({ item: { product, dailyStock } }: { item: ProductItem }) {
  // 가격 추이의 첫 기간과 같은 조회라 한 번만 받는다
  const { days } = PERIODS[0]
  const { data, error } = useProductHistory(product.productStoreId, days)
  const summary = data && stockSummary(data, days)
  return (
    <section className="space-y-3">
      <h2 className={headingClass}>재고 기록</h2>
      <div className="space-y-1.5">
        <StockStrip days={dailyStock} now={stockLabel(product).text} large />
        <p className="flex justify-between gap-2 text-sm text-dim">
          <span className="shrink-0">2주 전</span>
          <span className="text-center break-keep">칸 하나가 하루, 재고가 있던 만큼 찹니다</span>
          <span className="shrink-0">오늘</span>
        </p>
      </div>
      {error ? (
        <Notice kind="error">재고 기록을 불러오지 못했습니다.</Notice>
      ) : (
        <div>
          {summary !== null && <p className="min-h-13 rounded-lg bg-panel px-4 py-3.5 break-keep">{summary}</p>}
          <ul className="divide-y">
            {data &&
              stockRecords(data)
                .slice(0, RECORDS)
                .map((r) => (
                  <li key={r.at} className="flex gap-5 py-3 text-[15px] tabular-nums">
                    <time dateTime={r.at} className="w-26 shrink-0 text-dim">
                      {recordTime(r.at)}
                    </time>
                    <span className={`flex-1 font-semibold ${r.inStock ? 'text-accent' : 'text-dim'}`}>{r.inStock ? '다시 들어옴' : '품절'}</span>
                    {r.inStock && r.price !== null && <span>{formatWon(r.price)}</span>}
                  </li>
                ))}
          </ul>
        </div>
      )}
    </section>
  )
}

/** 이 모델의 최신 뉴스 (#360). 없거나 불러오지 못하면 그리지 않는다 */
function ModelNews({ slug, name }: { slug: string; name: string }) {
  const { data } = useModelNews(slug)
  if (!data?.length) return null
  return (
    <section className="space-y-3">
      <h2 className={headingClass}>{name} 관련 뉴스</h2>
      <ul className={stackedList}>
        {data.map((news) => (
          <li key={news.newsId} className="py-3 break-keep wrap-anywhere">
            <NewsLink news={news} className="font-semibold underline-offset-4 hover:underline">
              {news.title}
            </NewsLink>
            <p className="text-sm text-dim">
              <NewsSource news={news} />
            </p>
          </li>
        ))}
      </ul>
    </section>
  )
}

/** 이 모델을 고르고 쓴 글 (#255) */
function ModelPosts({ slug, name }: { slug: string; name: string }) {
  const { data, error } = useBoards({ model: slug })
  const posts = data?.content.slice(0, POSTS)
  return (
    <section className="space-y-3">
      <div className="flex items-baseline justify-between gap-4">
        <h2 className={headingClass}>{name} 이야기</h2>
        {posts && posts.length > 0 && (
          <Link to={`/boards?model=${slug}`} aria-label={`${name} 이야기 모두 보기`} className={textButtonClass}>
            모두 보기
          </Link>
        )}
      </div>
      {error ? (
        <Notice kind="error">글을 불러오지 못했습니다.</Notice>
      ) : posts?.length === 0 ? (
        <p className="border-t py-3 break-keep text-dim">
          아직 이 모델의 글이 없습니다.{' '}
          <Link to={`/boards/new?model=${slug}`} className={`text-ink ${linkClass}`}>
            첫 글 쓰기
          </Link>
        </p>
      ) : (
        <ul className={stackedList}>
          {posts?.map((board) => (
            <li key={board.boardId} className="flex items-center gap-3.5 py-3">
              <span className="grid size-10 shrink-0 place-items-center rounded-lg bg-panel">
                <CategoryIcon category={board.category} className="size-5" />
              </span>
              <div className="min-w-0">
                <PostTitle board={board} />
                <p className="text-sm text-dim">{CATEGORY_NAMES[board.category]}</p>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

/** 카드마다 하나씩. 값은 그 카드의 가장 싼 판매처다 */
function Others({ products }: { products: Product[] }) {
  return (
    <section className="space-y-3.5">
      <h2 className={headingClass}>같은 모델의 다른 카드</h2>
      <ul className="grid gap-2.5 md:grid-cols-2 md:gap-4">
        {products.map((p) => {
          const stock = stockLabel(p)
          return (
            <li key={p.productStoreId}>
              <Link to={`/product-stores/${p.productStoreId}`} className="flex h-full items-center gap-3.5 rounded-xl border p-3.5 hover:border-mute">
                <span className="w-24 shrink-0 rounded-lg bg-panel p-1.5">
                  <CardTile kind={cardKind(p.productName)} />
                </span>
                <span className="min-w-0 space-y-0.5 text-[15px] break-keep">
                  <span className="block font-semibold">{p.productName ?? '제품명 없음'}</span>{' '}
                  <span className="flex flex-wrap items-baseline gap-x-2">
                    {p.price && <span className="tabular-nums">{formatWon(p.price)}부터</span>}{' '}
                    <span className={`text-sm font-semibold ${stock.className}`}>{stock.text}</span>
                  </span>
                </span>
              </Link>
            </li>
          )
        })}
      </ul>
    </section>
  )
}
