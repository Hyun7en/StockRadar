import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import {
  CATEGORY_NAMES,
  useAddComment,
  useAdminDeleteBoard,
  useAdminDeleteComment,
  useBoard,
  useComments,
  useDeleteBoard,
  useDeleteComment,
  useGuestIp,
  useToggleLike,
  type Board,
  type Comment,
  type CreatedComment,
} from '../api/boards'
import { isLoginNeeded } from '../api/client'
import { useProfile } from '../api/members'
import { useProductModels } from '../api/products'
import { PostTime } from '../components/board'
import { CardTile } from '../components/CardArt'
import { buttonClass, dangerButtonClass, inputClass, labelClass, Notice, outlineButtonClass, smallOutlineButtonClass, textButtonClass } from '../components/form'
import { GuestFields, WriterName } from '../components/guest'
import { ModelPrice, ModelStock } from '../components/ModelSummary'
import { useNotify } from '../components/notify'
import Pagination from '../components/Pagination'
import NotFoundPage from './NotFoundPage'

export default function BoardDetailPage() {
  const { boardId } = useParams()
  if (!boardId || !/^\d+$/.test(boardId)) return <NotFoundPage />
  return <BoardDetail boardId={Number(boardId)} />
}

function BoardDetail({ boardId }: { boardId: number }) {
  const { data: board, isPending, error } = useBoard(boardId)
  const { data: me } = useMe()

  // 푸터가 화면 안에 보였다가 밀려나지 않게 한 화면 높이를 잡아 둔다
  if (isPending) return <p className="mx-auto min-h-screen max-w-190 text-dim">불러오는 중…</p>
  if (error) {
    return (
      <div className="mx-auto max-w-190 space-y-7">
        <BackToList />
        <Notice kind="error">{error.message}</Notice>
      </div>
    )
  }

  return (
    <article className="mx-auto max-w-190 space-y-7">
      <BackToList />
      <header className="space-y-2.5 border-b pb-5">
        <p className="text-[15px] text-dim">{CATEGORY_NAMES[board.category]}</p>
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em] break-keep wrap-anywhere">{board.boardTitle}</h1>
        <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm text-dim">
          <span>
            <WriterName nickname={board.nickname} guest={board.guest} />
          </span>
          <span>
            <PostTime value={board.createdAt} />
            {board.updatedAt && (
              <>
                {' '}
                (수정 <PostTime value={board.updatedAt} />)
              </>
            )}
          </span>
          <span className="tabular-nums">조회 {board.viewCount}</span>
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
      <div className="min-h-24 text-[17px] leading-[1.7] whitespace-pre-wrap wrap-anywhere">{board.content}</div>
      {board.model && <BoardModel slug={board.model} />}
      <div className="flex justify-center">
        <LikeButton board={board} />
      </div>
      <Comments boardId={boardId} count={board.commentCount} />
    </article>
  )
}

/** 추천 (#257). 내 글은 추천할 수 없어 수만 보인다. 폭은 수가 네 자리가 되어도 그대로다 */
function LikeButton({ board }: { board: Board }) {
  const { data: me } = useMe({ keepFresh: true })
  const toggle = useToggleLike(board.boardId)
  const notify = useNotify()
  const navigate = useNavigate()
  const { pathname } = useLocation()

  const label = (
    <>
      <svg width="18" height="18" viewBox="0 0 18 18" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinejoin="round" aria-hidden="true">
        <path d="M5.5 8L9 1.8C10.6 1.8 11.2 3 10.9 4.4L10.4 6.8H14.6C15.7 6.8 16.4 7.7 16.1 8.8L14.8 14C14.6 14.9 13.9 15.5 13 15.5H5.5M5.5 8H2V15.5H5.5M5.5 8V15.5" />
      </svg>
      추천 {board.likeCount}
    </>
  )
  if (board.mine) return <p className="flex min-h-11 items-center gap-2 text-[15px] tabular-nums text-dim">{label}</p>

  // 로그인하고 이 글로 돌아온다. 추천은 돌아와서 직접 누른다
  const goLogin = () => navigate('/login', { state: { from: pathname } })
  const onClick = () => {
    if (me && !isLoggedIn(me)) return goLogin()
    toggle().catch((e: Error) => (isLoginNeeded(e) ? goLogin() : notify(e.message)))
  }
  return (
    <button
      type="button"
      aria-pressed={board.liked}
      onClick={onClick}
      className={`${board.liked ? buttonClass : outlineButtonClass} min-w-32 gap-2 tabular-nums`}
    >
      {label}
    </button>
  )
}

/** 이 글의 모델 (#255). 지금 추적하지 않는 모델이거나 조회에 실패하면 그리지 않는다. 받는 동안에는 같은 높이를 둬서 댓글이 밀리지 않는다 */
function BoardModel({ slug }: { slug: string }) {
  const { data: models, isPending } = useProductModels()
  const model = models?.find((m) => m.slug === slug)
  const box = 'rounded-xl bg-panel h-28 sm:h-24'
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

/** 보던 말머리, 검색어, 쪽으로 돌아간다. 주소로 바로 들어왔으면 전체 목록으로 (#255) */
function BackToList() {
  const list = (useLocation().state as { list?: string } | null)?.list
  return (
    <Link to={list ?? '/boards'} className="block w-fit text-[15px] text-dim underline-offset-4 hover:underline">
      커뮤니티로 돌아가기
    </Link>
  )
}

/** 작성자의 수정·삭제. 비회원 글은 누구에게나 보이고 글 비밀번호로 확인한다 (#230) */
function OwnerActions({ board }: { board: Board }) {
  const remove = useDeleteBoard(board.boardId)
  const navigate = useNavigate()
  const { state } = useLocation()
  return (
    <>
      <Link to={`/boards/${board.boardId}/edit`} state={state} className={textButtonClass}>
        수정
      </Link>
      <PasswordConfirm
        label="게시글 삭제"
        check={board.guest ? 'guest' : 'account'}
        pending={remove.isPending}
        error={remove.error?.message}
        onOpen={() => remove.reset()}
        onConfirm={(password) => remove.mutate(password, { onSuccess: () => navigate('/boards', { replace: true }) })}
      />
    </>
  )
}

/** 관리자는 남의 글을 비밀번호 없이 한 번 더 묻고 지운다 (#205) */
function AdminDeleteBoard({ boardId }: { boardId: number }) {
  const remove = useAdminDeleteBoard(boardId)
  const navigate = useNavigate()
  return (
    <PasswordConfirm
      label="게시글 관리자 삭제"
      button="관리자 삭제"
      check="none"
      pending={remove.isPending}
      error={remove.error?.message}
      onOpen={() => remove.reset()}
      onConfirm={() => remove.mutate(undefined, { onSuccess: () => navigate('/boards', { replace: true }) })}
    />
  )
}

/**
 * 무엇으로 확인하는지.
 * account: 작성자의 계정 비밀번호. 비밀번호가 없는 소셜 회원에게는 삭제할지만 다시 묻는다 (#168)
 * guest: 비회원 글·댓글의 비밀번호. 누가 지우든(소셜 회원도) 항상 묻는다 (#230)
 * none: 삭제할지만 다시 묻는다 (관리자 삭제)
 */
type Check = 'account' | 'guest' | 'none'

/** 삭제 버튼을 누르면 확인 칸이 열린다 (서버가 비밀번호로 한 번 더 확인) */
function PasswordConfirm({
  label,
  button = '삭제',
  check,
  pending,
  error,
  onOpen,
  onConfirm,
}: {
  label: string
  button?: string
  check: Check
  pending: boolean
  error?: string
  onOpen: () => void
  onConfirm: (password: string | null) => void
}) {
  const [open, setOpen] = useState(false)

  if (!open) {
    return (
      <button
        type="button"
        className={textButtonClass}
        onClick={() => {
          onOpen()
          setOpen(true)
        }}
      >
        {button}
      </button>
    )
  }
  const form = { label, pending, error, onConfirm, onCancel: () => setOpen(false) }
  if (check === 'account') return <AccountConfirmForm {...form} />
  return <ConfirmForm {...form} ask={check === 'guest' ? 'guest' : null} />
}

type ConfirmFormProps = {
  label: string
  pending: boolean
  error?: string
  onConfirm: (password: string | null) => void
  onCancel: () => void
}

/** 계정 비밀번호가 있는지는 회원 정보로 안다. 비회원 글·댓글에는 쓰지 않는다 (비로그인이면 401) */
function AccountConfirmForm(props: ConfirmFormProps) {
  const { data: profile, isPending } = useProfile()
  if (isPending) return null
  // 회원 정보를 못 받았으면 비밀번호를 묻고, 판단은 서버에 맡긴다
  return <ConfirmForm {...props} ask={(profile?.hasPassword ?? true) ? 'account' : null} />
}

function ConfirmForm({
  label,
  ask,
  pending,
  error,
  onConfirm,
  onCancel,
}: ConfirmFormProps & {
  /** 묻는 비밀번호. null이면 삭제할지만 묻는다 */
  ask: 'account' | 'guest' | null
}) {
  const [password, setPassword] = useState('')
  return (
    <form
      aria-label={label}
      onSubmit={(e) => {
        e.preventDefault()
        onConfirm(ask ? password : null)
      }}
      className="space-y-1"
    >
      <div className="flex flex-wrap items-center gap-2">
        {ask ? (
          <input
            type="password"
            aria-label="비밀번호 확인"
            placeholder={ask === 'guest' ? '쓸 때 정한 비밀번호' : '비밀번호 확인'}
            // 비회원 글·댓글 비밀번호에 브라우저가 계정 비밀번호를 채우지 않게
            autoComplete={ask === 'guest' ? 'new-password' : undefined}
            required
            autoFocus
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className={`${inputClass} w-40 min-w-0 py-1 text-sm`}
          />
        ) : (
          <span className="text-sm">삭제할까요?</span>
        )}
        <button type="submit" disabled={pending} className={dangerButtonClass}>
          삭제 확인
        </button>
        <button type="button" className={smallOutlineButtonClass} onClick={onCancel}>
          취소
        </button>
      </div>
      {error && <Notice kind="error">{error}</Notice>}
    </form>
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
  if (error) return <Notice kind="error">{error.message}</Notice>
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
  /** 답글 쓰기 칸이 열린 댓글. 한 번에 하나만 연다 */
  const [replyTo, setReplyTo] = useState<number | null>(null)
  /** 댓글 번호 → 쓰던 답글. 다른 댓글의 칸을 열거나 쪽을 넘겨도 남겨 둔다 */
  const [drafts, setDrafts] = useState<Record<number, string>>({})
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

  const setDraft = (id: number, text: string) => setDrafts((old) => ({ ...old, [id]: text }))
  /** 칸이 사라져도 키보드 위치를 잃지 않게 누른 버튼으로 돌아간다. 올리는 동안 다른 곳으로 옮겨 갔으면 그대로 둔다 */
  const closeReply = (id: number) => {
    setDraft(id, '')
    setReplyTo((open) => (open === id ? null : open))
    const active = document.activeElement
    if (active === document.body || document.getElementById(`comment-${id}`)?.contains(active)) {
      document.getElementById(`reply-to-${id}`)?.focus()
    }
  }

  return (
    <section className="space-y-7">
      <div>
        <h2 className="mb-3.5 text-xl font-semibold tabular-nums">댓글 {count}</h2>
        {error ? (
          <Notice kind="error">{error.message}</Notice>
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
                    <CommentBody boardId={boardId} comment={comment} />
                    <button
                      type="button"
                      id={`reply-to-${comment.commentId}`}
                      aria-expanded={replyTo === comment.commentId}
                      onClick={() => setReplyTo(replyTo === comment.commentId ? null : comment.commentId)}
                      className={`${textButtonClass} font-semibold`}
                    >
                      {drafts[comment.commentId]?.trim() && replyTo !== comment.commentId ? '쓰던 답글 이어 쓰기' : '답글 쓰기'}
                    </button>
                    {replyTo === comment.commentId && (
                      <CommentForm
                        boardId={boardId}
                        parentId={comment.commentId}
                        content={drafts[comment.commentId] ?? ''}
                        onContent={(text) => setDraft(comment.commentId, text)}
                        nickname={nickname}
                        onNickname={setNickname}
                        onAdded={() => {
                          closeReply(comment.commentId)
                          notify('답글을 올렸습니다.', { quiet: true })
                        }}
                        onCancel={() => closeReply(comment.commentId)}
                      />
                    )}
                  </>
                )}
                {comment.replies.length > 0 && (
                  <ul aria-label="답글" className="ml-5 space-y-2 pt-1 md:ml-12">
                    {comment.replies.map((reply) => (
                      <li key={reply.commentId} className="space-y-1 rounded-xl bg-panel px-5 py-3.5">
                        <CommentBody boardId={boardId} comment={reply} />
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

/** 작성자, 시간, 삭제, 내용. 댓글과 답글이 같다 */
function CommentBody({ boardId, comment }: { boardId: number; comment: Comment }) {
  const { data: me } = useMe({ keepFresh: true })
  const remove = useDeleteComment(boardId)
  const adminRemove = useAdminDeleteComment(boardId)
  return (
    <>
      <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-dim">
        <span className="text-[15px] font-semibold text-ink">
          <WriterName nickname={comment.nickname} guest={comment.guest} />
        </span>
        <PostTime value={comment.createdAt} />
        <div className="ml-auto flex flex-wrap items-center gap-x-4 gap-y-1">
          {comment.mine || (comment.guest && me?.role !== 'ADMIN') ? (
            // 내 댓글, 또는 누구에게나 보이는 비회원 댓글 삭제 (댓글 비밀번호, #230)
            <PasswordConfirm
              label="댓글 삭제"
              check={comment.guest ? 'guest' : 'account'}
              pending={remove.isPending}
              error={remove.error?.message}
              onOpen={() => remove.reset()}
              onConfirm={(password) => remove.mutate({ commentId: comment.commentId, password })}
            />
          ) : (
            me?.role === 'ADMIN' && (
              <>
                <PasswordConfirm
                  label="댓글 관리자 삭제"
                  button="관리자 삭제"
                  check="none"
                  pending={adminRemove.isPending}
                  error={adminRemove.error?.message}
                  onOpen={() => adminRemove.reset()}
                  onConfirm={() => adminRemove.mutate(comment.commentId)}
                />
                {comment.guest && <GuestIp kind="comments" id={comment.commentId} />}
              </>
            )
          )}
        </div>
      </div>
      <p className="whitespace-pre-wrap wrap-anywhere">{comment.content}</p>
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
        onContent={setContent}
        onAdded={(created) => {
          setContent('')
          props.onAdded(created)
        }}
      />
    </div>
  )
}

/**
 * 댓글과 답글(parentId) 쓰기. 로그인하지 않았으면 닉네임·비밀번호로 쓴다 (#230).
 * 회원인지는 me를 처음 받았을 때 정하고, 쓰는 동안 로그인이 풀려도 비회원 칸으로 바꾸지 않는다 (401이면 로그인 안내 #226)
 */
function CommentForm({
  boardId,
  parentId,
  content,
  onContent,
  nickname,
  onNickname,
  onAdded,
  onCancel,
}: WriteProps & { parentId?: number; content: string; onContent: (content: string) => void; onCancel?: () => void }) {
  const { data: me } = useMe({ keepFresh: true })
  const add = useAddComment(boardId)
  const [asGuest, setAsGuest] = useState<boolean>()
  const [password, setPassword] = useState('')
  const what = parentId ? '답글' : '댓글'

  /** 답글 칸은 열리자마자 비어 있는 첫 칸에 커서를 둔다 */
  const focusFirst = useCallback(
    (form: HTMLFormElement | null) => {
      if (!form || !parentId) return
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
        <span className={labelClass}>{what}</span>
        <textarea
          required
          maxLength={225}
          rows={3}
          value={content}
          onChange={(e) => {
            add.reset()
            onContent(e.target.value)
          }}
          className={`${inputClass} block w-full`}
        />
      </label>
      {add.error && <Notice kind="error">{add.error.message}</Notice>}
      <div className="flex justify-end gap-2">
        {onCancel && (
          <button type="button" onClick={onCancel} className={`${outlineButtonClass} border-transparent text-dim`}>
            취소
          </button>
        )}
        {/* 파란 버튼은 아래의 댓글 쓰기 하나만 (ADR 0025) */}
        <button type="submit" disabled={add.isPending || !content.trim()} className={parentId ? outlineButtonClass : buttonClass}>
          {parentId ? '답글 올리기' : '댓글 쓰기'}
        </button>
      </div>
    </form>
  )
}
