import { useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import { CATEGORY_NAMES, useBoard, useToggleLike, type Board } from '../api/boards'
import { isLoginNeeded, isServerDown } from '../api/client'
import { useProductModels } from '../api/products'
import { WrittenTime } from '../components/board'
import { AdminDeleteBoard, OwnerActions, ReportBoard } from '../components/BoardActions'
import { PopularBox, SameModelBox, sideClass } from '../components/BoardSide'
import { CardTile } from '../components/CardArt'
import Comments from '../components/Comments'
import { linkClass, outlineButtonClass } from '../components/form'
import { WriterName } from '../components/guest'
import GuestIp from '../components/GuestIp'
import { LoadError, ServerDown } from '../components/Guide'
import { useListPath } from '../components/listPath'
import { ModelPrice, ModelStock } from '../components/ModelSummary'
import NextPosts from '../components/NextPosts'
import { useNotify } from '../components/notify'
import { CategoryIcon, LikeFace } from '../components/PostIcons'
import { PostPhotos } from '../components/PostPhotos'
import NotFoundPage from './NotFoundPage'

export default function BoardDetailPage() {
  const { boardId } = useParams()
  if (!boardId || !/^\d+$/.test(boardId)) return <NotFoundPage />
  // 글에서 글로 옮겨 가면(인기글, 이어서 볼 글) 쓰던 댓글과 댓글 쪽을 새로 시작한다
  return <BoardDetail key={boardId} boardId={Number(boardId)} />
}

function BoardDetail({ boardId }: { boardId: number }) {
  const { data: board, isPending, error } = useBoard(boardId)
  const { data: me } = useMe()
  const list = useListPath()

  // 푸터가 화면 안에 보였다가 밀려나지 않게 한 화면 높이를 잡아 둔다
  if (isPending) return <p className="min-h-screen text-dim">불러오는 중…</p>
  if (error) {
    return (
      <div className="space-y-7">
        <BackToList />
        {isServerDown(error) ? <ServerDown /> : <LoadError error={error} />}
      </div>
    )
  }

  return (
    <div className="space-y-7">
      <BackToList />
      {/* 좁은 화면은 글, 옆 칸, 이어서 볼 글 순으로 쌓는다 */}
      <div className="grid gap-x-10 gap-y-8 lg:grid-cols-[minmax(0,1fr)_300px]">
        <article className="min-w-0 space-y-7">
          <header className="space-y-2 border-b pb-5">
            <p className="flex items-center gap-2 font-semibold">
              <CategoryIcon category={board.category} className="size-5" />
              {CATEGORY_NAMES[board.category]}
            </p>
            <h1 className="text-2xl leading-tight font-semibold tracking-[-0.03em] break-keep wrap-anywhere sm:text-[32px]">{board.boardTitle}</h1>
            <div className="flex flex-wrap items-center gap-x-3.5 gap-y-1 text-sm text-dim">
              <span className="font-semibold text-ink">
                <WriterName nickname={board.nickname} guest={board.guest} />
              </span>
              <WrittenTime createdAt={board.createdAt} updatedAt={board.updatedAt} />
              <span className="tabular-nums">조회 {board.viewCount}</span>
              <span className="tabular-nums">댓글 {board.commentCount}</span>
              <div className="ml-auto flex flex-wrap items-center gap-x-4 gap-y-1">
                {board.mine ? (
                  <OwnerActions board={board} />
                ) : me?.role === 'ADMIN' ? (
                  <>
                    <AdminDeleteBoard boardId={board.boardId} />
                    {board.guest && <GuestIp kind="boards" id={board.boardId} />}
                  </>
                ) : (
                  board.guest && <OwnerActions board={board} />
                )}
              </div>
            </div>
          </header>
          {/* 글은 텍스트로만 그린다 (HTML로 해석하지 않음) */}
          <div className="min-h-24 text-[17px] leading-[1.7] break-keep whitespace-pre-wrap wrap-anywhere">{board.content}</div>
          {!!board.images?.length && <PostPhotos images={board.images} />}
          <div className="flex justify-center gap-2.5">
            <LikeButton board={board} />
            {!board.mine && me?.role !== 'ADMIN' && <ReportBoard boardId={boardId} />}
          </div>
          {board.model && <BoardModel slug={board.model} />}
          <Comments boardId={boardId} count={board.commentCount} />
        </article>
        <aside className={`${sideClass} lg:col-start-2 lg:row-span-2 lg:row-start-1`}>
          {board.model && <BoardModelCard slug={board.model} />}
          <PopularBox except={boardId} list={list} className="max-lg:hidden" />
          {board.model && <SameModelPosts board={board} />}
        </aside>
        <NextPosts boardId={boardId} />
      </div>
    </div>
  )
}

/** 추천 (#257). 내 글은 추천할 수 없고, 누르면 그렇게 알린다 (#334). 폭은 수가 네 자리가 되어도 그대로다 */
function LikeButton({ board }: { board: Board }) {
  const { data: me } = useMe({ keepFresh: true })
  const toggle = useToggleLike(board.boardId)
  const notify = useNotify()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  /** 이 화면에서 눌렀는지. 이미 추천한 글을 열 때는 뛰지 않는다 */
  const [pressed, setPressed] = useState(false)

  // 로그인하고 이 글로 돌아온다. 추천은 돌아와서 직접 누른다
  const goLogin = () => navigate('/login', { state: { from: pathname } })
  const onClick = () => {
    if (board.mine) return notify('내 글은 추천할 수 없어요')
    if (me && !isLoggedIn(me)) return goLogin()
    setPressed(true)
    toggle().catch((e: Error) => (isLoginNeeded(e) ? goLogin() : notify(e.message)))
  }
  return (
    <button
      type="button"
      aria-pressed={board.mine ? undefined : board.liked}
      onClick={onClick}
      className={`${outlineButtonClass} min-w-37 gap-2 tabular-nums ${board.liked ? 'border-accent text-accent hover:border-accent' : ''}`}
    >
      <LikeFace
        laughing={board.liked ?? false}
        className={`size-5.5 origin-[12px_22px] ${board.liked && pressed ? 'motion-safe:animate-jump' : ''}`}
      />
      추천 {board.likeCount}
    </button>
  )
}

/** 이 글의 모델 (#255). 넓은 화면에서는 옆 칸의 BoardModelCard가 대신한다. 지금 추적하지 않는 모델이거나 조회에 실패하면 그리지 않는다. 받는 동안에는 같은 높이를 둬서 댓글이 밀리지 않는다 */
function BoardModel({ slug }: { slug: string }) {
  const { data: models, isPending } = useProductModels()
  const model = models?.find((m) => m.slug === slug)
  const box = 'rounded-xl bg-panel h-28 sm:h-24 lg:hidden'
  if (isPending) return <div aria-hidden="true" className={box} />
  if (!model) return null
  return (
    <Link to={`/products/${slug}`} className={`${box} flex items-center gap-5 px-5 hover:outline hover:outline-mute`}>
      <span className="w-23 shrink-0">
        <CardTile kind="dual" />
      </span>
      <span className="flex min-w-0 flex-1 flex-col sm:flex-row sm:items-center sm:justify-between">
        <span>
          <span className="block text-sm text-dim">이 글의 모델</span>{' '}
          <span className="font-semibold">
            {model.displayName}{' '}
            <span className="ml-1">
              <ModelStock model={model} />
            </span>
          </span>
        </span>{' '}
        {model.inStockCount > 0 && (
          <span className="text-lg font-semibold tabular-nums">
            <ModelPrice model={model} />
          </span>
        )}
      </span>
    </Link>
  )
}

/** 옆 칸의 모델 상자 (#338) */
function BoardModelCard({ slug }: { slug: string }) {
  const { data: models, isPending } = useProductModels()
  const model = models?.find((m) => m.slug === slug)
  const box = 'overflow-hidden rounded-xl border max-lg:hidden'
  if (isPending) return <div aria-hidden="true" className={`${box} h-80`} />
  if (!model) return null
  return (
    <section className={box}>
      <div className="bg-panel px-12 py-3">
        <CardTile kind="dual" />
      </div>
      <div className="px-5 pt-4 pb-5">
        <p className="text-sm text-dim">이 글의 모델</p>
        <h2 className="flex flex-wrap items-baseline gap-x-2 text-lg font-semibold">
          {model.displayName}{' '}
          <span className="text-sm">
            <ModelStock model={model} />
          </span>
        </h2>
        {model.inStockCount > 0 && (
          <p className="font-semibold tabular-nums">
            <ModelPrice model={model} />
          </p>
        )}
        <Link to={`/products/${slug}`} className={`${outlineButtonClass} mt-3 w-full`}>
          제품 보기
        </Link>
      </div>
    </section>
  )
}

/** 추적을 그만둔 모델이면 서버가 그 모델의 글을 주지 않으므로 묻지 않는다 */
function SameModelPosts({ board }: { board: Board }) {
  const { data: models } = useProductModels()
  const list = useListPath()
  return models?.some((m) => m.slug === board.model) ? <SameModelBox board={board} list={list} /> : null
}

/** 보던 말머리, 검색어, 쪽으로 돌아간다. 주소로 바로 들어왔으면 전체 목록으로 (#255) */
function BackToList() {
  const list = useListPath()
  return (
    <Link to={list} className={`block w-fit text-[15px] ${linkClass}`}>
      {list.startsWith('/profile') ? '내 정보로 돌아가기' : '커뮤니티로 돌아가기'}
    </Link>
  )
}
