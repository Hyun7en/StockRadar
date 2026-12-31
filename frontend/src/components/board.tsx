import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { CATEGORY_NAMES, formatDateTime, formatPostTime, type Board } from '../api/boards'
import { WriterName } from './guest'
import { LikeCount } from './PostIcons'

/* 글을 보여 주는 화면이 함께 쓰는 제목과 쓴 때, 홈의 글 한 줄 (#255) */

/** 글과 댓글을 쓴 때. 날짜와 시각은 마우스를 올리면 보인다 */
export function PostTime({ value }: { value: string }) {
  return (
    <time dateTime={value} title={formatDateTime(value)} className="whitespace-nowrap tabular-nums">
      {formatPostTime(value)}
    </time>
  )
}

/** 쓴 때와 고친 때. 고친 적이 없으면 쓴 때만 */
export function WrittenTime({ createdAt, updatedAt }: { createdAt: string; updatedAt?: string | null }) {
  return (
    <span>
      <PostTime value={createdAt} />
      {updatedAt && (
        <>
          {' '}
          (수정 <PostTime value={updatedAt} />)
        </>
      )}
    </span>
  )
}

/** 글 제목과 댓글 수. list: 보고 있던 목록 주소. 글 화면의 "커뮤니티로 돌아가기"가 그리로 간다 */
export function PostTitle({ board, list }: { board: Board; list?: string }) {
  return (
    <span className="min-w-0 break-keep wrap-anywhere">
      <Link to={`/boards/${board.boardId}`} state={list ? { list } : undefined} className="underline-offset-4 hover:underline">
        {board.boardTitle}
      </Link>
      {board.commentCount > 0 && (
        <span className="ml-1 text-sm tabular-nums text-dim" aria-label={`댓글 ${board.commentCount}개`}>
          [{board.commentCount}]
        </span>
      )}
    </span>
  )
}

const row = 'grid gap-x-4 gap-y-1 py-3.5 md:grid-cols-[80px_minmax(0,1fr)_224px_74px_64px] md:items-baseline'

/** 말머리, 제목, 작성자, 쓴 때, 추천 수(0이면 비움). 넓은 화면은 열을 맞추고 좁은 화면은 세 줄로 쌓는다 */
export function PostRow({ board, list }: { board: Board; list?: string }) {
  return (
    <li className={row}>
      <span className="text-sm text-dim">{CATEGORY_NAMES[board.category]}</span>
      <PostTitle board={board} list={list} />
      <span className="flex gap-4 text-sm text-dim md:contents">
        <span className="md:text-right">
          <WriterName nickname={board.nickname} guest={board.guest} />
        </span>
        <span className="md:text-right">
          <PostTime value={board.createdAt} />
        </span>
        {board.likeCount > 0 && (
          <span className="md:text-right">
            <LikeCount count={board.likeCount} />
          </span>
        )}
      </span>
    </li>
  )
}

/** 홈에서 뉴스 옆 좁은 칸에 두는 한 줄 (#271). 인기글은 추천 수, 새 글은 쓴 때를 보여 준다 */
export function CompactPostRow({ board, popular }: { board: Board; popular: boolean }) {
  return (
    <li className="grid grid-cols-[minmax(0,1fr)_auto] items-baseline gap-x-4 gap-y-1 py-3.5 sm:grid-cols-[72px_minmax(0,1fr)_auto]">
      <span className="text-sm text-dim max-sm:col-span-2">{CATEGORY_NAMES[board.category]}</span>
      <PostTitle board={board} />
      <span className="text-sm whitespace-nowrap tabular-nums text-dim">
        {popular ? <LikeCount count={board.likeCount} /> : <PostTime value={board.createdAt} />}
      </span>
    </li>
  )
}

/** 불러오는 동안 줄 수만큼 자리를 둔다 */
export function PostRowPlaceholders({ count }: { count: number }): ReactNode {
  return Array.from({ length: count }, (_, i) => (
    <li key={i} className="h-25 md:h-13">
      {i === 0 && <span className="sr-only">불러오는 중…</span>}
    </li>
  ))
}
