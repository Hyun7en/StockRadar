import { useEffect, useEffectEvent, useLayoutEffect, useRef, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router'
import { CATEGORIES, CATEGORY_NAMES, smallImageUrl, useBoards, type Board, type BoardFilter } from '../api/boards'
import { useProductModels } from '../api/products'
import { PostTime, PostTitle } from '../components/board'
import { PopularBox, RestockBox, sideClass, TalkedModelsBox } from '../components/BoardSide'
import { buttonClass, chipClass, inputClass, linkClass, outlineButtonClass, selectedChipClass } from '../components/form'
import { WriterName } from '../components/guest'
import Guide, { LoadError } from '../components/Guide'
import InfoBand from '../components/InfoBand'
import Pagination from '../components/Pagination'
import { CategoryIcon, LikeCount } from '../components/PostIcons'

/** 미리보기에 보이는 글자 수 */
const PREVIEW = 150

/**
 * 커뮤니티 목록. 말머리, 모델, 검색어, 쪽은 주소(?category=QUESTION&model=rtx5070&keyword=&page=)에 둬서
 * 글을 보다가 돌아오거나 뒤로 가도 그대로다. 모델은 제품 상세의 "모두 보기"로 들어온다 (#255)
 */
export default function BoardListPage() {
  const [params, setParams] = useSearchParams()
  const { pathname, search, key } = useLocation()
  const filter = {
    // 없는 말머리가 주소에 있으면 무시한다
    category: CATEGORIES.find((c) => c === params.get('category')),
    model: params.get('model') ?? '',
    keyword: (params.get('keyword') ?? '').trim(),
    page: Math.max(Number(params.get('page')) || 0, 0),
  }
  const { data, isPending, isPlaceholderData, error } = useBoards(filter)

  const [text, setText] = useState(filter.keyword)
  const [composing, setComposing] = useState(false)
  // 칸의 글자로 찾을 말. 한글은 마지막 글자가 늘 조합 중이라 조합이 끝나기를 기다리지 않는다.
  // 다만 "그래ㅍ"처럼 덜 쓴 글자는 뺀다. 그대로 찾으면 치는 도중에 "찾는 글이 없습니다"가 번쩍인다
  const typed = (composing ? text.replace(/[ㄱ-ㅣ]$/, '') : text).trim()

  /** 이 화면이 주소를 바꾸는 중인지 */
  const own = useRef(false)
  /** 조건을 바꾸면 첫 쪽으로 간다. 아직 검색하지 않은 글자도 함께 반영한다 */
  const go = (next: Partial<typeof filter>, { typing = false } = {}) => {
    const { category, model, keyword, page } = { ...filter, keyword: typed, page: 0, ...next }
    const query = new URLSearchParams()
    if (category) query.set('category', category)
    if (model) query.set('model', model)
    if (keyword) query.set('keyword', keyword)
    if (page && keyword === filter.keyword) query.set('page', String(page))
    own.current = true
    // 치는 동안의 검색어는 뒤로 가기에 쌓지 않는다
    setParams(query, { replace: typing })
  }

  const showAll = () => {
    setText('')
    go({ category: undefined, model: '', keyword: '' })
  }

  // 뒤로 가기나 메뉴로 주소가 바뀌면 칸도 맞춘다. 이 화면이 바꾼 것이면 그사이 더 친 글자가 있을 수 있어 그대로 둔다
  useLayoutEffect(() => {
    if (!own.current) setText(filter.keyword)
    own.current = false
  }, [key, filter.keyword])

  // 0.3초 멈추면 검색하고, 칸을 비우면 바로 전체 목록으로 돌아간다. 그 전에 조건이 바뀌거나 화면을 떠나면 취소된다
  const searchTyped = useEffectEvent(() => go({}, { typing: true }))
  useEffect(() => {
    if (typed === filter.keyword) return
    const timer = setTimeout(searchTyped, text.trim() ? 300 : 0)
    return () => clearTimeout(timer)
  }, [text, typed, filter.keyword])

  // 화면 낭독기에 알릴 결과 수. 새 결과를 받은 뒤에만 바꾼다
  const [found, setFound] = useState('')
  const nowFound = filter.keyword && data?.totalElements ? `글 ${data.totalElements}개를 찾았습니다.` : ''
  if (data && !isPlaceholderData && found !== nowFound) setFound(nowFound)
  const empty = !error && data?.totalElements === 0

  return (
    <section className="space-y-7">
      <Title category={filter.category} model={filter.model} />

      <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-3.5">
        <div role="group" aria-label="말머리" className="flex flex-wrap gap-2">
          {[undefined, ...CATEGORIES].map((category) => (
            <button
              key={category ?? ''}
              type="button"
              aria-pressed={category === filter.category}
              onClick={() => go({ category })}
              className={category === filter.category ? selectedChipClass : chipClass}
            >
              {category ? CATEGORY_NAMES[category] : '전체'}
            </button>
          ))}
        </div>
        <form
          role="search"
          onSubmit={(e) => {
            e.preventDefault()
            // 엔터는 기다리지 않고 쓴 그대로 찾는다
            setComposing(false)
            if (text.trim() !== filter.keyword) go({ keyword: text.trim() }, { typing: true })
          }}
          className="w-full sm:w-70"
        >
          <input
            type="search"
            enterKeyHint="search"
            aria-label="제목 검색"
            placeholder="제목 검색"
            value={text}
            onChange={(e) => setText(e.target.value)}
            onCompositionStart={() => setComposing(true)}
            onCompositionEnd={() => setComposing(false)}
            className={`${inputClass} w-full`}
          />
        </form>
      </div>

      {filter.model && <ModelFilter slug={filter.model} onClear={() => go({ model: '' })} />}

      <div className="grid gap-8 lg:grid-cols-[minmax(0,1fr)_300px]">
        {/* 높이: 아래로 내려 둔 채 검색해 결과가 줄어도 페이지가 짧아지며 검색칸이 밀리지 않게 */}
        <div className={filter.keyword || isPlaceholderData ? 'min-h-100 lg:min-h-screen' : 'min-h-100'}>
          <div role="status">
            {/* 말머리를 바꾼 직후에는 앞 말머리의 결과가 잠시 남아 있으므로, 새 결과를 받은 뒤에 없다고 말한다 */}
            {empty && (!isPlaceholderData || filter.keyword) && (
              <Empty filter={filter} onAll={showAll} />
            )}
            {!error && !empty && found && <p className="sr-only">{found}</p>}
          </div>
          {error && <LoadError error={error} />}
          {!error && !empty && (
            <div className="space-y-7">
              <ul aria-label="글" className="divide-y border-y">
                {isPending ? (
                  <BoardRowPlaceholders />
                ) : (
                  data?.content.map((board) => <BoardRow key={board.boardId} board={board} list={pathname + search} />)
                )}
              </ul>
              {data && (
                <Pagination
                  page={data}
                  onChange={(page) => {
                    go({ page })
                    window.scrollTo(0, 0) // 번호가 목록 아래에 있어서, 그대로 두면 새 쪽의 끝이 보인다
                  }}
                />
              )}
              {data && <InfoBand />}
            </div>
          )}
        </div>
        <aside className={sideClass}>
          <PopularBox list={pathname + search} />
          <RestockBox />
          <TalkedModelsBox />
        </aside>
      </div>
    </section>
  )
}

/** 글쓰기는 보던 말머리와 모델을 골라 둔 채 연다 (#334) */
function Title({ category, model }: Pick<BoardFilter, 'category' | 'model'>) {
  const picked = new URLSearchParams({ ...(category && { category }), ...(model && { model }) }).toString()
  return (
    <div className="flex items-center justify-between gap-4">
      <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">커뮤니티</h1>
      {/* 로그인하지 않았으면 비회원으로 쓴다 (#230) */}
      <Link to={{ pathname: '/boards/new', search: picked }} className={buttonClass}>
        글쓰기
      </Link>
    </div>
  )
}

/** 글 한 줄 (#338). 미리보기는 목록과 함께 받은 내용이라 조회수가 오르지 않는다 */
function BoardRow({ board, list }: { board: Board; list: string }) {
  const [open, setOpen] = useState(false)
  const content = (board.content ?? '').trim().replace(/\s+/g, ' ')
  return (
    <li className="py-3.5">
      <div className="grid grid-cols-[36px_minmax(0,1fr)] items-center gap-x-3 gap-y-2.5 sm:grid-cols-[44px_minmax(0,1fr)_auto] sm:gap-x-3.5">
        <span className="grid size-9 place-items-center self-start rounded-lg bg-panel sm:size-11 sm:self-center">
          <CategoryIcon category={board.category} className="size-5 sm:size-5.5" />
        </span>
        <div className="space-y-0.5">
          <p className="font-semibold">
            <PostTitle board={board} list={list} />
          </p>
          <p className="flex flex-wrap items-center gap-x-3 text-sm text-dim">
            <span className="text-ink">{CATEGORY_NAMES[board.category]}</span>
            <span>
              <WriterName nickname={board.nickname} guest={board.guest} />
            </span>
            <PostTime value={board.createdAt} />
            <span className="whitespace-nowrap tabular-nums">조회 {board.viewCount}</span>
            {board.likeCount > 0 && <LikeCount count={board.likeCount} />}
          </p>
        </div>
        <div className="col-start-2 flex items-center justify-between gap-3.5 sm:col-start-3 sm:flex-row-reverse">
          <button
            type="button"
            aria-expanded={open}
            onClick={() => setOpen(!open)}
            className="inline-flex min-h-9 items-center gap-1.5 rounded-lg border px-2.5 text-sm whitespace-nowrap text-dim hover:border-mute hover:text-ink"
          >
            미리보기
            <svg viewBox="0 0 12 8" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className={`h-2 w-3 ${open ? 'rotate-180' : ''}`}>
              <path d="M1.5 1.5L6 6L10.5 1.5" />
            </svg>
          </button>
          {board.thumbnail && (
            <img
              key={board.thumbnail}
              src={smallImageUrl(board.thumbnail)}
              alt=""
              loading="lazy"
              onError={(e) => (e.currentTarget.hidden = true)}
              className="h-12 w-18.5 rounded-lg bg-panel object-cover"
            />
          )}
        </div>
      </div>
      {open && (
        <p className="mt-3 rounded-lg bg-panel px-4 py-3.5 text-[15px] break-keep wrap-anywhere sm:ml-14.5">
          {content.length > PREVIEW ? `${content.slice(0, PREVIEW)}…` : content}{' '}
          <Link to={`/boards/${board.boardId}`} state={{ list }} className={`whitespace-nowrap ${linkClass}`}>
            글 보기
          </Link>
        </p>
      )}
    </li>
  )
}

function BoardRowPlaceholders() {
  return Array.from({ length: 10 }, (_, i) => (
    <li key={i} className="h-28 sm:h-19">
      {i === 0 && <span className="sr-only">불러오는 중…</span>}
    </li>
  ))
}

/** 글이 없을 때. 조건이 있으면 모두 풀 수 있게 한다 */
function Empty({ filter: { category, model, keyword }, onAll }: { filter: BoardFilter; onAll: () => void }) {
  const title = keyword ? '찾는 글이 없어요' : category ? '이 말머리의 글이 아직 없어요' : model ? '이 모델의 글이 아직 없어요' : '아직 글이 없어요'
  return (
    <Guide
      heading="h2"
      expression="find"
      title={title}
      description={keyword ? '다른 말로 검색해 보세요.' : '첫 글을 써 보세요.'}
      action={
        (keyword || category || model) && (
          <button type="button" onClick={onAll} className={outlineButtonClass}>
            전체 글 보기
          </button>
        )
      }
    />
  )
}

function ModelFilter({ slug, onClear }: { slug: string; onClear: () => void }) {
  const { data: models, isPending } = useProductModels()
  const name = models?.find((m) => m.slug === slug)?.displayName ?? slug
  return (
    <p className="flex flex-wrap items-center gap-x-4">
      <span className="font-semibold wrap-anywhere">{!isPending && `${name} 글`}</span>
      <button type="button" onClick={onClear} className={`min-h-11 text-[15px] text-dim ${linkClass}`}>
        모든 모델 보기
      </button>
    </p>
  )
}
