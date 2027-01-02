import { useCallback, useEffect, useRef, useState } from 'react'
import { isLoggedIn, useMe } from '../api/auth'
import { useAddComment, useAdminDeleteComment, useCommentChanged, useComments, useDeleteComment, type Comment, type CreatedComment } from '../api/boards'
import { writeErrorMessage } from '../api/client'
import { ro } from '../josa'
import { WrittenTime } from './board'
import CommentEditForm from './CommentEditForm'
import { useFocusOnce } from './focusOnce'
import { buttonClass, inputClass, labelClass, Notice, outlineButtonClass, textButtonClass } from './form'
import { GuestFields, WriterName } from './guest'
import GuestIp from './GuestIp'
import { LoadError } from './Guide'
import { useNotify } from './notify'
import Pagination from './Pagination'
import ReportButton from './ReportButton'
import { isTyping } from './typing'
import { DeleteButton, EditButton } from './WriteConfirm'
import { startDraft, type CommentDraft } from './writePassword'

/** 댓글과 답글 (#259). 오래된 순이라 쓰기 칸이 목록 아래에 있고, 댓글을 쓰면 새 댓글이 있는 마지막 쪽으로 간다 */
export default function Comments({ boardId, count }: { boardId: number; count: number }) {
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
  const editOf = ({ commentId: id, content, guest }: Comment): CommentEdit => {
    const set = (draft?: CommentDraft) => setEdits((old) => ({ ...old, [id]: draft }))
    const draft = edits[id]
    return {
      draft,
      open: (password) => {
        focus.aim(`field-${id}`)
        set(startDraft(content, guest, password))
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
  open: (password: string | null) => void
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
              {!edit.draft && <EditButton {...target} guest={comment.guest} buttonRef={edit.buttonRef} onChecked={edit.open} />}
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
        {asGuest ? <span className={labelClass}>{what}</span> : <span className="text-[15px] font-semibold">{`${me?.nickname ? `${me.nickname}${ro(me.nickname)} ` : ''}${what} 쓰기`}</span>}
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
      {add.error && <Notice kind="error">{writeErrorMessage(add.error)}</Notice>}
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
