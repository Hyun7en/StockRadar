import { useState } from 'react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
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
  type Board,
} from '../api/boards'
import { useProfile } from '../api/members'
import { buttonClass, Notice } from '../components/form'
import Pagination from '../components/Pagination'
import NotFoundPage from './NotFoundPage'

const smallButton = 'whitespace-nowrap rounded border px-3 py-1 text-sm hover:bg-gray-50 disabled:opacity-50'
const dangerButton = 'whitespace-nowrap rounded border border-red-300 px-3 py-1 text-sm text-red-600 hover:bg-red-50 disabled:opacity-50'

export default function BoardDetailPage() {
  const { boardId } = useParams()
  if (!boardId || !/^\d+$/.test(boardId)) return <NotFoundPage />
  return <BoardDetail boardId={Number(boardId)} />
}

function BoardDetail({ boardId }: { boardId: number }) {
  const { data: board, isPending, error } = useBoard(boardId)
  const { data: me } = useMe()

  if (isPending) return <p className="text-gray-500">불러오는 중…</p>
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
        <h1 className="text-2xl font-bold">{board.boardTitle}</h1>
        <p className="text-sm text-gray-500">
          {board.nickname} · {formatDateTime(board.createdAt)}
          {board.updatedAt && ` (수정 ${formatDateTime(board.updatedAt)})`} · 조회 {board.viewCount}
        </p>
      </header>
      {/* 글은 텍스트로만 그린다 (HTML로 해석하지 않음) */}
      <div className="min-h-24 whitespace-pre-wrap break-words">{board.content}</div>
      <div className="flex flex-wrap items-start gap-2">
        <BackToList />
        {board.mine ? <OwnerActions board={board} /> : me?.role === 'ADMIN' && <AdminDeleteBoard boardId={board.boardId} />}
      </div>
      <Comments boardId={boardId} count={board.commentCount} />
    </article>
  )
}

function BackToList() {
  return (
    <Link to="/boards" className={smallButton}>
      목록
    </Link>
  )
}

function OwnerActions({ board }: { board: Board }) {
  const remove = useDeleteBoard(board.boardId)
  const navigate = useNavigate()
  return (
    <>
      <Link to={`/boards/${board.boardId}/edit`} className={smallButton}>
        수정
      </Link>
      <PasswordConfirm
        label="게시글 삭제"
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
      confirmOnly
      pending={remove.isPending}
      error={remove.error?.message}
      onOpen={() => remove.reset()}
      onConfirm={() => remove.mutate(undefined, { onSuccess: () => navigate('/boards', { replace: true }) })}
    />
  )
}

/** 삭제 버튼을 누르면 비밀번호 입력칸이 열린다 (서버가 비밀번호로 한 번 더 확인). 비밀번호가 없는 소셜 회원에게는 삭제할지만 다시 묻는다 (#168) */
function PasswordConfirm({
  label,
  button = '삭제',
  confirmOnly = false,
  pending,
  error,
  onOpen,
  onConfirm,
}: {
  label: string
  button?: string
  /** 비밀번호 없이 삭제할지만 다시 묻는다 (관리자 삭제) */
  confirmOnly?: boolean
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
        className={dangerButton}
        onClick={() => {
          onOpen()
          setOpen(true)
        }}
      >
        {button}
      </button>
    )
  }
  return (
    <ConfirmForm
      label={label}
      confirmOnly={confirmOnly}
      pending={pending}
      error={error}
      onConfirm={onConfirm}
      onCancel={() => setOpen(false)}
    />
  )
}

function ConfirmForm({
  label,
  confirmOnly,
  pending,
  error,
  onConfirm,
  onCancel,
}: {
  label: string
  confirmOnly: boolean
  pending: boolean
  error?: string
  onConfirm: (password: string | null) => void
  onCancel: () => void
}) {
  const { data: profile, isPending: profilePending } = useProfile()
  const [password, setPassword] = useState('')

  if (!confirmOnly && profilePending) return null
  // 회원 정보를 못 받았으면 비밀번호를 묻고, 판단은 서버에 맡긴다
  const askPassword = !confirmOnly && (profile?.hasPassword ?? true)
  return (
    <form
      aria-label={label}
      onSubmit={(e) => {
        e.preventDefault()
        onConfirm(askPassword ? password : null)
      }}
      className="space-y-1"
    >
      <div className="flex items-center gap-2">
        {askPassword ? (
          <input
            type="password"
            aria-label="비밀번호 확인"
            placeholder="비밀번호 확인"
            required
            autoFocus
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="min-w-0 rounded border px-2 py-1 text-sm"
          />
        ) : (
          <span className="text-sm">삭제할까요?</span>
        )}
        <button type="submit" disabled={pending} className={dangerButton}>
          삭제 확인
        </button>
        <button type="button" className={smallButton} onClick={onCancel}>
          취소
        </button>
      </div>
      {error && <Notice kind="error">{error}</Notice>}
    </form>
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
      {data?.totalElements === 0 && <p className="text-sm text-gray-500">아직 댓글이 없습니다.</p>}
      {data && data.totalElements > 0 && (
        <>
          <ul className="divide-y rounded border bg-white">
            {data.content.map((comment) => (
              <li key={comment.commentId} className="space-y-1 p-3">
                <p className="text-sm text-gray-500">
                  {comment.nickname} · {formatDateTime(comment.createdAt)}
                </p>
                <p className="whitespace-pre-wrap break-words">{comment.content}</p>
                {comment.mine ? (
                  <PasswordConfirm
                    label="댓글 삭제"
                    pending={remove.isPending}
                    error={remove.variables?.commentId === comment.commentId ? remove.error?.message : undefined}
                    onOpen={() => remove.reset()}
                    onConfirm={(password) => remove.mutate({ commentId: comment.commentId, password }, { onSuccess: afterRemove })}
                  />
                ) : (
                  me?.role === 'ADMIN' && (
                    <PasswordConfirm
                      label="댓글 관리자 삭제"
                      button="관리자 삭제"
                      confirmOnly
                      pending={adminRemove.isPending}
                      error={adminRemove.variables === comment.commentId ? adminRemove.error?.message : undefined}
                      onOpen={() => adminRemove.reset()}
                      onConfirm={() => adminRemove.mutate(comment.commentId, { onSuccess: afterRemove })}
                    />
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

function CommentForm({ boardId, onAdded }: { boardId: number; onAdded: () => void }) {
  const { data: me } = useMe()
  const { pathname } = useLocation()
  const add = useAddComment(boardId)
  const [content, setContent] = useState('')

  if (!me) return null
  if (!isLoggedIn(me)) {
    return (
      <p className="text-sm text-gray-600">
        댓글을 쓰려면{' '}
        <Link to="/login" state={{ from: pathname }} className="text-blue-600 hover:underline">
          로그인
        </Link>
        하세요.
      </p>
    )
  }
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        add.mutate(content.trim(), {
          onSuccess: () => {
            setContent('')
            onAdded()
          },
        })
      }}
      className="space-y-2"
    >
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
        className="w-full rounded border px-3 py-2"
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
