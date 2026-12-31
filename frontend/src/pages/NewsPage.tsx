import { useSearchParams } from 'react-router'
import { NEWS_CATEGORIES, NEWS_CATEGORY_NAMES, useNews, type News, type NewsCategory } from '../api/news'
import { PostTime } from '../components/board'
import { CardTile } from '../components/CardArt'
import { buttonClass, chipClass, selectedChipClass } from '../components/form'
import { LoadError } from '../components/Guide'
import { NewsLink } from '../components/news'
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
            <ul aria-label="뉴스" className="divide-y border-y">
              {data.news.content.map((news) => (
                <NewsRow key={news.newsId} news={news} />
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
      <p className="text-sm break-keep text-dim">제목을 누르면 기사를 쓴 매체로 이동합니다. 소개 글은 StockRadar가 직접 씁니다.</p>
    </section>
  )
}

function Title() {
  return <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">테크 뉴스</h1>
}

function Featured({ news }: { news: News }) {
  return (
    <article className="grid items-center gap-x-8 gap-y-2 rounded-xl bg-panel p-6 sm:p-8 md:grid-cols-[minmax(0,5fr)_minmax(0,4fr)]">
      <div className="space-y-3 break-keep wrap-anywhere">
        <p className="text-[15px] text-dim">{NEWS_CATEGORY_NAMES[news.category]}</p>
        <h2 className="text-[28px] leading-[1.35] font-semibold tracking-tight">{news.title}</h2>
        <p className="text-[17px] text-dim">{news.summary}</p>
        <div className="flex flex-wrap items-center gap-x-5 gap-y-3 pt-2">
          <NewsLink news={news} className={buttonClass}>
            원문 보기
          </NewsLink>
          <span className="flex min-w-0 flex-wrap gap-x-2.5 text-sm text-dim">
            <span>{news.source}</span>
            <PostTime value={news.createdAt} />
          </span>
        </div>
      </div>
      <CardTile kind="mini" />
    </article>
  )
}

/** 분류, 제목과 소개, 매체와 올린 시간. 좁은 화면은 위아래로 쌓는다 */
function NewsRow({ news }: { news: News }) {
  return (
    <li className="grid gap-x-6 gap-y-1 py-5 md:grid-cols-[64px_minmax(0,1fr)_220px] md:items-baseline">
      <span className="text-sm text-dim">{NEWS_CATEGORY_NAMES[news.category]}</span>
      <div className="min-w-0 space-y-1 break-keep wrap-anywhere">
        <NewsLink news={news} className="text-lg font-semibold underline-offset-4 hover:underline">
          {news.title}
        </NewsLink>
        <p className="text-dim">{news.summary}</p>
      </div>
      <span className="flex min-w-0 gap-3.5 text-sm text-dim md:justify-end">
        <span className="min-w-0 wrap-anywhere">{news.source}</span>
        <span className="shrink-0 text-right md:w-16.5">
          <PostTime value={news.createdAt} />
        </span>
      </span>
    </li>
  )
}
