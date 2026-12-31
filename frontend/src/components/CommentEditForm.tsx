import type { Ref } from 'react'
import { useEditComment } from '../api/boards'
import { isAlreadyDone } from '../api/client'
import { inputClass, Notice, outlineButtonClass } from './form'

/** 고치던 댓글. 확인 창에서 맞은 비밀번호(비회원 댓글이면 댓글 비밀번호, 내 댓글이면 계정 비밀번호 #364)는 화면의 메모리에만 둔다 */
export type CommentDraft = { content: string; guestPassword?: string; accountPassword?: string }

/** 고치기를 연 때의 내용. password는 묻지 않았으면 null */
export function startDraft(content: string, guest: boolean, password: string | null): CommentDraft {
  if (password === null) return { content }
  return guest ? { content, guestPassword: password } : { content, accountPassword: password }
}

/** 댓글이나 답글을 그 자리에서 고치는 칸 (#344). 고치던 글은 부른 쪽이 들고 있어, 저장하지 못하거나 목록을 다시 받아도 남는다 */
export default function CommentEditForm({ boardId, commentId, what, saved, draft, fieldRef, onContent, onSaved, onGone, onCancel }: {
  boardId: number
  commentId: number
  what: '댓글' | '답글'
  /** 지금 저장돼 있는 내용. 그대로면 저장할 것이 없다 */
  saved: string
  draft: CommentDraft
  fieldRef: Ref<HTMLTextAreaElement>
  onContent: (content: string) => void
  onSaved: () => void
  /** 그사이 지워졌을 때 */
  onGone: () => void
  onCancel: () => void
}) {
  const edit = useEditComment(boardId, commentId)
  const content = draft.content.trim()
  return (
    <form
      aria-label={`${what} 수정`}
      onSubmit={(e) => {
        e.preventDefault()
        // mutate의 onSuccess는 저장하는 동안 쪽을 넘기면 불리지 않는다. 다른 실패는 edit.error로 보여 준다
        edit.mutateAsync({ ...draft, content }).then(onSaved, (error) => isAlreadyDone(error) && onGone())
      }}
      className="space-y-3 pt-1"
    >
      <textarea
        ref={fieldRef}
        aria-label={`${what} 내용`}
        required
        maxLength={225}
        // 저장이 끝나면 칸이 닫히므로, 그사이 쓴 글이 사라지지 않게 막는다
        readOnly={edit.isPending}
        rows={3}
        value={draft.content}
        onChange={(e) => {
          edit.reset()
          onContent(e.target.value)
        }}
        className={`${inputClass} block w-full bg-page`}
      />
      {edit.error && !isAlreadyDone(edit.error) && <Notice kind="error">{edit.error.message}</Notice>}
      <div className="flex items-center justify-end gap-2">
        <span className="mr-auto text-sm tabular-nums text-dim">{draft.content.length} / 225</span>
        <button type="button" disabled={edit.isPending} onClick={onCancel} className={`${outlineButtonClass} border-transparent text-dim`}>
          취소
        </button>
        <button type="submit" disabled={edit.isPending || !content || content === saved} className={outlineButtonClass}>
          {edit.isPending ? '저장 중…' : '저장'}
        </button>
      </div>
    </form>
  )
}
