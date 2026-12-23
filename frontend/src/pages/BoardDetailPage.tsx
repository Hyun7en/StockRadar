import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import {
  formatDateTime,
  useAddComment,
  useAdminDeleteBoard,
  useAdminDeleteComment,
  useBoard,
  useComments,
  useDeleteBoard,
  useDeleteComment,
  useGuestIp,
  type Board,
} from '../api/boards'
import { useProfile } from '../api/members'
import { buttonClass, dangerButtonClass, inputClass, Notice, smallOutlineButtonClass } from '../components/form'
import { GuestFields, WriterName, type GuestInfo } from '../components/guest'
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

  if (isPending) return <p className="text-silk-dim">불러오는 중…</p>
  if (error) {
    return (
      <div className="space-y-3">
        <Notice kind="error">{error.message}</Notice>
        <BackToList />
      </div>
    )
  }

  return (
    <article className="space-y-8">
      <header className="space-y-2 border-b pb-4">
        <h1 className="text-2xl font-semibold tracking-tight">{board.boardTitle}</h1>
        <p className="flex flex-wrap gap-x-4 text-sm text-silk-dim">
          <span>
            <WriterName nickname={board.nickname} guest={board.guest} />
          </span>
          <span className="tabular-nums">
            {formatDateTime(board.createdAt)}
            {board.updatedAt && ` (수정 ${formatDateTime(board.updatedAt)})`}
          </span>
          <span>조회 {board.viewCount}</span>
        </p>
      </header>
      {/* 글은 텍스트로만 그린다 (HTML로 해석하지 않음) */}
      <div className="min-h-24 whitespace-pre-wrap break-words">{board.content}</div>
      <div className="flex flex-wrap items-start gap-2">
        <BackToList />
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
      <Comments boardId={boardId} count={board.commentCount} />
    </article>
  )
}

function BackToList() {
  return (
    <Link to="/boards" className={smallOutlineButtonClass}>
      목록
    </Link>
  )
}

/** 작성자의 수정·삭제. 비회원 글은 누구에게나 보이고 글 비밀번호로 확인한다 (#230) */
function OwnerActions({ board }: { board: Board }) {
  const remove = useDeleteBoard(board.boardId)
  const navigate = useNavigate()
  return (
    <>
      <Link to={`/boards/${board.boardId}/edit`} className={smallOutlineButtonClass}>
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
        className={dangerButtonClass}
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
      <button type="button" className={smallOutlineButtonClass} onClick={() => setOpen(true)}>
        작성 IP 보기
      </button>
    )
  }
  if (error) return <Notice kind="error">{error.message}</Notice>
  if (!data) return <span className="py-1 text-sm text-silk-dim">불러오는 중…</span>
  return (
    <span role="status" className="py-1 text-sm">
      {data.ip ? `작성 IP ${data.ip}` : '작성 IP는 3개월이 지나 지웠습니다.'}
    </span>
  )
}

function Comments({ boardId, count }: { boardId: number; count: number }) {
  const [page, setPage] = useState(0)
  const { data, error } = useComments(boardId, page)
  const remove = useDeleteComment(boardId)
  const adminRemove = useAdminDeleteComment(boardId)
  const { data: me } = useMe()
  // 페이지의 마지막 댓글을 지우면 빈 페이지가 되므로 앞 페이지로
  const afterRemove = () => data?.content.length === 1 && page > 0 && setPage(page - 1)

  return (
    <section className="space-y-4 border-t pt-6">
      <h2 className="font-semibold">댓글 {count}개</h2>
      <CommentForm boardId={boardId} onAdded={() => setPage(0)} />
      {error && <Notice kind="error">{error.message}</Notice>}
      {data?.totalElements === 0 && <p className="text-sm text-silk-dim">아직 댓글이 없습니다.</p>}
      {data && data.totalElements > 0 && (
        <>
          <ul className="divide-y border-y">
            {data.content.map((comment) => (
              <li key={comment.commentId} className="space-y-1 py-3">
                <p className="flex flex-wrap gap-x-4 text-sm text-silk-dim">
                  <span>
                    <WriterName nickname={comment.nickname} guest={comment.guest} />
                  </span>
                  <span className="tabular-nums">{formatDateTime(comment.createdAt)}</span>
                </p>
                <p className="whitespace-pre-wrap break-words">{comment.content}</p>
                {comment.mine || (comment.guest && me?.role !== 'ADMIN') ? (
                  // 내 댓글, 또는 누구에게나 보이는 비회원 댓글 삭제 (댓글 비밀번호, #230)
                  <PasswordConfirm
                    label="댓글 삭제"
                    check={comment.guest ? 'guest' : 'account'}
                    pending={remove.isPending}
                    error={remove.variables?.commentId === comment.commentId ? remove.error?.message : undefined}
                    onOpen={() => remove.reset()}
                    onConfirm={(password) => remove.mutate({ commentId: comment.commentId, password }, { onSuccess: afterRemove })}
                  />
                ) : (
                  me?.role === 'ADMIN' && (
                    <div className="flex flex-wrap items-start gap-2">
                      <PasswordConfirm
                        label="댓글 관리자 삭제"
                        button="관리자 삭제"
                        check="none"
                        pending={adminRemove.isPending}
                        error={adminRemove.variables === comment.commentId ? adminRemove.error?.message : undefined}
                        onOpen={() => adminRemove.reset()}
                        onConfirm={() => adminRemove.mutate(comment.commentId, { onSuccess: afterRemove })}
                      />
                      {comment.guest && <GuestIp kind="comments" id={comment.commentId} />}
                    </div>
                  )
                )}
              </li>
            ))}
          </ul>
          <Pagination page={data} onChange={setPage} />
        </>
      )}
    </section>
  )
}

/**
 * 댓글 쓰기. 로그인하지 않았으면 닉네임·비밀번호로 쓴다 (#230).
 * 회원인지는 me를 처음 받았을 때 정하고, 쓰는 동안 로그인이 풀려도 비회원 칸으로 바꾸지 않는다 (401이면 로그인 안내 #226)
 */
function CommentForm({ boardId, onAdded }: { boardId: number; onAdded: () => void }) {
  const { data: me } = useMe()
  const add = useAddComment(boardId)
  const [content, setContent] = useState('')
  const [asGuest, setAsGuest] = useState<boolean>()
  const [guestInfo, setGuestInfo] = useState<GuestInfo>({ guestNickname: '', guestPassword: '' })

  if (me && asGuest === undefined) setAsGuest(!isLoggedIn(me))
  if (asGuest === undefined) return null
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        const input = asGuest
          ? { content: content.trim(), guestNickname: guestInfo.guestNickname.trim(), guestPassword: guestInfo.guestPassword }
          : { content: content.trim() }
        add.mutate(input, {
          onSuccess: () => {
            setContent('')
            onAdded()
          },
        })
      }}
      className="space-y-2"
    >
      {asGuest && <GuestFields what="댓글" value={guestInfo} onChange={setGuestInfo} />}
      <textarea
        aria-label="댓글"
        placeholder="댓글을 입력하세요"
        required
        maxLength={225}
        rows={3}
        value={content}
        onChange={(e) => {
          add.reset()
          setContent(e.target.value)
        }}
        className={`${inputClass} w-full`}
      />
      <div className="flex items-center gap-3">
        <button type="submit" disabled={add.isPending || !content.trim()} className={buttonClass}>
          댓글 등록
        </button>
        {add.error && <Notice kind="error">{add.error.message}</Notice>}
      </div>
    </form>
  )
}
