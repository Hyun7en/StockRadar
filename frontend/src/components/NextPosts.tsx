import { useState } from 'react'
import { Link } from 'react-router'
import { CATEGORIES, CATEGORY_NAMES, useNextBoards, type BoardCategory } from '../api/boards'
import { PostTime, PostTitle } from './board'
import { chipClass, linkClass, outlineButtonClass, selectedChipClass } from './form'
import { LoadError } from './Guide'
import { useListPath } from './listPath'
import { LikeCount } from './PostIcons'

const NEXT_POSTS = 5

/** 이어서 볼 글 (#338): 이 글을 뺀 최신 글. 말머리를 고르고, 5개씩 더 본다 */
export default function NextPosts({ boardId }: { boardId: number }) {
  const [category, setCategory] = useState<BoardCategory>()
  const [count, setCount] = useState(NEXT_POSTS)
  const { data, error, hasNextPage, isFetchingNextPage, isPlaceholderData, fetchNextPage } = useNextBoards(category)
  const list = useListPath()
  // 그사이 새 글이 올라오면 다음 쪽에 같은 글이 또 온다
  const boards = data && [...new Map(data.pages.flatMap((page) => page.content).map((board) => [board.boardId, board])).values()].filter((board) => board.boardId !== boardId)
  const more = () => {
    setCount(count + NEXT_POSTS)
    if (boards!.length < count + NEXT_POSTS && hasNextPage) fetchNextPage()
  }
  return (
    <section className="min-w-0 border-t pt-7">
      <div className="flex items-baseline justify-between gap-4">
        <h2 className="text-xl font-semibold">이어서 볼 글</h2>
        <Link to="/boards" className={`text-sm ${linkClass}`}>
          커뮤니티 모두 보기
        </Link>
      </div>
      <div role="group" aria-label="이어서 볼 글의 말머리" className="mt-3 mb-3.5 flex flex-wrap gap-2">
        {[undefined, ...CATEGORIES].map((c) => (
          <button
            key={c ?? ''}
            type="button"
            aria-pressed={c === category}
            onClick={() => {
              setCategory(c)
              setCount(NEXT_POSTS)
            }}
            className={c === category ? selectedChipClass : chipClass}
          >
            {c ? CATEGORY_NAMES[c] : '전체'}
          </button>
        ))}
      </div>
      {/* 높이: 말머리마다 글 수가 달라도 아래가 밀리지 않게 */}
      <div className="min-h-85 sm:min-h-75">
        {boards?.length === 0 && !hasNextPage ? (
          !isPlaceholderData && <p className="border-t border-mute py-4 text-dim">다른 글이 아직 없습니다.</p>
        ) : boards ? (
          <ul aria-label="이어서 볼 글" className="divide-y border-t border-b border-t-mute">
            {boards.slice(0, count).map((board) => (
              <li key={board.boardId} className="grid gap-x-3.5 gap-y-0.5 py-2.5 sm:grid-cols-[76px_minmax(0,1fr)_78px_72px_40px] sm:items-center">
                <span className="text-[15px] font-semibold">
                  <PostTitle board={board} list={list} />
                </span>
                <span className="flex gap-3 text-sm whitespace-nowrap tabular-nums text-dim sm:contents">
                  <span className="sm:order-first">{CATEGORY_NAMES[board.category]}</span>
                  <PostTime value={board.createdAt} />
                  <span>조회 {board.viewCount}</span>
                  <LikeCount count={board.likeCount} />
                </span>
              </li>
            ))}
          </ul>
        ) : (
          error && <LoadError error={error} small />
        )}
        {boards && (boards.length > count || hasNextPage) && (
          <button type="button" disabled={isFetchingNextPage} onClick={more} className={`${outlineButtonClass} mt-3.5 w-full`}>
            더 보기
          </button>
        )}
      </div>
    </section>
  )
}
