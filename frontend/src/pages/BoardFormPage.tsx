import { useState } from 'react'
import { Link, Navigate, useLocation, useNavigate, useParams } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import { useBoard, useCreateBoard, useUpdateBoard, type BoardInput } from '../api/boards'
import { useProfile } from '../api/members'
import { buttonClass, Field, hintClass, inputClass, labelClass, linkClass, Notice, outlineButtonClass } from '../components/form'
import { GuestFields, type GuestInfo } from '../components/guest'
import NotFoundPage from './NotFoundPage'

/**
 * 글쓰기 (/boards/new). 로그인하지 않았으면 닉네임·비밀번호로 쓴다 (#230).
 * 회원인지는 화면을 열 때(WaitForMe가 me를 받은 뒤) 한 번 정한다. 쓰는 동안 로그인이 풀려도 비회원 칸으로 바꾸지 않는다:
 * 저장이 401이면 로그인 안내(#226)를 보고 새 탭에서 로그인한 뒤 회원으로 저장한다.
 */
export function BoardWritePage() {
  const { data: me } = useMe()
  const [asGuest] = useState(() => !isLoggedIn(me))
  const create = useCreateBoard()
  const { data: profile } = useProfile({ enabled: !asGuest })
  const navigate = useNavigate()
  return (
    <BoardForm
      heading="글쓰기"
      nickname={asGuest ? undefined : profile?.nickname}
      guest={asGuest ? 'write' : undefined}
      initial={{ boardTitle: '', content: '' }}
      pending={create.isPending}
      error={create.error?.message}
      cancelTo="/boards"
      onSubmit={(input) =>
        create.mutate(input, { onSuccess: ({ boardId }) => navigate(`/boards/${boardId}`, { replace: true }) })
      }
    />
  )
}

/** 글 수정 (/boards/:boardId/edit). 회원 글은 작성자만, 비회원 글은 누구나 글 비밀번호로 */
export function BoardEditPage() {
  const { boardId } = useParams()
  if (!boardId || !/^\d+$/.test(boardId)) return <NotFoundPage />
  return <BoardEdit boardId={Number(boardId)} />
}

function BoardEdit({ boardId }: { boardId: number }) {
  const { data: me } = useMe()
  const { pathname } = useLocation()
  const { data: board, isPending, error } = useBoard(boardId, { keepFresh: true })
  const update = useUpdateBoard(boardId)
  const navigate = useNavigate()

  if (isPending) return <p className="text-silk-dim">불러오는 중…</p>
  if (error) return <Notice kind="error">{error.message}</Notice>
  if (!board.guest) {
    // 회원 글은 로그인해야 고친다. 로그인 뒤 이 화면으로 돌아온다
    if (!isLoggedIn(me)) return <Navigate to="/login" state={{ from: pathname }} replace />
    if (!board.mine) return <Notice kind="error">작성자만 수정할 수 있습니다.</Notice>
  }

  return (
    <BoardForm
      heading="글 수정"
      guest={board.guest ? 'edit' : undefined}
      initial={{ boardTitle: board.boardTitle, content: board.content }}
      pending={update.isPending}
      error={update.error?.message}
      cancelTo={`/boards/${boardId}`}
      onSubmit={(input) => update.mutate(input, { onSuccess: () => navigate(`/boards/${boardId}`, { replace: true }) })}
    />
  )
}

function BoardForm({
  heading,
  nickname,
  guest,
  initial,
  pending,
  error,
  cancelTo,
  onSubmit,
}: {
  heading: string
  /** 새 글에 표시될 내 닉네임 */
  nickname?: string
  /** 비회원 글: write는 닉네임·비밀번호를 정하고, edit는 글 비밀번호로 확인한다 */
  guest?: 'write' | 'edit'
  initial: BoardInput
  pending: boolean
  error?: string
  cancelTo: string
  onSubmit: (input: BoardInput) => void
}) {
  const [input, setInput] = useState(initial)
  const [guestInfo, setGuestInfo] = useState<GuestInfo>({ guestNickname: '', guestPassword: '' })
  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-semibold tracking-tight">{heading}</h1>
      {nickname && (
        <p className="text-sm text-silk-dim">
          <strong>{nickname}</strong> 닉네임으로 올라갑니다.{' '}
          {/* 쓰던 글이 사라지지 않게 새 탭으로 연다. 돌아오면 바꾼 닉네임이 보인다 */}
          <Link to="/profile" target="_blank" className={`text-silk ${linkClass}`}>
            닉네임 바꾸기
          </Link>
        </p>
      )}
      <form
        onSubmit={(e) => {
          e.preventDefault()
          const fields = { boardTitle: input.boardTitle.trim(), content: input.content }
          if (guest === 'write') onSubmit({ ...fields, ...guestInfo, guestNickname: guestInfo.guestNickname.trim() })
          else if (guest === 'edit') onSubmit({ ...fields, guestPassword: guestInfo.guestPassword })
          else onSubmit(fields)
        }}
        className="space-y-4"
      >
        {guest === 'write' && <GuestFields what="글" value={guestInfo} onChange={setGuestInfo} />}
        <Field
          label="제목"
          required
          maxLength={100}
          value={input.boardTitle}
          onChange={(e) => setInput({ ...input, boardTitle: e.target.value })}
        />
        <label className="block space-y-1">
          <span className={labelClass}>내용</span>
          <textarea
            required
            maxLength={10000}
            rows={12}
            value={input.content}
            onChange={(e) => setInput({ ...input, content: e.target.value })}
            className={`${inputClass} w-full`}
          />
        </label>
        {guest === 'edit' && (
          <div className="space-y-1">
            <Field
              label="글 비밀번호"
              type="password"
              autoComplete="new-password"
              required
              value={guestInfo.guestPassword}
              onChange={(e) => setGuestInfo({ ...guestInfo, guestPassword: e.target.value })}
            />
            <p className={hintClass}>비회원 글입니다. 쓸 때 정한 비밀번호를 넣어야 저장됩니다. 링크는 넣을 수 없습니다.</p>
          </div>
        )}
        {error && <Notice kind="error">{error}</Notice>}
        <div className="flex gap-2">
          <button type="submit" disabled={pending} className={buttonClass}>
            저장
          </button>
          <Link to={cancelTo} className={outlineButtonClass}>
            취소
          </Link>
        </div>
      </form>
    </section>
  )
}
