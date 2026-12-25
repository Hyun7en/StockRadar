import { useState } from 'react'
import { Link, useLocation, useSearchParams } from 'react-router'
import { CATEGORIES, CATEGORY_NAMES, useBoards, usePopularBoards, type Board, type BoardFilter } from '../api/boards'
import { useProductModels } from '../api/products'
import { PostRow, PostRowPlaceholders } from '../components/board'
import { buttonClass, chipClass, inputClass, linkClass, Notice, outlineButtonClass, selectedChipClass } from '../components/form'
import Pagination from '../components/Pagination'

/**
 * 커뮤니티 목록. 말머리, 모델, 검색어, 쪽은 주소(?category=QUESTION&model=rtx5070&keyword=&page=)에 둬서
 * 글을 보다가 돌아오거나 뒤로 가도 그대로다. 모델은 상품 상세의 "모두 보기"로 들어온다 (#255)
 */
export default function BoardListPage() {
  const [params, setParams] = useSearchParams()
  const { pathname, search } = useLocation()
  const filter = {
    // 없는 말머리가 주소에 있으면 무시한다
    category: CATEGORIES.find((c) => c === params.get('category')),
    model: params.get('model') ?? '',
    keyword: params.get('keyword') ?? '',
    page: Math.max(Number(params.get('page')) || 0, 0),
  }
  const { data, isPending, isPlaceholderData, error } = useBoards(filter)
  // 인기글은 조건 없는 첫 쪽에만 보인다 (#257). 조건이 있을 때도 받아 둬서 "전체"를 누르면 바로 그린다
  const front = !filter.category && !filter.model && !filter.keyword && filter.page === 0
  const popular = usePopularBoards()

  /** 조건을 바꾸면 첫 쪽으로 간다 */
  const go = (next: Partial<typeof filter>) => {
    const { category, model, keyword, page } = { ...filter, page: 0, ...next }
    const query = new URLSearchParams()
    if (category) query.set('category', category)
    if (model) query.set('model', model)
    if (keyword) query.set('keyword', keyword)
    if (page) query.set('page', String(page))
    setParams(query)
  }

  // 인기글이 있는지 안 뒤에 아래를 그린다. 먼저 그리면 말머리와 목록이 인기글에 밀려 내려간다
  if (front && popular.isPending) {
    return (
      <section className="min-h-screen">
        <Title />
        <p className="sr-only">불러오는 중…</p>
      </section>
    )
  }
  return (
    <section className="space-y-7">
      <Title />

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
        {/* key: 주소의 검색어가 바뀌면(뒤로 가기 등) 입력칸도 맞춘다 */}
        <SearchForm key={filter.keyword} initial={filter.keyword} onSearch={(keyword) => go({ keyword })} />
      </div>

      {filter.model && <ModelFilter slug={filter.model} onClear={() => go({ model: '' })} />}

      {error ? (
        <Notice kind="error">{error.message}</Notice>
      ) : data?.totalElements === 0 ? (
        // 조건을 바꾼 직후에는 앞 조건의 결과가 잠시 남아 있으므로, 새 결과를 받은 뒤에 없다고 말한다
        !isPlaceholderData && <p className="min-h-100 border-t py-10 break-keep text-dim">{emptyText(filter)}</p>
      ) : (
        <>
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
        </>
      )}
    </section>
  )
}

function Title() {
  return (
    <div className="flex items-center justify-between gap-4">
      <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">커뮤니티</h1>
      {/* 로그인하지 않았으면 비회원으로 쓴다 (#230) */}
      <Link to="/boards/new" className={buttonClass}>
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

function SearchForm({ initial, onSearch }: { initial: string; onSearch: (keyword: string) => void }) {
  const [text, setText] = useState(initial)
  return (
    <form
      role="search"
      onSubmit={(e) => {
        e.preventDefault()
        onSearch(text.trim())
      }}
      className="flex w-full gap-2 sm:w-auto"
    >
      <input
        type="search"
        aria-label="제목 검색"
        placeholder="제목 검색"
        value={text}
        onChange={(e) => setText(e.target.value)}
        className={`${inputClass} min-w-0 flex-1 sm:w-70`}
      />
      {/* 파란 버튼은 화면의 주요 동작(글쓰기) 하나에만 (ADR 0025) */}
      <button type="submit" className={outlineButtonClass}>
        검색
      </button>
    </form>
  )
}
