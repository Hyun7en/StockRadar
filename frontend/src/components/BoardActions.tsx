import { useQueryClient } from '@tanstack/react-query'
import { useLocation, useNavigate } from 'react-router'
import { useAdminDeleteBoard, useDeleteBoard, type Board } from '../api/boards'
import { outlineButtonClass } from './form'
import { useListPath } from './listPath'
import { useNotify } from './notify'
import ReportButton from './ReportButton'
import { DeleteButton, EditBoard } from './WriteConfirm'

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
export function OwnerActions({ board }: { board: Board }) {
  const remove = useDeleteBoard(board.boardId)
  const leave = useLeavePost()
  const { state } = useLocation()
  const target = { kind: 'boards', id: board.boardId, onGone: () => leave('이미 지워진 글입니다.') } as const
  return (
    <>
      <EditBoard boardId={board.boardId} guest={board.guest} state={state} onGone={target.onGone} />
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
export function AdminDeleteBoard({ boardId }: { boardId: number }) {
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

/** 글 신고 (#265). 내 글에는 없고, 관리자는 신고하지 않고 바로 지운다 */
export function ReportBoard({ boardId }: { boardId: number }) {
  const leave = useLeavePost()
  return (
    <ReportButton kind="boards" id={boardId} what="글" onGone={() => leave('이미 지워진 글입니다.')} className={outlineButtonClass}>
      신고
    </ReportButton>
  )
}
