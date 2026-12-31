import { useEffect, useId, useState, type FormEvent } from 'react'
import { Link, Navigate, useSearchParams } from 'react-router'
import { formatPostTime } from '../api/boards'
import { ApiError, isAlreadyDone } from '../api/client'
import {
  categoryLabel,
  INQUIRY_CATEGORIES,
  useCancelInquiry,
  useEditInquiry,
  useMyInquiries,
  useMyInquirySummary,
  useReadAnswer,
  useRefreshMine,
  type MyInquiry,
} from '../api/inquiries'
import ConfirmDialog from '../components/ConfirmDialog'
import { buttonClass, chipClass, Field, inputClass, labelClass, Notice, outlineButtonClass, selectedChipClass, smallOutlineButtonClass } from '../components/form'
import MyList from '../components/MyList'
import NewAnswer, { NewAnswerDot } from '../components/NewAnswer'
import { useNotify } from '../components/notify'
import { usePageParam } from '../components/pageParam'

/** 서버의 제목과 내용 한도 (MyInquiryEditDto) */
const MAX_LENGTH = 255

/** 오늘이면 06:30, 다른 날이면 2026.12.30 06:30 */
const time = (value: string) => {
  const short = formatPostTime(value)
  return short.includes(':') ? short : `${short} ${value.slice(11, 16)}`
}

/** 내 문의 (/profile/inquiries?category=&page=, #342): 보낸 문의와 답변을 한 줄씩 접어 두고, 누르면 펼친다 */
export default function MyInquiriesPage() {
  const param = Number(useSearchParams()[0].get('category'))
  const category = param in INQUIRY_CATEGORIES ? param : undefined
  const list = useMyInquiries(usePageParam(), category)
  const { data: summary, isPending } = useMyInquirySummary()
  const empty = list.data?.totalElements === 0
  // 분류의 문의를 모두 취소했거나 주소에 없는 분류를 적었으면 전체로
  const toAll = empty && category !== undefined && !list.isPlaceholderData
  // 분류 단추가 나중에 나타나 목록을 밀거나, 다른 분류의 빈 목록이 잠깐 보이지 않게 기다린다
  const wait = isPending || (empty && (category !== undefined || list.isPlaceholderData))
  const categories = summary?.categories ?? []

  return (
    <>
      {toAll && <Navigate to={{ search: '' }} replace />}
      <MyList
        title="보낸 문의"
        action={
          <Link to="/inquiry/new" className={outlineButtonClass}>
            문의하기
          </Link>
        }
        filter={
          categories.length > 1 && (
            <nav aria-label="분류" className="flex flex-wrap gap-2">
              <Link to="?" aria-current={category ? undefined : 'page'} className={category ? chipClass : selectedChipClass}>
                전체
              </Link>
              {categories.map(({ category: id, newAnswers }) => (
                <Link key={id} to={`?category=${id}`} aria-current={id === category ? 'page' : undefined} className={`relative gap-1.5 ${id === category ? selectedChipClass : chipClass}`}>
                  {categoryLabel(id)}{' '}
                  {newAnswers > 0 && <NewAnswerDot className={id === category ? 'bg-page' : 'bg-accent'} />}
                </Link>
              ))}
            </nav>
          )
        }
        query={wait ? { ...list, data: undefined } : list}
        empty={{ text: '아직 보낸 문의가 없습니다.', to: '/inquiry/new', action: '문의하기' }}
        itemKey={(inquiry) => inquiry.inquiryId}
        Row={InquiryItem}
      />
    </>
  )
}

function InquiryItem({ item: inquiry, removed }: { item: MyInquiry; removed: () => void }) {
  const { inquiryId, answer, newAnswer } = inquiry
  const [open, setOpen] = useState(false)
  const bodyId = useId()
  const { mutate: read } = useReadAnswer()

  // 펼쳐 둔 사이에 온 답변도 읽은 것이다
  useEffect(() => {
    if (open && newAnswer) read(inquiryId)
  }, [open, newAnswer, read, inquiryId])

  return (
    <li className="break-keep wrap-anywhere">
      <button type="button" aria-expanded={open} aria-controls={bodyId} onClick={() => setOpen(!open)} className="flex w-full items-center justify-between gap-4 py-4 text-left">
        <span className="min-w-0">
          <span className="block text-[17px] font-semibold">{inquiry.title}</span>{' '}
          <span className="flex flex-wrap gap-x-3 text-sm text-dim tabular-nums">
            <span>{categoryLabel(inquiry.category)}</span>{' '}
            <span>{time(inquiry.createdAt)}</span>
          </span>
        </span>{' '}
        <span className="shrink-0 text-sm font-semibold text-dim">{newAnswer ? <NewAnswer /> : answer ? '답변 완료' : '답변 대기'}</span>
      </button>
      {/* 접어도 고치던 글이 남게 지우지 않고 감춘다 */}
      <div id={bodyId} hidden={!open} className="space-y-3 pb-5">
        {answer ? (
          <>
            <Content>{inquiry.content}</Content>
            <section aria-label="답변" className="space-y-1.5 rounded-xl bg-panel px-5 py-4">
              <h3 className="text-[15px] font-semibold">답변</h3>
              <Content>{answer.content}</Content>
              <p className="text-sm text-dim tabular-nums">
                {time(answer.answeredAt)}
                {answer.updatedAt && `, ${time(answer.updatedAt)}에 수정됨`}
              </p>
            </section>
          </>
        ) : (
          <WaitingInquiry inquiry={inquiry} removed={removed} />
        )}
      </div>
    </li>
  )
}

function Content({ children }: { children: string }) {
  return <p className="leading-[1.7] whitespace-pre-wrap">{children}</p>
}

/** 답변이 오기 전의 문의. 고치거나 취소할 수 있다 */
function WaitingInquiry({ inquiry, removed }: { inquiry: MyInquiry; removed: () => void }) {
  const [mode, setMode] = useState<'editing' | 'edited'>()
  const [asking, setAsking] = useState(false)
  const cancel = useCancelInquiry(inquiry.inquiryId)
  const refresh = useRefreshMine()
  const notify = useNotify()

  /** 그사이 답변이 왔거나 다른 창에서 취소했다. 목록을 다시 받아 지금 상태를 보여 준다 */
  const tooLate = (error: ApiError, what: string) =>
    refresh().then(() => {
      notify(error.status === 404 ? '이미 취소한 문의입니다.' : `그사이 답변이 와서 ${what} 수 없습니다.`)
      removed()
    })

  if (mode === 'editing') {
    return (
      <EditForm
        inquiry={inquiry}
        onClose={() => setMode('edited')}
        onSaved={() => {
          setMode('edited')
          notify('문의를 고쳤습니다.')
        }}
        onTooLate={(error) => tooLate(error, '고칠')}
      />
    )
  }
  return (
    <>
      <Content>{inquiry.content}</Content>
      {cancel.error && !isAlreadyDone(cancel.error) && <Notice kind="error">{cancel.error.message}</Notice>}
      <div className="flex gap-2">
        {/* 고치기를 마치면 칸이 사라지므로 키보드 위치를 이 버튼으로 돌려준다 */}
        <button type="button" autoFocus={mode === 'edited'} disabled={cancel.isPending} onClick={() => setMode('editing')} className={smallOutlineButtonClass}>
          고치기
        </button>
        <button type="button" aria-haspopup="dialog" disabled={cancel.isPending} onClick={() => setAsking(true)} className={smallOutlineButtonClass}>
          문의 취소
        </button>
      </div>
      <p className="text-sm text-dim">답변이 오기 전까지 고치거나 취소할 수 있습니다.</p>
      {asking && (
        <ConfirmDialog
          title="문의를 취소할까요?"
          message="취소하면 문의가 지워지고 답변을 받을 수 없습니다."
          confirmLabel="문의 취소"
          closeLabel="그대로 두기"
          onClose={() => setAsking(false)}
          onConfirm={() =>
            cancel.mutate(undefined, {
              onSuccess: () =>
                refresh().then(() => {
                  notify('문의를 취소했습니다.')
                  removed()
                }),
              onError: (error) => isAlreadyDone(error) && tooLate(error as ApiError, '취소할'),
            })
          }
        />
      )}
    </>
  )
}

function EditForm({ inquiry, onClose, onSaved, onTooLate }: {
  inquiry: MyInquiry
  onClose: () => void
  onSaved: () => void
  onTooLate: (error: ApiError) => void
}) {
  const [title, setTitle] = useState(inquiry.title)
  const [content, setContent] = useState(inquiry.content)
  const edit = useEditInquiry(inquiry.inquiryId)
  const save = (e: FormEvent) => {
    e.preventDefault()
    edit.mutate({ title: title.trim(), content }, { onSuccess: onSaved, onError: (error) => isAlreadyDone(error) && onTooLate(error as ApiError) })
  }
  return (
    <form aria-label="문의 고치기" onSubmit={save} className="max-w-160 space-y-3.5">
      <Field label="제목" autoFocus required maxLength={MAX_LENGTH} value={title} onChange={(e) => setTitle(e.target.value)} />
      <div className="space-y-1">
        <label className="block space-y-1">
          <span className={labelClass}>내용</span>
          <textarea required maxLength={MAX_LENGTH} rows={5} value={content} onChange={(e) => setContent(e.target.value)} className={`${inputClass} block w-full`} />
        </label>
        <p className="text-right text-sm text-dim tabular-nums">
          {content.length}/{MAX_LENGTH}
        </p>
      </div>
      {edit.error && !isAlreadyDone(edit.error) && <Notice kind="error">{edit.error.message}</Notice>}
      <div className="flex gap-2">
        <button type="submit" disabled={edit.isPending} className={buttonClass}>
          {edit.isPending ? '저장 중…' : '저장'}
        </button>
        <button type="button" disabled={edit.isPending} onClick={onClose} className={outlineButtonClass}>
          취소
        </button>
      </div>
    </form>
  )
}
