import { useEffect, useRef, useState } from 'react'
import { useParams } from 'react-router'
import { answerDrafts, type AnswerDraft } from '../answerDrafts'
import { formatDateTime } from '../api/boards'
import { isAlreadyDone } from '../api/client'
import { categoryLabel, useAdminInquiries, useAdminInquiry, useAnswering, useAnswerInquiry, type AdminInquiry } from '../api/inquiries'
import AdminSplit, { AdminRow } from '../components/AdminSplit'
import { focusDetail } from '../components/focusDetail'
import { buttonClass, inputClass, labelClass, Notice } from '../components/form'
import { LoadError } from '../components/Guide'
import NotFoundPage from './NotFoundPage'

const LIST = '/admin/inquiries'
/** 서버의 답변 제목과 내용 한도 (CustomerInquiryProcessingRequestDto) */
const MAX_LENGTH = 255

type Answered = { inquiry: AdminInquiry; mailSent: boolean }

/** 관리자: 답변할 문의와 답변 (/admin/inquiries, /admin/inquiries/:inquiryId) */
export default function AdminInquiriesPage() {
  const { inquiryId } = useParams()
  const { data, error } = useAdminInquiries()
  // 답변한 문의는 서버 목록에서 빠지지만, 화면을 떠날 때까지 줄을 남긴다
  const [answered, setAnswered] = useState<Answered[]>([])
  const detailRef = useRef<HTMLElement>(null)

  // 화면을 옮겨도 쓰던 답변은 남지만, 새로고침하거나 탭을 닫으면 사라지므로 브라우저가 묻게 한다
  useEffect(() => {
    const warn = (e: BeforeUnloadEvent) => answerDrafts.size > 0 && e.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [])

  if (inquiryId && !/^\d+$/.test(inquiryId)) return <NotFoundPage />
  const selected = inquiryId ? Number(inquiryId) : undefined
  const answeredOf = (id: number) => answered.find(({ inquiry }) => inquiry.inquiryId === id)
  const waiting = data?.filter((inquiry) => !answeredOf(inquiry.inquiryId)) ?? []
  const rows = [...waiting, ...answered.map(({ inquiry }) => inquiry)].sort((a, b) => b.inquiryId - a.inquiryId)

  return (
    <AdminSplit
      title="문의 관리"
      left={data && `답변할 문의 ${waiting.length}개`}
      detailLabel="문의 내용"
      selected={inquiryId}
      listTo={LIST}
      pick={rows.length > 0 ? '문의를 고르면 여기에 내용이 나옵니다.' : undefined}
      detailRef={detailRef}
      list={
        <>
          {error && <LoadError error={error} small />}
          {!data && !error && <p className="min-h-screen text-dim">불러오는 중…</p>}
          {data && rows.length === 0 && <p className="text-dim">답변할 문의가 없습니다.</p>}
          {rows.length > 0 && (
            <ul aria-label="문의" className="space-y-1.5">
              {rows.map((inquiry) => {
                const done = !!answeredOf(inquiry.inquiryId)
                return (
                  <AdminRow
                    key={inquiry.inquiryId}
                    to={`${LIST}/${inquiry.inquiryId}`}
                    rowKey={String(inquiry.inquiryId)}
                    selected={inquiry.inquiryId === selected}
                    title={inquiry.inquiryTitle}
                    status={done ? '답변 완료' : '미처리'}
                    done={done}
                  >
                    <InquiryInfo inquiry={inquiry} />
                  </AdminRow>
                )
              })}
            </ul>
          )}
        </>
      }
    >
      {selected !== undefined && (
        <InquiryDetail
          key={selected}
          inquiryId={selected}
          answered={answeredOf(selected)}
          onAnswered={(done) => {
            setAnswered((all) => [...all, done])
            focusDetail(detailRef, inquiryId!)
          }}
        />
      )}
    </AdminSplit>
  )
}

function InquiryInfo({ inquiry }: { inquiry: AdminInquiry }) {
  return (
    <>
      <span>{categoryLabel(inquiry.inquiryCategory)}</span>
      <span>{inquiry.memberEmail}</span>
      <span>{formatDateTime(inquiry.createdAt)}</span>
    </>
  )
}

function InquiryDetail({ inquiryId, answered, onAnswered }: { inquiryId: number; answered?: Answered; onAnswered: (answered: Answered) => void }) {
  const { data: inquiry, error } = useAdminInquiry(inquiryId)
  if (!inquiry) return error ? <LoadError error={error} small /> : <p className="text-dim">불러오는 중…</p>
  return (
    <>
      <header className="space-y-1.5">
        <h2 className="text-2xl font-semibold tracking-tight wrap-anywhere">{inquiry.inquiryTitle}</h2>
        <p className="flex flex-wrap gap-x-3.5 text-sm text-dim tabular-nums wrap-anywhere">
          <InquiryInfo inquiry={inquiry} />
        </p>
      </header>
      <p className="text-[17px] leading-[1.7] whitespace-pre-wrap wrap-anywhere">{inquiry.inquiryContent}</p>
      <div className="border-t pt-5">
        {answered?.mailSent === false ? (
          <Notice kind="error">답변은 등록했지만 문의자에게 메일을 보내지 못했습니다. 문의자에게 따로 알려 주세요.</Notice>
        ) : answered ? (
          <p role="status" className="font-semibold">
            답변을 이메일로 보냈습니다.
          </p>
        ) : inquiry.inquiryStatus === 0 ? (
          <AnswerForm inquiryId={inquiryId} onAnswered={(mailSent) => onAnswered({ inquiry, mailSent })} />
        ) : (
          <p className="font-semibold">이미 답변한 문의입니다.</p>
        )}
      </div>
    </>
  )
}

function AnswerForm({ inquiryId, onAnswered }: { inquiryId: number; onAnswered: (mailSent: boolean) => void }) {
  const [draft, setDraft] = useState<AnswerDraft>(() => answerDrafts.get(inquiryId) ?? { title: '', content: '' })
  const answer = useAnswerInquiry(inquiryId)
  const answering = useAnswering(inquiryId)

  const edit = (next: AnswerDraft) => {
    setDraft(next)
    if (next.title || next.content) answerDrafts.set(inquiryId, next)
    else answerDrafts.delete(inquiryId)
  }
  // 답을 기다리는 동안 다른 문의로 옮겨도 끝까지 이어 간다. 실패한 이유는 answer.error에 있다
  const send = async () => {
    try {
      const { mailSent } = await answer.mutateAsync({ processingTitle: draft.title.trim(), processingContent: draft.content })
      answerDrafts.delete(inquiryId)
      onAnswered(mailSent)
    } catch (e) {
      if (isAlreadyDone(e)) answerDrafts.delete(inquiryId)
    }
  }

  return (
    <form
      aria-label="답변"
      onSubmit={(e) => {
        e.preventDefault()
        send()
      }}
      className="space-y-3.5"
    >
      <div className="space-y-1">
        <LengthLabel id="answer-title" text="답변 제목" length={draft.title.length} />
        <input
          id="answer-title"
          required
          maxLength={MAX_LENGTH}
          autoComplete="off"
          disabled={answering}
          value={draft.title}
          onChange={(e) => edit({ ...draft, title: e.target.value })}
          className={`${inputClass} w-full bg-page`}
        />
      </div>
      <div className="space-y-1">
        <LengthLabel id="answer-content" text="답변 내용" length={draft.content.length} />
        <textarea
          id="answer-content"
          required
          maxLength={MAX_LENGTH}
          rows={6}
          disabled={answering}
          value={draft.content}
          onChange={(e) => edit({ ...draft, content: e.target.value })}
          className={`${inputClass} block w-full bg-page`}
        />
      </div>
      {answer.error && <Notice kind="error">{answer.error.message}</Notice>}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <span className="text-sm text-dim">문의한 사람의 이메일로 보냅니다.</span>
        <button type="submit" disabled={answering} className={buttonClass}>
          답변 보내기
        </button>
      </div>
    </form>
  )
}

/** 칸 이름과 쓴 글자 수 */
function LengthLabel({ id, text, length }: { id: string; text: string; length: number }) {
  return (
    <span className={`flex justify-between ${labelClass}`}>
      <label htmlFor={id}>{text}</label>
      <span className="tabular-nums">
        {length}/{MAX_LENGTH}자
      </span>
    </span>
  )
}
