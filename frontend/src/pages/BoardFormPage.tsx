import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useBoard, useCreateBoard, useUpdateBoard, type BoardInput } from '../api/boards'
import { useProfile } from '../api/members'
import { buttonClass, Field, Notice } from '../components/form'
import NotFoundPage from './NotFoundPage'

/** 글쓰기 (/boards/new) */
export function BoardWritePage() {
  const create = useCreateBoard()
  const { data: profile } = useProfile()
  const navigate = useNavigate()
  return (
    <BoardForm
      heading="글쓰기"
      nickname={profile?.nickname}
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

/** 글 수정 (/boards/:boardId/edit). 작성자만 */
export function BoardEditPage() {
  const { boardId } = useParams()
  if (!boardId || !/^\d+$/.test(boardId)) return <NotFoundPage />
  return <BoardEdit boardId={Number(boardId)} />
}

function BoardEdit({ boardId }: { boardId: number }) {
  const { data: board, isPending, error } = useBoard(boardId, { keepFresh: true })
  const update = useUpdateBoard(boardId)
  const navigate = useNavigate()

  if (isPending) return <p className="text-gray-500">불러오는 중…</p>
  if (error) return <Notice kind="error">{error.message}</Notice>
  if (!board.mine) return <Notice kind="error">작성자만 수정할 수 있습니다.</Notice>

  return (
    <BoardForm
      heading="글 수정"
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
  initial,
  pending,
  error,
  cancelTo,
  onSubmit,
}: {
  heading: string
  /** 새 글에 표시될 내 닉네임 */
  nickname?: string
  initial: BoardInput
  pending: boolean
  error?: string
  cancelTo: string
  onSubmit: (input: BoardInput) => void
}) {
  const [input, setInput] = useState(initial)
  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-bold">{heading}</h1>
      {nickname && (
        <p className="text-sm text-gray-600">
          <strong>{nickname}</strong> 닉네임으로 올라갑니다.{' '}
          {/* 쓰던 글이 사라지지 않게 새 탭으로 연다. 돌아오면 바꾼 닉네임이 보인다 */}
          <Link to="/profile" target="_blank" className="text-blue-600 hover:underline">
            닉네임 바꾸기
          </Link>
        </p>
      )}
      <form
        onSubmit={(e) => {
          e.preventDefault()
          onSubmit({ boardTitle: input.boardTitle.trim(), content: input.content })
        }}
        className="space-y-4"
      >
        <Field
          label="제목"
          required
          maxLength={100}
          value={input.boardTitle}
          onChange={(e) => setInput({ ...input, boardTitle: e.target.value })}
        />
        <label className="block space-y-1">
          <span className="text-sm font-medium">내용</span>
          <textarea
            required
            maxLength={10000}
            rows={12}
            value={input.content}
            onChange={(e) => setInput({ ...input, content: e.target.value })}
            className="w-full rounded border px-3 py-2"
          />
        </label>
        {error && <Notice kind="error">{error}</Notice>}
        <div className="flex gap-2">
          <button type="submit" disabled={pending} className={buttonClass}>
            저장
          </button>
          <Link to={cancelTo} className="rounded border px-4 py-2 hover:bg-gray-50">
            취소
          </Link>
        </div>
      </form>
    </section>
  )
}
