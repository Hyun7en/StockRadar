import { Link } from 'react-router'
import { useBoards } from '../api/boards'
import { formatWon, stockLabel, timeAgo, useProductModels, useRestocks, type RestockItem } from '../api/products'
import { linkClass, Notice } from '../components/form'
import { WriterName } from '../components/guest'
import StockStrip from '../components/StockStrip'
import TrackButton from '../components/TrackButton'
import { isDemo } from '../demo'

const RECENT_POSTS = 5

const heading = 'text-lg font-semibold tracking-tight'

/** 홈: 다시 들어온 상품, 모델별 지금, 커뮤니티 새 글 (#235). 휴대폰에서는 이 순서로 쌓인다 */
export default function HomePage() {
  return (
    <div className="space-y-10">
      <header className="space-y-3">
        <h1 className="text-3xl leading-tight font-semibold tracking-tight break-keep sm:text-4xl">
          품절된 그래픽카드가 다시 들어오면 알려 드립니다
        </h1>
        {/* 체험 상품은 공개 사이트에만 있다 (ADR 0020) */}
        {isDemo() && (
          <p className="break-keep text-silk-dim">
            <Link to="/products/rtx5060" className={`text-silk ${linkClass}`}>
              5분마다 재고가 바뀌는 상품
            </Link>
            으로 알림을 받아 보세요.
          </p>
        )}
      </header>
      <div className="grid gap-10 lg:grid-cols-[minmax(0,1fr)_18rem]">
        <Restocks />
        <div className="space-y-10">
          <Models />
          <RecentPosts />
        </div>
      </div>
    </div>
  )
}

function Restocks() {
  const { data, isPending, error } = useRestocks()
  const restocked = data !== undefined && data.restocks.length > 0
  const items = restocked ? data.restocks : (data?.available ?? [])
  return (
    <section className="space-y-3">
      <h2 className={heading}>{data && !restocked ? '지금 살 수 있는 상품' : '최근 다시 들어온 상품'}</h2>
      {isPending && <p className="text-silk-dim">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {data && !restocked && (
        <p className="text-sm break-keep text-silk-dim">
          최근 14일 동안 다시 들어온 상품이 없습니다.{items.length === 0 && ' 지금 재고가 있는 상품도 없습니다.'}
        </p>
      )}
      {items.length > 0 && (
        <>
          <ul className="divide-y border-y">
            {items.map((item) => (
              <RestockRow key={item.product.productStoreId} item={item} />
            ))}
          </ul>
          <p className="text-xs break-keep text-silk-dim">
            막대 하나가 하루이고 맨 오른쪽이 오늘입니다. 재고가 있던 시간만큼 금색이 찹니다.
          </p>
        </>
      )}
    </section>
  )
}

function RestockRow({ item: { product, restockedAt, dailyStock } }: { item: RestockItem }) {
  const stock = stockLabel(product)
  // 들어왔다가 다시 빠진 상품
  const text = restockedAt && stock.text === '품절' ? '다시 품절' : stock.text
  return (
    <li className="space-y-2 py-3">
      <div className="flex items-baseline justify-between gap-4">
        <p className="min-w-0 break-keep">
          <a href={product.productUrl} target="_blank" rel="noopener" className="font-semibold underline-offset-4 hover:underline">
            {product.productName ?? '제품명 없음'}
          </a>{' '}
          <span className="text-sm whitespace-nowrap text-silk-dim">{product.storeName}</span>
        </p>
        {restockedAt && (
          <time dateTime={restockedAt} className="shrink-0 text-sm tabular-nums text-silk-dim">
            {timeAgo(restockedAt)}
          </time>
        )}
      </div>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
        <StockStrip days={dailyStock} now={text} />
        {/* 휴대폰에서는 재고와 가격을 두 줄로 쌓아 버튼까지 한 줄에 둔다 */}
        <div className="flex flex-col text-sm sm:flex-row sm:gap-4">
          <span className={`font-semibold whitespace-nowrap ${stock.className}`}>{text}</span>
          {product.price && <span className="tabular-nums">{formatWon(product.price)}</span>}
        </div>
        <div className="ml-auto">
          <TrackButton product={product} />
        </div>
      </div>
    </li>
  )
}

function Models() {
  const { data: models, isPending, error } = useProductModels()
  return (
    <section className="space-y-3">
      <h2 className={heading}>모델별 지금</h2>
      {isPending && <p className="text-silk-dim">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {models && (
        <ul className="divide-y border-y text-sm">
          {models.map((m) => (
            <li key={m.slug} className="flex items-baseline gap-3 py-2">
              <Link to={`/products/${m.slug}`} className="flex-1 font-semibold underline-offset-4 hover:underline">
                {m.displayName}
              </Link>
              {m.inStockCount > 0 ? (
                <>
                  <span className="text-gold">재고 {m.inStockCount}개</span>
                  {m.lowestPrice && <span className="w-24 text-right tabular-nums">{formatWon(m.lowestPrice)}~</span>}
                </>
              ) : (
                <span className="text-silk-dim">품절</span>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

function RecentPosts() {
  const { data, isPending, error } = useBoards('', 0)
  return (
    <section className="space-y-3">
      <div className="flex items-baseline justify-between">
        <h2 className={heading}>커뮤니티 새 글</h2>
        <Link to="/boards" className={`text-sm text-silk-dim ${linkClass}`}>
          모두 보기
        </Link>
      </div>
      {isPending && <p className="text-silk-dim">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {data?.content.length === 0 && <p className="text-sm text-silk-dim">아직 게시글이 없습니다.</p>}
      {data && data.content.length > 0 && (
        <ul className="divide-y border-y text-sm">
          {data.content.slice(0, RECENT_POSTS).map((board) => (
            <li key={board.boardId} className="space-y-1 py-2">
              <p>
                <Link to={`/boards/${board.boardId}`} className="underline-offset-4 hover:underline">
                  {board.boardTitle}
                </Link>
                {board.commentCount > 0 && (
                  <span className="ml-1 tabular-nums" aria-label={`댓글 ${board.commentCount}개`}>
                    [{board.commentCount}]
                  </span>
                )}
              </p>
              <p className="flex gap-3 text-xs text-silk-dim">
                <span>
                  <WriterName nickname={board.nickname} guest={board.guest} />
                </span>
                <time dateTime={board.createdAt}>{timeAgo(board.createdAt)}</time>
              </p>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
