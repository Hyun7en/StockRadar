import { Link, useSearchParams } from 'react-router'
import { NEWS_CATEGORIES, NEWS_CATEGORY_NAMES, useNews, type News, type NewsCategory } from '../api/news'
import { formatWon, useProductModels } from '../api/products'
import { buttonClass, chipClass, selectedChipClass } from '../components/form'
import { LoadError } from '../components/Guide'
import { ModelStock } from '../components/ModelSummary'
import { NewsLink, NewsSource } from '../components/news'
import { NewsArt } from '../components/NewsArt'
import { usePageParam } from '../components/pageParam'
import Pagination from '../components/Pagination'

/** 테크 뉴스 (/news?category=GUIDE&page=, #271). 다른 매체의 기사를 소개하고, 누르면 그 매체로 간다 */
export default function NewsPage() {
  const [params, setParams] = useSearchParams()
  // 없는 분류가 주소에 있으면 무시한다
  const category = NEWS_CATEGORIES.find((c) => c === params.get('category'))
  const { data, error, isPlaceholderData } = useNews(category, usePageParam())
  // 고른 분류를 못 받아도 큰 칸은 남아 있게 조건 없는 첫 쪽을 함께 본다
  const front = useNews()
  const featured = (data ?? front.data)?.featured

  const go = (category: NewsCategory | undefined, page = 0) => {
    const query = new URLSearchParams()
    if (category) query.set('category', category)
    if (page) query.set('page', String(page))
    setParams(query)
  }

  // 큰 칸이 있는지 안 뒤에 아래를 그린다. 먼저 그리면 분류와 목록이 밀려 내려간다
  if (!data && (!error || front.isPending)) {
    return (
      <section className="min-h-screen">
        <Title />
        <p className="sr-only">불러오는 중…</p>
      </section>
    )
  }
  if (front.data && !front.data.featured && front.data.news.totalElements === 0) {
    return (
      <section className="space-y-7">
        <Title />
        <p className="text-dim">아직 올라온 뉴스가 없습니다.</p>
      </section>
    )
  }
  return (
    <section className="space-y-7">
      <Title />
      {featured && <Featured news={featured} />}
      {/* 휴대폰(360px)에서도 다섯 개가 한 줄에 들어가게 조금 좁힌다 */}
      <div role="group" aria-label="분류" className="flex flex-wrap gap-2 max-sm:gap-1.5">
        {[undefined, ...NEWS_CATEGORIES].map((c) => (
          <button key={c ?? ''} type="button" aria-pressed={c === category} onClick={() => go(c)} className={c === category ? selectedChipClass : chipClass}>
            {c ? NEWS_CATEGORY_NAMES[c] : '전체'}
          </button>
        ))}
      </div>
      {error ? (
        <LoadError error={error} />
      ) : data?.news.totalElements === 0 ? (
        // 분류를 바꾼 직후에는 앞 분류의 결과가 잠시 남아 있으므로, 새 결과를 받은 뒤에 없다고 말한다
        !isPlaceholderData && (
          <p className="min-h-100 border-t py-10 text-dim">{category ? '이 분류에는 다른 뉴스가 없습니다.' : '아직 다른 뉴스가 없습니다.'}</p>
        )
      ) : (
        data && (
          <>
            <ul aria-label="뉴스" className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {data.news.content.map((news) => (
                <NewsCard key={news.newsId} news={news} />
              ))}
            </ul>
            <Pagination
              page={data.news}
              onChange={(page) => {
                go(category, page)
                window.scrollTo(0, 0) // 번호가 목록 아래에 있어서, 그대로 두면 새 쪽의 끝이 보인다
              }}
            />
          </>
        )
      )}
      <p className="text-sm break-keep text-dim">제목을 누르면 기사를 쓴 매체로 이동합니다. 소개 글과 그림은 StockRadar가 직접 만듭니다.</p>
    </section>
  )
}

function Title() {
  return <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">테크 뉴스</h1>
}

function Featured({ news }: { news: News }) {
  return (
    <article className="grid items-center overflow-hidden rounded-xl bg-panel md:grid-cols-[minmax(0,6fr)_minmax(0,5fr)]">
      <div className="space-y-3.5 p-5 pb-6 break-keep wrap-anywhere md:p-8">
        <p className="text-sm font-semibold text-dim">{NEWS_CATEGORY_NAMES[news.category]}</p>
        <h2 className="text-[28px] leading-[1.3] font-semibold tracking-tight md:text-[32px]">{news.title}</h2>
        {news.points.length > 0 ? (
          <div className="space-y-1">
            <h3 className="text-sm font-semibold text-dim">이 기사에서 볼 수 있는 것</h3>
            <ul className="list-disc pl-4.5">
              {news.points.map((point, i) => (
                <li key={i}>{point}</li>
              ))}
            </ul>
          </div>
        ) : (
          <p>{news.summary}</p>
        )}
        <div className="flex flex-wrap items-center gap-x-3.5 gap-y-2 pt-1.5">
          <NewsLink news={news} className={buttonClass}>
            원문 보기
          </NewsLink>
          <span className="min-w-0 text-sm text-dim">
            <NewsSource news={news} />
          </span>
        </div>
        {news.model && news.modelName && <ModelRow slug={news.model} name={news.modelName} />}
      </div>
      {/* 휴대폰에서는 그림이 위에 온다. 장식이라 읽는 순서와 상관없다 */}
      <div className="max-md:order-first">
        <NewsArt news={news} />
      </div>
    </article>
  )
}

function NewsCard({ news }: { news: News }) {
  return (
    <li className="flex flex-col overflow-hidden rounded-xl border">
      <NewsArt news={news} />
      <div className="flex flex-1 flex-col gap-2 px-5 py-4.5 break-keep wrap-anywhere">
        <p className="text-sm font-semibold text-dim">{NEWS_CATEGORY_NAMES[news.category]}</p>
        <h2 className="text-lg leading-snug font-semibold">
          <NewsLink news={news} className="underline-offset-4 hover:underline">
            {news.title}
          </NewsLink>
        </h2>
        <p className="text-[15px] text-dim">{news.summary}</p>
        <p className="text-sm text-dim">
          <NewsSource news={news} />
        </p>
        {news.model && news.modelName && <ModelRow slug={news.model} name={news.modelName} />}
      </div>
    </li>
  )
}

/** 관련 모델의 지금 최저가와 재고. 홈, 제품 목록과 같은 값을 쓴다 */
function ModelRow({ slug, name }: { slug: string; name: string }) {
  const { data: models } = useProductModels()
  const model = models?.find((m) => m.slug === slug)
  return (
    <Link to={`/products/${slug}`} className="mt-auto -mb-2 flex min-h-11 flex-wrap items-center justify-between gap-x-2 border-t pt-1 text-sm underline-offset-4 hover:underline">
      <span className="flex flex-wrap gap-x-2">
        <span className="font-semibold">{name}</span>
        {model && model.inStockCount > 0 && model.lowestPrice && <span className="tabular-nums">{formatWon(model.lowestPrice)}부터</span>}
      </span>
      {model && (
        <span className="font-semibold">
          <ModelStock model={model} />
        </span>
      )}
    </Link>
  )
}
