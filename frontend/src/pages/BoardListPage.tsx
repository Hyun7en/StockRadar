import { useEffect, useEffectEvent, useLayoutEffect, useRef, useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router'
import { CATEGORIES, CATEGORY_NAMES, useBoards, usePopularBoards, type Board, type BoardFilter } from '../api/boards'
import { useProductModels } from '../api/products'
import { PostRow, PostRowPlaceholders } from '../components/board'
import { buttonClass, chipClass, inputClass, linkClass, selectedChipClass } from '../components/form'
import { LoadError } from '../components/Guide'
import Pagination from '../components/Pagination'

/**
 * 커뮤니티 목록. 말머리, 모델, 검색어, 쪽은 주소(?category=QUESTION&model=rtx5070&keyword=&page=)에 둬서
 * 글을 보다가 돌아오거나 뒤로 가도 그대로다. 모델은 상품 상세의 "모두 보기"로 들어온다 (#255)
 */
export default function BoardListPage() {
  const [params, setParams] = useSearchParams()
  const { pathname, search, key, state } = useLocation()
  const filter = {
    // 없는 말머리가 주소에 있으면 무시한다
    category: CATEGORIES.find((c) => c === params.get('category')),
    model: params.get('model') ?? '',
    keyword: (params.get('keyword') ?? '').trim(),
    page: Math.max(Number(params.get('page')) || 0, 0),
  }
  const { data, isPending, isPlaceholderData, error } = useBoards(filter)
  // 인기글은 말머리와 모델을 고르지 않은 첫 쪽에만 보인다 (#257). 고른 때도 받아 둬서 "전체"를 누르면 바로 그린다.
  // 치는 동안에는 있던 대로 둔다. 둘째 쪽에서 검색해 첫 쪽이 될 때 인기글이 나타나면 검색칸이 밀려 내려간다 (#298)
  const front =
    !filter.category && !filter.model && filter.page === 0 && (state as { popular?: boolean } | null)?.popular !== false
  const popular = usePopularBoards()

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
    setParams(query, typing ? { replace: true, state: { popular: front } } : undefined)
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

  // 인기글이 있는지 안 뒤에 아래를 그린다. 먼저 그리면 말머리와 목록이 인기글에 밀려 내려간다
  if (front && popular.isPending) {
    return (
      <section className="min-h-screen">
        <Title category={filter.category} model={filter.model} />
        <p className="sr-only">불러오는 중…</p>
      </section>
    )
  }
  return (
    <section className="space-y-7">
      <Title category={filter.category} model={filter.model} />

      {front && popular.data && popular.data.length > 0 && <PopularPosts boards={popular.data.slice(0, 3)} />}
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

      {/* 높이: 아래로 내려 둔 채 검색해 결과가 줄어도 페이지가 짧아지며 검색칸이 밀리지 않게 */}
      <div className={filter.keyword || isPlaceholderData ? 'min-h-screen' : 'min-h-100'}>
        <div role="status">
          {/* 말머리를 바꾼 직후에는 앞 말머리의 결과가 잠시 남아 있으므로, 새 결과를 받은 뒤에 없다고 말한다 */}
          {empty && (!isPlaceholderData || filter.keyword) && <p className="border-t py-10 break-keep text-dim">{emptyText(filter)}</p>}
          {!error && !empty && found && <p className="sr-only">{found}</p>}
        </div>
        {error && <LoadError error={error} />}
        {!error && !empty && (
          <div className="space-y-7">
            <ul aria-label="글" className="divide-y border-y">
              {isPending ? (
                <PostRowPlaceholders count={10} />
              ) : (
                data?.content.map((board) => <PostRow key={board.boardId} board={board} list={pathname + search} />)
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
          </div>
        )}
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

function PopularPosts({ boards }: { boards: Board[] }) {
  return (
    <section>
      <h2 className="mb-3 text-xl font-semibold">인기글</h2>
      <ul className="grid gap-4 md:grid-cols-3">
        {boards.map((board) => (
          <li key={board.boardId} className="flex min-w-0 flex-col gap-2 rounded-xl bg-panel p-5">
            <span className="text-[13px] text-dim">{CATEGORY_NAMES[board.category]}</span>
            <Link to={`/boards/${board.boardId}`} className="text-[17px] font-semibold break-keep wrap-anywhere underline-offset-4 hover:underline">
              {board.boardTitle}
            </Link>
            <span className="mt-auto flex gap-3 text-sm tabular-nums text-dim">
              <span className="font-semibold text-accent">추천 {board.likeCount}</span>
              <span>댓글 {board.commentCount}</span>
            </span>
          </li>
        ))}
      </ul>
    </section>
  )
}

function emptyText({ category, model, keyword }: BoardFilter) {
  if (keyword) return '찾는 글이 없습니다. 다른 말로 검색해 보세요.'
  if (category) return '이 말머리의 글이 아직 없습니다.'
  return model ? '아직 이 모델의 글이 없습니다.' : '아직 게시글이 없습니다.'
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
