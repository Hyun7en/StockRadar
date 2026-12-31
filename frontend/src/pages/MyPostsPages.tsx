import { useQueryClient } from '@tanstack/react-query'
import { useRef, useState } from 'react'
import { Link, useLocation } from 'react-router'
import { CATEGORY_NAMES, useCommentChanged, useDeleteBoard, useDeleteComment, useMyBoards, useMyComments, type MyBoard, type MyComment } from '../api/boards'
import { PostTime } from '../components/board'
import CommentEditForm from '../components/CommentEditForm'
import { useFocusOnce } from '../components/focusOnce'
import MyList from '../components/MyList'
import { useNotify } from '../components/notify'
import { usePageParam } from '../components/pageParam'
import { LikeCount } from '../components/PostIcons'
import { DeleteButton, EditBoard, EditButton } from '../components/WriteConfirm'
import { startDraft, type CommentDraft } from '../components/writePassword'

/** 메뉴가 위에 있을 때는 그 밑줄에 목록의 윗줄을 겹쳐 바로 아래에서 시작한다 */
const list = 'max-lg:-mt-7.25'
const row = 'flex flex-col gap-x-6 gap-y-3 py-4 sm:flex-row sm:items-center sm:justify-between'
const titleLink = 'text-[17px] font-semibold wrap-anywhere underline-offset-4 hover:underline'
const info = 'flex flex-wrap gap-x-3.5 text-sm text-dim'

/** 지금 보고 있는 목록의 주소. 글을 보거나 고친 뒤 이 쪽으로 돌아온다 */
const useHere = () => {
  const { pathname, search } = useLocation()
  return pathname + search
}

/** 내 글 (#263) */
export function MyPostsPage() {
  return (
    <div className={list}>
      <MyList
        title="내 글"
        query={useMyBoards(usePageParam())}
        empty={{ text: '아직 쓴 글이 없습니다.', to: '/boards/new', action: '글쓰기' }}
        itemKey={(board) => board.boardId}
        Row={PostItem}
      />
    </div>
  )
}

function PostItem({ item: board, removed }: { item: MyBoard; removed: () => void }) {
  const { boardId } = board
  const remove = useDeleteBoard(boardId)
  const client = useQueryClient()
  const notify = useNotify()
  const here = useHere()
  const done = (message: string) => {
    notify(message)
    removed()
  }
  const gone = () => client.invalidateQueries({ queryKey: ['boards'] }).then(() => done('이미 지워진 글입니다.'))
  return (
    <li className={row}>
      <div className="min-w-0">
        <Link to={`/boards/${boardId}`} state={{ list: here }} className={titleLink}>
          {board.boardTitle}
        </Link>
        <p className={info}>
          <span>{CATEGORY_NAMES[board.category]}</span>
          <PostTime value={board.createdAt} />
          <span className="tabular-nums">댓글 {board.commentCount}</span>
          {board.likeCount > 0 && <LikeCount count={board.likeCount} />}
        </p>
      </div>
      <div className="flex shrink-0 gap-x-4.5">
        <EditBoard boardId={boardId} guest={false} state={{ returnTo: here }} onGone={gone} />
        <DeleteButton
          kind="boards"
          id={boardId}
          what="글"
          ask="account"
          remove={remove.mutateAsync}
          onRemoved={() => done('글을 지웠습니다.')}
          onGone={gone}
        />
      </div>
    </li>
  )
}

/** 내 댓글과 답글 (#263). 누르면 원래 글로 간다 */
export function MyCommentsPage() {
  return (
    <div className={list}>
      <MyList
        title="내 댓글"
        query={useMyComments(usePageParam())}
        empty={{ text: '아직 쓴 댓글이 없습니다.', to: '/boards', action: '커뮤니티 보기' }}
        itemKey={(comment) => comment.commentId}
        Row={CommentItem}
      />
    </div>
  )
}

function CommentItem({ item: comment, removed }: { item: MyComment; removed: () => void }) {
  const { commentId, boardId } = comment
  const remove = useDeleteComment(boardId)
  const changed = useCommentChanged(boardId)
  const notify = useNotify()
  const here = useHere()
  /** 고치던 글. 있으면 고치는 중이다 (#344) */
  const [draft, setDraft] = useState<CommentDraft>()
  const focus = useFocusOnce()
  const line = useRef<HTMLLIElement>(null)
  /** 닫으면 수정 버튼이 다시 나타나 초점을 받는다. 저장하는 동안 다른 댓글로 옮겨 갔으면 그대로 둔다 */
  const close = () => {
    const active = document.activeElement
    if (active === document.body || line.current?.contains(active)) focus.aim('button')
    setDraft(undefined)
  }
  const gone = () => changed(-1).then(() => done('이미 지워진 댓글입니다.'))
  const done = (message: string) => {
    notify(message)
    removed()
  }
  return (
    <li ref={line} className={row}>
      <div className="min-w-0 flex-1">
        {draft === undefined ? (
          <Link to={`/boards/${boardId}`} state={{ list: here }} className={`${titleLink} line-clamp-3`}>
            {comment.content}
          </Link>
        ) : (
          <CommentEditForm
            boardId={boardId}
            commentId={commentId}
            what="댓글"
            saved={comment.content}
            draft={draft}
            fieldRef={focus.take('field')}
            onContent={(content) => setDraft({ ...draft, content })}
            onSaved={() => {
              close()
              notify('댓글을 고쳤습니다.', { quiet: true })
            }}
            onGone={gone}
            onCancel={close}
          />
        )}
        <p className={`${info} ${draft === undefined ? '' : 'mt-3'}`}>
          <span className="wrap-anywhere">{comment.boardTitle}</span>
          <PostTime value={comment.createdAt} />
        </p>
      </div>
      <div className="flex shrink-0 gap-x-4.5">
        {draft === undefined && (
          <EditButton
            kind="comments"
            id={commentId}
            guest={false}
            what="댓글"
            buttonRef={focus.take('button')}
            onGone={gone}
            onChecked={(password) => {
              focus.aim('field')
              setDraft(startDraft(comment.content, false, password))
            }}
          />
        )}
        <DeleteButton
          kind="comments"
          id={commentId}
          what="댓글"
          ask="account"
          remove={(password) => remove.mutateAsync({ commentId, password })}
          onRemoved={() => done('댓글을 지웠습니다.')}
          onGone={gone}
        />
      </div>
    </li>
  )
}
