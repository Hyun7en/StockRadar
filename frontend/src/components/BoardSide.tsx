import type { ReactNode } from 'react'
import { Link } from 'react-router'
import { CATEGORY_NAMES, useBoards, usePopularBoards, useTalkedModels, type Board } from '../api/boards'
import { formatWon, timeAgo, useRestocks, type ProductItem } from '../api/products'
import { PostTitle } from './board'
import { LikeCount } from './PostIcons'

/* 커뮤니티 목록과 글 화면의 옆 칸 (#338). 좁은 화면에서는 아래로 내려간다. 곁들이는 내용이라 비었거나 받지 못하면 상자를 그리지 않는다 */

/**
 * 넓은 화면에서 따라오는 옆 칸. 화면보다 길면 끝까지 보인 뒤 아래가 멈추고, 짧으면 헤더 아래에 멈춘다.
 * 짧은 칸도 한 화면 높이를 차지해, 아래를 기준으로 멈추는 것 하나로 두 경우가 같게 움직인다
 */
export const sideClass = 'space-y-4 lg:sticky lg:bottom-4 lg:min-h-[calc(100dvh-6.5rem)] lg:self-end'

function SideBox<T>({ title, items, count, rowHeight, children, className = '' }: {
  title: string
  /** 받는 중이면 undefined, 받지 못했으면 빈 목록 */
  items: T[] | undefined
  /** 받는 동안 비워 둘 줄 수. 아래 상자가 밀리지 않게 한다 */
  count: number
  rowHeight: string
  children: (item: T, index: number) => ReactNode
  className?: string
}) {
  if (items?.length === 0) return null
  return (
    <section className={`rounded-xl border px-5 pt-4 pb-2 ${className}`}>
      <h2 className="mb-2 text-lg font-semibold">{title}</h2>
      <ul aria-label={title} className="divide-y border-t">
        {items?.map(children) ?? Array.from({ length: count }, (_, i) => <li key={i} aria-hidden="true" className={rowHeight} />)}
      </ul>
    </section>
  )
}

const sideLink = 'min-w-0 text-[15px] font-semibold break-keep wrap-anywhere underline-offset-4 hover:underline'

/** 받지 못했으면 빈 목록. 다시 받다가 실패한 것이면 보던 것을 둔다 */
const orEmpty = <T,>({ data, isError }: { data?: T[]; isError: boolean }) => data ?? (isError ? [] : undefined)

/** 인기글 3개. except: 지금 보는 글은 뺀다 */
export function PopularBox({ except, list, className }: { except?: number; list?: string; className?: string }) {
  const boards = orEmpty(usePopularBoards())
    ?.filter((board) => board.boardId !== except)
    .slice(0, 3)
  return (
    <SideBox title="인기글" items={boards} count={3} rowHeight="h-18" className={className}>
      {(board, i) => (
        <li key={board.boardId} className="flex gap-4 py-3">
          <span aria-hidden="true" className="w-3 text-lg leading-6 font-semibold tabular-nums text-dim">
            {i + 1}
          </span>
          <div className="min-w-0 space-y-0.5">
            <Link to={`/boards/${board.boardId}`} state={list ? { list } : undefined} className={`block ${sideLink}`}>
              {board.boardTitle}
            </Link>
            <p className="flex flex-wrap gap-x-3 text-sm tabular-nums text-dim">
              <LikeCount count={board.likeCount} />
              <span>댓글 {board.commentCount}</span>
              <span>조회 {board.viewCount}</span>
            </p>
          </div>
        </li>
      )}
    </SideBox>
  )
}

export function RestockBox() {
  const { data, isError } = useRestocks()
  return (
    <SideBox title="방금 다시 들어온 제품" items={orEmpty({ data: data?.restocks.slice(0, 4), isError })} count={4} rowHeight="h-17">
      {({ product, restockedAt }: ProductItem) => (
        <li key={product.productStoreId} className="space-y-0.5 py-3">
          <Link to={`/product-stores/${product.productStoreId}`} className={`block ${sideLink}`}>
            {product.productName ?? '제품명 없음'}
          </Link>
          <p className="flex justify-between gap-3 text-sm tabular-nums text-dim">
            <span>
              {product.storeName}
              {product.price ? `, ${formatWon(product.price)}` : ''}
            </span>
            {restockedAt && (
              <time dateTime={restockedAt} className="shrink-0">
                {timeAgo(restockedAt)}
              </time>
            )}
          </p>
        </li>
      )}
    </SideBox>
  )
}

export function TalkedModelsBox() {
  return (
    <SideBox title="많이 이야기하는 모델" items={orEmpty(useTalkedModels())} count={4} rowHeight="h-11">
      {({ model, displayName, boardCount }) => (
        <li key={model} className="flex items-center justify-between gap-3">
          <Link to={`/boards?model=${model}`} className={`flex min-h-11 flex-1 items-center ${sideLink}`}>
            {displayName}
          </Link>
          <span title="최근 30일" className="shrink-0 text-sm tabular-nums text-dim">
            글 {boardCount}개
          </span>
        </li>
      )}
    </SideBox>
  )
}

/** 같은 모델의 다른 글 3개 */
export function SameModelBox({ board, list }: { board: Board; list?: string }) {
  const { data, isError } = useBoards({ model: board.model ?? undefined })
  const others = data?.content.filter(({ boardId }) => boardId !== board.boardId).slice(0, 3)
  return (
    <SideBox title="같은 모델의 다른 글" items={orEmpty({ data: others, isError })} count={3} rowHeight="h-16">
      {(other) => (
        <li key={other.boardId} className="space-y-0.5 py-2.5 text-[15px] font-semibold">
          <PostTitle board={other} list={list} />
          <p className="text-sm font-normal text-dim">{CATEGORY_NAMES[other.category]}</p>
        </li>
      )}
    </SideBox>
  )
}
