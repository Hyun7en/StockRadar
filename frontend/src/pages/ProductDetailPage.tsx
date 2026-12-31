import { useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { CATEGORY_NAMES, useBoards } from '../api/boards'
import { ApiError, isLoginNeeded, type Schemas } from '../api/client'
import { useSetTargetPrice, useTracking, useTrackProduct, type Tracking } from '../api/interests'
import { PERIODS, recordTime, stockRecords, useProductHistory } from '../api/priceHistory'
import { cardKind, formatWon, stockLabel, timeAgo, useProduct, type Product, type ProductItem } from '../api/products'
import { PostTitle } from '../components/board'
import { CardTile } from '../components/CardArt'
import { buttonClass, inputClass, linkClass, Notice, outlineButtonClass, PriceInput, textButtonClass } from '../components/form'
import Guide, { LoadError } from '../components/Guide'
import PriceHistoryPanel from '../components/PriceHistoryPanel'
import StockStrip from '../components/StockStrip'
import TrackButton from '../components/TrackButton'
import { isTrialProduct } from '../demo'

const RECORDS = 10
const POSTS = 5

/** 판매처 상품 하나의 상세 (#249) */
export default function ProductDetailPage() {
  const { productStoreId = '' } = useParams()
  const { data, error } = useProduct(productStoreId)

  // 번호가 아닌 주소는 400으로 온다
  if (error instanceof ApiError && (error.status === 404 || error.status === 400)) {
    return (
      <Guide
        expression="find"
        title="없는 상품이에요"
        description="판매가 끝나 지워졌을 수 있어요."
        action={
          <Link to="/products" className={buttonClass}>
            상품 보기
          </Link>
        }
      />
    )
  }
  if (error) return <LoadError error={error} />
  if (!data) {
    // 푸터가 화면 안에 보였다가 밀려나지 않게 한 화면 높이를 잡아 둔다
    return (
      <div className="min-h-screen pt-13">
        <p className="sr-only">불러오는 중…</p>
        <div aria-hidden="true" className="grid md:grid-cols-2 md:gap-x-14">
          <div className="h-92 rounded-xl bg-panel" />
        </div>
      </div>
    )
  }
  // key: 같은 화면에서 다른 상품으로 옮기면 입력하던 목표가와 고른 기간을 남기지 않는다
  return <Detail key={productStoreId} detail={data} />
}

function Detail({ detail: { item, modelSlug, modelName, others } }: { detail: Schemas['ProductDetailDto'] }) {
  return (
    <div className="space-y-7">
      {modelSlug && (
        <p className="flex flex-wrap gap-x-6 gap-y-1 text-[15px] text-dim">
          <Link to={`/products/${modelSlug}`} className="underline-offset-4 hover:underline">
            {modelName} 모두 보기
          </Link>
          <Link
            to={`/compare?card=${modelSlug}${item.product.memoryGb ? `-${item.product.memoryGb}` : ''}`}
            className="underline-offset-4 hover:underline"
          >
            다른 모델과 비교하기
          </Link>
        </p>
      )}
      <Overview item={item} />
      <section className="space-y-3.5 border-t pt-7">
        <h2 className="text-xl font-semibold">가격 추이</h2>
        <PriceHistoryPanel productStoreId={item.product.productStoreId} />
      </section>
      <div className="grid gap-x-14 gap-y-9 border-t pt-7 md:grid-cols-2">
        <StockRecords productStoreId={item.product.productStoreId} />
        {modelSlug && <ModelPosts slug={modelSlug} name={modelName ?? modelSlug} />}
      </div>
      {others.length > 0 && <Others products={others} />}
    </div>
  )
}

function Overview({ item: { product, dailyStock, lowestIn90Days } }: { item: ProductItem }) {
  const tracking = useTracking()
  const stock = stockLabel(product)
  return (
    <section className="grid items-center gap-x-14 gap-y-7 md:grid-cols-2">
      <div className="rounded-xl bg-panel px-8 py-12">
        <CardTile kind={cardKind(product.productName)} />
      </div>
      <div className="min-w-0 space-y-5">
        <div className="space-y-1">
          <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em] break-keep">{product.productName ?? '제품명 없음'}</h1>
          <p className="space-x-2.5 text-dim">
            <span>{product.storeName}</span> {product.memoryGb && <span>{product.memoryGb}GB</span>}{' '}
            {product.lastUpdated && <span>{timeAgo(product.lastUpdated)} 확인</span>}
          </p>
        </div>
        <div>
          <p className={`font-semibold ${stock.className}`}>{stock.text}</p>
          <p className="text-4xl leading-tight font-semibold tracking-tight tabular-nums">
            {product.price ? formatWon(product.price) : '가격 정보 없음'}
          </p>
          {lowestIn90Days && <p className="font-semibold text-accent">최근 90일 중 가장 싸요</p>}
        </div>
        <div className="space-y-1.5">
          <StockStrip days={dailyStock} now={stock.text} large />
          <p className="flex justify-between gap-2 text-sm text-dim">
            <span className="shrink-0">2주 전</span>
            <span className="text-center break-keep">칸 하나가 하루, 재고가 있던 만큼 찹니다</span>
            <span className="shrink-0">오늘</span>
          </p>
        </div>
        <div className="flex flex-wrap gap-2.5">
          <a href={product.productUrl} target="_blank" rel="noopener" className={buttonClass}>
            판매처에서 보기
          </a>
          <TrackButton product={product} tracking={tracking} className={outlineButtonClass} />
        </div>
        <TargetPriceForm product={product} tracking={tracking} />
      </div>
    </section>
  )
}

/** 저장한 결과. 그 뒤에 알림을 해제하면 맞지 않는 말이 되므로 그때의 목표가를 함께 둔다 */
type Result = { text: string; error?: boolean; target?: number | null }

/** 목표가. 알림을 받지 않는 상품이면 등록까지 함께 하고, 비우고 저장하면 목표가만 지운다 */
function TargetPriceForm({ product, tracking }: { product: Product; tracking: Tracking }) {
  const { productStoreId, productUrl } = product
  const track = useTrackProduct()
  const change = useSetTargetPrice(productStoreId)
  const navigate = useNavigate()
  const { pathname } = useLocation()
  // 고치기 전에는 저장된 목표가를 그대로 보여 준다
  const [edited, setEdited] = useState<string | null>(null)
  const [result, setResult] = useState<Result | null>(null)

  const target = tracking.targets.get(productStoreId)
  const digits = edited ?? (target ? String(target) : '')
  const shown = result && (result.error || result.target === target) ? result : null

  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    const goLogin = () => navigate('/login', { state: { from: pathname } })
    if (!tracking.loggedIn) return goLogin()
    if (!digits && !target) return setResult({ text: '목표가를 입력해 주세요.', error: true })

    const targetPrice = digits ? Number(digits) : null
    const options = {
      onSuccess: () => {
        setEdited(null)
        setResult({ text: savedText(target === undefined, targetPrice, productUrl), target: targetPrice })
      },
      onError: (error: Error) => (isLoginNeeded(error) ? goLogin() : setResult({ text: error.message, error: true })),
    }
    if (target === undefined) track.mutate({ productStoreId, targetPrice: Number(digits) }, options)
    else change.mutate(targetPrice, options)
  }

  return (
    <form onSubmit={onSubmit} aria-label="목표가" noValidate>
      <div className="flex items-end gap-2.5">
        <label className="min-w-0 flex-1 space-y-1 sm:max-w-60">
          <span className="block text-sm text-dim">목표가 (선택)</span>
          <PriceInput
            digits={digits}
            placeholder="예: 900,000"
            aria-describedby="target-price-note"
            aria-invalid={shown?.error}
            onChange={(next) => {
              setEdited(next)
              setResult(null)
            }}
            className={`${inputClass} w-full tabular-nums`}
          />
        </label>
        <button type="submit" disabled={!tracking.ready || track.isPending || change.isPending} className={outlineButtonClass}>
          목표가 저장
        </button>
      </div>
      {/* 안내가 있던 자리에 결과를 보여 줘서 아래가 밀리지 않는다. 휴대폰에서는 두 줄까지 */}
      <p
        id="target-price-note"
        role="status"
        className={`mt-2 min-h-10 text-sm break-keep ${shown?.error ? 'text-danger' : shown ? 'text-accent' : 'text-dim'}`}
      >
        {shown?.text ?? '재고가 있고 이 가격 이하가 되면 한 번 알려 드립니다.'}
      </p>
    </form>
  )
}

function savedText(registered: boolean, targetPrice: number | null, productUrl: string) {
  if (targetPrice === null) return '목표가를 지웠습니다. 재고 알림은 계속 받습니다.'
  if (!registered) return '목표가를 저장했습니다.'
  return isTrialProduct(productUrl)
    ? '목표가를 저장했습니다. 재고가 들어오면 한 번 알리고 자동으로 해제합니다.'
    : '목표가를 저장하고 알림을 받습니다.'
}

const stackedList = 'divide-y border-t'

function StockRecords({ productStoreId }: { productStoreId: number }) {
  // 가격 추이의 첫 기간과 같은 조회라 한 번만 받는다
  const { data, error } = useProductHistory(productStoreId, PERIODS[0].days)
  const records = data && stockRecords(data).slice(0, RECORDS)
  return (
    <section className="space-y-3">
      <h2 className="text-xl font-semibold">재고 기록</h2>
      {error ? (
        <Notice kind="error">재고 기록을 불러오지 못했습니다.</Notice>
      ) : records?.length === 0 ? (
        <p className="border-t py-3 text-dim">최근 30일 동안 재고가 바뀌지 않았습니다.</p>
      ) : (
        <ul className={stackedList}>
          {records?.map((r) => (
            <li key={r.at} className="flex gap-5 py-3 tabular-nums">
              <time dateTime={r.at} className="w-26 shrink-0 text-dim">
                {recordTime(r.at)}
              </time>
              <span className={`flex-1 font-semibold ${r.inStock ? 'text-accent' : 'text-dim'}`}>{r.inStock ? '다시 들어옴' : '품절'}</span>
              {r.inStock && r.price !== null && <span>{formatWon(r.price)}</span>}
            </li>
          ))}
        </ul>
      )}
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
        <h2 className="text-xl font-semibold">{name} 이야기</h2>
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
            <li key={board.boardId} className="flex items-baseline gap-3 py-3">
              <span className="w-20 shrink-0 text-sm text-dim">{CATEGORY_NAMES[board.category]}</span>
              <PostTitle board={board} />
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

function Others({ products }: { products: Product[] }) {
  return (
    <section className="space-y-3 border-t pt-7">
      <h2 className="text-xl font-semibold">같은 모델의 다른 상품</h2>
      <ul className="grid gap-x-8 sm:grid-cols-2 lg:grid-cols-3">
        {products.map((p) => {
          const stock = stockLabel(p)
          return (
            <li key={p.productStoreId} className="flex items-center gap-4 py-4">
              <div className="w-26 shrink-0 rounded-lg bg-panel px-1.5 py-2">
                <CardTile kind={cardKind(p.productName)} />
              </div>
              <div className="min-w-0">
                <Link to={`/product-stores/${p.productStoreId}`} className="font-semibold break-keep underline-offset-4 hover:underline">
                  {p.productName ?? '제품명 없음'}
                </Link>
                <p className="space-x-2 text-sm text-dim">
                  <span>{p.storeName}</span> {p.memoryGb && <span>{p.memoryGb}GB</span>}{' '}
                  <span className={`font-semibold ${stock.className}`}>{stock.text}</span>
                </p>
                <p className="font-semibold tabular-nums">{p.price ? formatWon(p.price) : '가격 정보 없음'}</p>
              </div>
            </li>
          )
        })}
      </ul>
    </section>
  )
}
