import { useQueryClient } from '@tanstack/react-query'
import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import {
  CATEGORIES,
  CATEGORY_NAMES,
  useAddComment,
  useAdminDeleteBoard,
  useAdminDeleteComment,
  useBoard,
  useCommentChanged,
  useComments,
  useDeleteBoard,
  useDeleteComment,
  useGuestIp,
  useNextBoards,
  useToggleLike,
  type Board,
  type BoardCategory,
  type Comment,
  type CreatedComment,
} from '../api/boards'
import { isLoginNeeded, isServerDown } from '../api/client'
import { useProductModels } from '../api/products'
import { PostTime, PostTitle, WrittenTime } from '../components/board'
import { PopularBox, SameModelBox, sideClass } from '../components/BoardSide'
import { CardTile } from '../components/CardArt'
import CommentEditForm, { type CommentDraft } from '../components/CommentEditForm'
import { useFocusOnce } from '../components/focusOnce'
import { buttonClass, chipClass, inputClass, labelClass, linkClass, Notice, outlineButtonClass, selectedChipClass, textButtonClass } from '../components/form'
import { LoadError, ServerDown } from '../components/Guide'
import { GuestFields, WriterName } from '../components/guest'
import { ModelPrice, ModelStock } from '../components/ModelSummary'
import { useNotify } from '../components/notify'
import Pagination from '../components/Pagination'
import { CategoryIcon, LikeCount, LikeFace } from '../components/PostIcons'
import { PostPhotos } from '../components/PostPhotos'
import ReportButton from '../components/ReportButton'
import { isTyping } from '../components/typing'
import { DeleteButton, GuestEditButton } from '../components/WriteConfirm'
import { holdGuestPassword } from '../guestPassword'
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

/** 글 신고 (#265). 내 글에는 없고, 관리자는 신고하지 않고 바로 지운다 */
function ReportBoard({ boardId }: { boardId: number }) {
  const leave = useLeavePost()
  return (
    <ReportButton kind="boards" id={boardId} what="글" onGone={() => leave('이미 지워진 글입니다.')} className={outlineButtonClass}>
      신고
    </ReportButton>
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
          상품 보기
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

const NEXT_POSTS = 5

/** 이어서 볼 글 (#338): 이 글을 뺀 최신 글. 말머리를 고르고, 5개씩 더 본다 */
function NextPosts({ boardId }: { boardId: number }) {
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

const useListPath = () => (useLocation().state as { list?: string } | null)?.list ?? '/boards'

/** 보던 말머리, 검색어, 쪽으로 돌아간다. 주소로 바로 들어왔으면 전체 목록으로 (#255) */
function BackToList() {
  const list = useListPath()
  return (
    <Link to={list} className={`block w-fit text-[15px] ${linkClass}`}>
      {list.startsWith('/profile') ? '내 정보로 돌아가기' : '커뮤니티로 돌아가기'}
    </Link>
  )
}

/** 글을 지웠거나 그사이 지워졌으면 보던 목록(말머리, 검색어, 쪽)으로 간다 */
function useLeavePost() {
  const client = useQueryClient()
  const navigate = useNavigate()
  const notify = useNotify()
  const list = useListPath()
  return (message: string) => {
    // 받아 둔 목록은 버린다. 남겨 두면 지운 글이 새 목록이 올 때까지 보인다
    client.removeQueries({ queryKey: ['boards'], type: 'inactive' })
    client.invalidateQueries({ queryKey: ['boards'] })
    notify(message)
    navigate(list, { replace: true })
  }
}

/** 작성자의 수정·삭제. 비회원 글은 누구에게나 보이고 글 비밀번호로 확인한다 (#230, #261) */
function OwnerActions({ board }: { board: Board }) {
  const remove = useDeleteBoard(board.boardId)
  const leave = useLeavePost()
  const navigate = useNavigate()
  const { state } = useLocation()
  const target = { kind: 'boards', id: board.boardId, onGone: () => leave('이미 지워진 글입니다.') } as const
  const editPath = `/boards/${board.boardId}/edit`
  return (
    <>
      {board.guest ? (
        <GuestEditButton
          {...target}
          what="글"
          onChecked={(password) => {
            holdGuestPassword(board.boardId, password)
            navigate(editPath, { state })
          }}
        />
      ) : (
        <Link to={editPath} state={state} className={textButtonClass}>
          수정
        </Link>
      )}
      <DeleteButton
        {...target}
        what="글"
        ask={board.guest ? 'guest' : 'account'}
        remove={remove.mutateAsync}
        onRemoved={() => leave('글을 지웠습니다.')}
      />
    </>
  )
}

/** 관리자는 남의 글을 비밀번호 없이 한 번 더 묻고 지운다 (#205) */
function AdminDeleteBoard({ boardId }: { boardId: number }) {
  const remove = useAdminDeleteBoard(boardId)
  const leave = useLeavePost()
  return (
    <DeleteButton
      kind="boards"
      id={boardId}
      onGone={() => leave('이미 지워진 글입니다.')}
      what="글"
      label="관리자 삭제"
      ask={null}
      remove={() => remove.mutateAsync()}
      onRemoved={() => leave('글을 지웠습니다.')}
    />
  )
}

/** 관리자용 비회원 작성 IP (#215). 눌렀을 때만 요청한다 */
function GuestIp({ kind, id }: { kind: 'boards' | 'comments'; id: number }) {
  const [open, setOpen] = useState(false)
  const { data, error } = useGuestIp(kind, id, open)

  if (!open) {
    return (
      <button type="button" className={textButtonClass} onClick={() => setOpen(true)}>
        작성 IP 보기
      </button>
    )
  }
  if (error) return <LoadError error={error} small />
  if (!data) return <span className="py-1 text-sm text-dim">불러오는 중…</span>
  return (
    <span role="status" className="py-1 text-sm">
      {data.ip ? `작성 IP ${data.ip}` : '작성 IP는 3개월이 지나 지웠습니다.'}
    </span>
  )
}

/** 댓글과 답글 (#259). 오래된 순이라 쓰기 칸이 목록 아래에 있고, 댓글을 쓰면 새 댓글이 있는 마지막 쪽으로 간다 */
function Comments({ boardId, count }: { boardId: number; count: number }) {
  const [page, setPage] = useState(0)
  const { data, error, isPlaceholderData } = useComments(boardId, page)
  /** 답글 쓰기 칸이 열린 댓글이나 답글. 한 번에 하나만 연다 */
  const [replyTo, setReplyTo] = useState<number | null>(null)
  /** "답글 쓰기"를 누른 댓글이나 답글의 번호 → 쓰던 답글. 다른 칸을 열거나 쪽을 넘겨도 남겨 둔다 */
  const [drafts, setDrafts] = useState<Record<number, string | undefined>>({})
  /** 고치는 중인 댓글이나 답글의 번호 → 고치던 글 (#344). 쪽을 넘기거나 새 댓글을 써도 남겨 둔다 */
  const [edits, setEdits] = useState<Record<number, CommentDraft | undefined>>({})
  const focus = useFocusOnce()
  /** 비회원 닉네임은 이 글을 보는 동안 모든 쓰기 칸이 함께 쓴다. 비밀번호는 칸마다 넣고 기억하지 않는다 */
  const [nickname, setNickname] = useState('')
  const notify = useNotify()

  // 새 댓글이 화면에 그려지면 보이는 곳까지 옮긴다
  const added = useRef<number>(undefined)
  useEffect(() => {
    const element = added.current && document.getElementById(`comment-${added.current}`)
    if (!element) return
    added.current = undefined
    element.scrollIntoView({ block: 'nearest' })
  }, [data])

  // 쪽의 마지막 댓글을 지웠거나 그사이 줄었으면 마지막 쪽으로
  if (data && !isPlaceholderData && data.content.length === 0 && page > 0) setPage(Math.max(data.totalPages - 1, 0))

  const setDraft = (id: number, text?: string) => setDrafts((old) => ({ ...old, [id]: text }))
  /** 칸이 사라져도 키보드 위치를 잃지 않게 누른 버튼으로 돌아간다. 올리는 동안 다른 곳으로 옮겨 갔으면 그대로 둔다 */
  const stillAt = (id: number) => {
    const active = document.activeElement
    return active === document.body || document.getElementById(`comment-${id}`)?.contains(active)
  }
  const closeReply = (id: number) => {
    setDraft(id, undefined)
    setReplyTo((open) => (open === id ? null : open))
    if (stillAt(id)) document.getElementById(`reply-to-${id}`)?.focus()
  }

  /** 고치기 칸을 여닫는 것 (#344). 칸이 열리면 수정 버튼은 사라지고, 닫으면 다시 나타나 초점을 받는다 */
  const editOf = ({ commentId: id, content }: Comment): CommentEdit => {
    const set = (draft?: CommentDraft) => setEdits((old) => ({ ...old, [id]: draft }))
    const draft = edits[id]
    return {
      draft,
      open: (guestPassword) => {
        focus.aim(`field-${id}`)
        set({ content, guestPassword })
      },
      change: (text) => set({ ...draft, content: text }),
      close: () => {
        if (stillAt(id)) focus.aim(`button-${id}`)
        set(undefined)
      },
      fieldRef: focus.take(`field-${id}`),
      buttonRef: focus.take(`button-${id}`),
    }
  }

  /** 답글 쓰기 버튼과 칸. 답글에 다는 답글도 같은 댓글(parentId) 아래에 나란히 달리고, 누구에게 하는 말인지 @닉네임으로 시작한다 (#334) */
  const replyTools = (target: Comment, parentId: number) => {
    const id = target.commentId
    // 탈퇴한 회원에게는 넣지 않는다. 공백은 닉네임에 쓸 수 없어 "탈퇴한 회원"에만 있다
    const mention = id !== parentId && !target.nickname.includes(' ') ? `@${target.nickname} ` : ''
    const draft = drafts[id] ?? mention
    const written = !!draft.trim() && draft.trim() !== mention.trim()
    const open = replyTo === id
    return (
      <>
        <button
          type="button"
          id={`reply-to-${id}`}
          aria-expanded={open}
          onClick={() => setReplyTo(open ? null : id)}
          className={`${textButtonClass} font-semibold`}
        >
          {written && !open ? '쓰던 답글 이어 쓰기' : '답글 쓰기'}
        </button>
        {open && (
          <CommentForm
            boardId={boardId}
            parentId={parentId}
            content={draft}
            written={written}
            onContent={(text) => setDraft(id, text)}
            nickname={nickname}
            onNickname={setNickname}
            onAdded={() => {
              closeReply(id)
              notify('답글을 올렸습니다.', { quiet: true })
            }}
            onCancel={() => closeReply(id)}
          />
        )}
      </>
    )
  }

  return (
    <section className="space-y-7">
      <div>
        <h2 id="comments" tabIndex={-1} className="mb-3.5 text-xl font-semibold tabular-nums outline-none">
          댓글 {count}
        </h2>
        {error ? (
          <LoadError error={error} small />
        ) : !data ? (
          <p className="min-h-100 text-dim">불러오는 중…</p>
        ) : data.totalElements === 0 ? (
          <p className="border-t pt-4 text-dim">아직 댓글이 없습니다.</p>
        ) : (
          <ul aria-label="댓글" className="divide-y border-t">
            {data.content.map((comment) => (
              <li key={comment.commentId} id={`comment-${comment.commentId}`} className="space-y-2 py-4">
                {comment.deleted ? (
                  <p className="text-dim">삭제된 댓글입니다</p>
                ) : (
                  <>
                    <CommentBody boardId={boardId} comment={comment} what="댓글" edit={editOf(comment)} />
                    {replyTools(comment, comment.commentId)}
                  </>
                )}
                {comment.replies.length > 0 && (
                  <ul aria-label="답글" className="ml-5 space-y-2 pt-2.5 md:ml-12">
                    {comment.replies.map((reply) => (
                      <li key={reply.commentId} id={`comment-${reply.commentId}`} className="space-y-1 rounded-xl bg-panel px-5 py-3.5">
                        <CommentBody boardId={boardId} comment={reply} what="답글" edit={editOf(reply)} />
                        {/* 지운 댓글에는 답글을 더 달 수 없다 */}
                        {!comment.deleted && replyTools(reply, comment.commentId)}
                      </li>
                    ))}
                  </ul>
                )}
              </li>
            ))}
          </ul>
        )}
        {data && (
          <div className="mt-4">
            <Pagination
              page={data}
              onChange={(next) => {
                setReplyTo(null)
                setPage(next)
              }}
            />
          </div>
        )}
      </div>
      {/* 목록이 늦게 와도 쓰기 칸이 밀려 내려가지 않게, 목록을 받은 뒤에 그린다 */}
      {(data || error) && (
        <NewComment
          boardId={boardId}
          nickname={nickname}
          onNickname={setNickname}
          onAdded={(created) => {
            added.current = created.commentId
            setPage(created.page)
            notify('댓글을 올렸습니다.', { quiet: true })
          }}
        />
      )}
    </section>
  )
}

/** 답글 맨 앞의 @닉네임. 글자는 서버의 NicknamePolicy와 같다 */
const MENTION = /^@[가-힣\w]+/

/** 댓글 하나의 고치기. draft가 있으면 고치는 중이다 */
type CommentEdit = {
  draft?: CommentDraft
  open: (guestPassword?: string) => void
  change: (content: string) => void
  close: () => void
  fieldRef: (element: HTMLElement | null) => void
  buttonRef: (element: HTMLElement | null) => void
}

/** 작성자, 시간, 수정, 삭제, 신고, 내용. 댓글과 답글이 같다 */
function CommentBody({ boardId, comment, what, edit }: { boardId: number; comment: Comment; what: '댓글' | '답글'; edit: CommentEdit }) {
  const { data: me } = useMe({ keepFresh: true })
  const remove = useDeleteComment(boardId)
  const adminRemove = useAdminDeleteComment(boardId)
  const changed = useCommentChanged(boardId)
  const notify = useNotify()
  const { commentId } = comment
  const mention = what === '답글' ? (MENTION.exec(comment.content)?.[0] ?? '') : ''
  /** 누른 버튼이 댓글과 함께 사라지므로 키보드 위치를 댓글 제목으로 옮긴다. 그사이 다른 칸에 쓰고 있으면 그대로 둔다 */
  const removed = (message: string) => {
    notify(message)
    if (!isTyping(document.getElementById(`comment-${commentId}`))) document.getElementById('comments')?.focus({ preventScroll: true })
  }
  const target = {
    kind: 'comments',
    id: commentId,
    what,
    onRemoved: () => removed(`${what}을 지웠습니다.`),
    onGone: () => changed(-1).then(() => removed(`이미 지워진 ${what}입니다.`)),
  } as const
  return (
    <>
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-dim">
        <span className="text-[15px] font-semibold text-ink">
          <WriterName nickname={comment.nickname} guest={comment.guest} />
        </span>
        {comment.postWriter && <span className="font-semibold text-accent">글쓴이</span>}
        <WrittenTime createdAt={comment.createdAt} updatedAt={comment.updatedAt} />
        <div className="ml-auto flex flex-wrap items-center gap-x-4 gap-y-1">
          {comment.mine || (comment.guest && me?.role !== 'ADMIN') ? (
            // 내 댓글, 또는 누구에게나 보이는 비회원 댓글의 수정과 삭제 (댓글 비밀번호, #230)
            <>
              {!edit.draft &&
                (comment.guest ? (
                  <GuestEditButton {...target} buttonRef={edit.buttonRef} onChecked={edit.open} />
                ) : (
                  <button ref={edit.buttonRef} type="button" className={textButtonClass} onClick={() => edit.open()}>
                    수정
                  </button>
                ))}
              <DeleteButton
                {...target}
                ask={comment.guest ? 'guest' : 'account'}
                remove={(password) => remove.mutateAsync({ commentId, password })}
              />
            </>
          ) : (
            me?.role === 'ADMIN' && (
              <>
                <DeleteButton
                  {...target}
                  label="관리자 삭제"
                  ask={null}
                  remove={() => adminRemove.mutateAsync(commentId)}
                />
                {comment.guest && <GuestIp kind="comments" id={comment.commentId} />}
              </>
            )
          )}
          {!comment.mine && me?.role !== 'ADMIN' && (
            <ReportButton
              kind="comments"
              id={commentId}
              what={what}
              onGone={target.onGone}
              label={`${comment.nickname} ${what} 신고`}
              className={textButtonClass}
            >
              신고
            </ReportButton>
          )}
        </div>
      </div>
      {edit.draft ? (
        <CommentEditForm
          boardId={boardId}
          commentId={commentId}
          what={what}
          saved={comment.content}
          draft={edit.draft}
          fieldRef={edit.fieldRef}
          onContent={edit.change}
          onSaved={() => {
            edit.close()
            notify(`${what}을 고쳤습니다.`, { quiet: true })
          }}
          onGone={target.onGone}
          onCancel={edit.close}
        />
      ) : (
        <p className="break-keep whitespace-pre-wrap wrap-anywhere">
          {mention && <span className="font-semibold text-accent">{mention}</span>}
          {comment.content.slice(mention.length)}
        </p>
      )}
    </>
  )
}

type WriteProps = { boardId: number; nickname: string; onNickname: (nickname: string) => void; onAdded: (created: CreatedComment) => void }

/** 목록 아래의 댓글 쓰기 */
function NewComment(props: WriteProps) {
  const [content, setContent] = useState('')
  return (
    <div className="border-t pt-6">
      <CommentForm
        {...props}
        content={content}
        written={!!content.trim()}
        onContent={setContent}
        onAdded={(created) => {
          setContent('')
          props.onAdded(created)
        }}
      />
    </div>
  )
}

/** 받침이 있으면 "으로", 없거나 ㄹ이면 "로". 영문과 숫자로 끝나면 읽는 소리를 알 수 없어 둘 다 쓴다 */
function withRo(name: string) {
  const code = name.charCodeAt(name.length - 1) - 0xac00
  if (!(code >= 0 && code < 11172)) return `${name}(으)로`
  return `${name}${code % 28 === 0 || code % 28 === 8 ? '로' : '으로'}`
}

/**
 * 댓글과 답글(parentId) 쓰기. 로그인하지 않았으면 닉네임·비밀번호로 쓴다 (#230).
 * 회원인지는 me를 처음 받았을 때 정하고, 쓰는 동안 로그인이 풀려도 비회원 칸으로 바꾸지 않는다 (401이면 로그인 안내 #226)
 */
function CommentForm({
  boardId,
  parentId,
  content,
  written,
  onContent,
  nickname,
  onNickname,
  onAdded,
  onCancel,
}: WriteProps & {
  parentId?: number
  content: string
  /** 올릴 말이 있는지. 미리 넣은 @닉네임뿐이면 아니다 */
  written: boolean
  onContent: (content: string) => void
  onCancel?: () => void
}) {
  const { data: me } = useMe({ keepFresh: true })
  const add = useAddComment(boardId)
  const [asGuest, setAsGuest] = useState<boolean>()
  const [password, setPassword] = useState('')
  const what = parentId ? '답글' : '댓글'

  /** 답글 칸은 열리자마자 비어 있는 첫 칸에 커서를 둔다 */
  const focusFirst = useCallback(
    (form: HTMLFormElement | null) => {
      if (!form || !parentId) return
      const area = form.querySelector('textarea')!
      area.setSelectionRange(area.value.length, area.value.length) // 미리 넣은 @닉네임이나 쓰던 말 뒤에서 이어 쓴다
      const fields = [...form.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>('input, textarea')]
      ;(fields.find((field) => !field.value) ?? fields.at(-1))?.focus()
    },
    [parentId],
  )

  if (me && asGuest === undefined) setAsGuest(!isLoggedIn(me))
  if (asGuest === undefined) return null
  return (
    <form
      ref={focusFirst}
      aria-label={`${what} 쓰기`}
      onSubmit={(e) => {
        e.preventDefault()
        const input = { content: content.trim(), parentId, ...(asGuest && { guestNickname: nickname.trim(), guestPassword: password }) }
        // mutate의 onSuccess는 올리는 동안 이 칸을 닫으면 불리지 않아, 이미 올린 답글이 쓰던 내용으로 남는다. 실패는 add.error로 보여 준다
        add.mutateAsync(input).then(
          (created) => {
            setPassword('')
            onAdded(created)
          },
          () => {},
        )
      }}
      className={`space-y-3 ${parentId ? 'pt-2' : ''}`}
    >
      {asGuest && (
        <GuestFields
          what={what}
          value={{ guestNickname: nickname, guestPassword: password }}
          onChange={({ guestNickname, guestPassword }) => {
            onNickname(guestNickname)
            setPassword(guestPassword)
          }}
        />
      )}
      <label className="block space-y-1">
        {asGuest ? <span className={labelClass}>{what}</span> : <span className="text-[15px] font-semibold">{`${me?.nickname ? `${withRo(me.nickname)} ` : ''}${what} 쓰기`}</span>}
        <textarea
          required
          maxLength={225}
          rows={3}
          placeholder={`${what}을 입력하세요`}
          value={content}
          onChange={(e) => {
            add.reset()
            onContent(e.target.value)
          }}
          className={`${inputClass} block w-full`}
        />
      </label>
      {add.error && <Notice kind="error">{add.error.message}</Notice>}
      <div className="flex items-center justify-end gap-2">
        <span className="mr-auto text-sm tabular-nums text-dim">{content.length} / 225</span>
        {onCancel && (
          <button type="button" onClick={onCancel} className={`${outlineButtonClass} border-transparent text-dim`}>
            취소
          </button>
        )}
        {/* 파란 버튼은 아래의 댓글 쓰기 하나만 (ADR 0025) */}
        <button type="submit" disabled={add.isPending || !written} className={parentId ? outlineButtonClass : buttonClass}>
          {parentId ? '답글 올리기' : '댓글 쓰기'}
        </button>
      </div>
    </form>
  )
}
