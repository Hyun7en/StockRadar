import { useEffect, useRef, useState } from 'react'
import { Link, Navigate, useNavigate, useParams, useSearchParams } from 'react-router'
import { answerDrafts, type AnswerDraft } from '../answerDrafts'
import { formatDateTime } from '../api/boards'
import { isAlreadyDone } from '../api/client'
import {
  categoryLabel,
  useAdminInquiries,
  useAdminInquiry,
  useAnsweredInquiries,
  useAnswering,
  useAnswerInquiry,
  useInquiryCounts,
  useResendAnswerMail,
  type AdminInquiry,
  type InquiryAnswer,
} from '../api/inquiries'
import AdminSplit, { AdminRow } from '../components/AdminSplit'
import { focusDetail } from '../components/focusDetail'
import { buttonClass, chipClass, inputClass, labelClass, Notice, outlineButtonClass, selectedChipClass } from '../components/form'
import { LoadError } from '../components/Guide'
import { usePageParam } from '../components/pageParam'
import Pagination from '../components/Pagination'
import NotFoundPage from './NotFoundPage'

const LIST = '/admin/inquiries'
/** 서버의 답변 제목과 내용 한도 (CustomerInquiryProcessingRequestDto) */
const MAX_LENGTH = 255

/** 관리자: 문의와 답변 (/admin/inquiries, /admin/inquiries/:inquiryId). 처리한 문의는 ?tab=done&page= (#336) */
export default function AdminInquiriesPage() {
  const { inquiryId } = useParams()
  const valid = !inquiryId || /^\d+$/.test(inquiryId)
  const selected = inquiryId && valid ? Number(inquiryId) : undefined
  const { data: inquiry, error: inquiryError } = useAdminInquiry(selected)
  // 답변한 문의는 미처리 목록에서 빠지지만, 화면을 떠날 때까지 줄을 남긴다
  const [answered, setAnswered] = useState<AdminInquiry[]>([])
  // 여기서 답변을 보낸 문의는 처리한 뒤에도 미처리 탭에서 보던 그대로 둔다
  const [sent, setSent] = useState<number[]>([])
  const sentHere = selected !== undefined && sent.includes(selected)
  const page = usePageParam()
  const navigate = useNavigate()
  const tabParam = useSearchParams()[0].get('tab')
  // 탭이 없는 주소로 처리한 문의를 열어도 처리 완료 탭을 보여 준다
  const done = tabParam === 'done' || (inquiry?.inquiryStatus === 1 && !sentHere)
  const { data: counts } = useInquiryCounts()
  const open = useAdminInquiries(!done)
  const closed = useAnsweredInquiries(page, done)
  const detailRef = useRef<HTMLElement>(null)

  // 화면을 옮겨도 쓰던 답변은 남지만, 새로고침하거나 탭을 닫으면 사라지므로 브라우저가 묻게 한다
  useEffect(() => {
    const warn = (e: BeforeUnloadEvent) => answerDrafts.size > 0 && e.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [])

  if (!valid) return <NotFoundPage />

  const isAnswered = ({ inquiryId: id }: AdminInquiry) => answered.some((a) => a.inquiryId === id)
  const waiting = open.data?.filter((i) => !isAnswered(i)).sort((a, b) => b.inquiryId - a.inquiryId)
  const { data, error } = done ? closed : open
  const rows = done ? (closed.data?.content ?? []) : [...(waiting ?? []), ...answered].sort((a, b) => b.inquiryId - a.inquiryId)
  const search = done ? doneSearch(page) : ''
  // 보던 문의의 바로 아래 줄. 끝이면 맨 위로 돌아간다
  const others = waiting?.filter((i) => i.inquiryId !== selected)
  const next = others?.find((i) => i.inquiryId < selected!) ?? others?.[0]

  return (
    <AdminSplit
      title="문의 관리"
      tabs={
        <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
          <nav aria-label="처리 상태" className="flex gap-2">
            {/* 현재 탭을 다시 누르면 고른 문의를 닫고 첫 쪽으로 간다 */}
            <Link to={LIST} aria-current={done ? undefined : 'page'} className={done ? chipClass : selectedChipClass}>
              미처리{counts && ` ${counts.waiting}`}
            </Link>
            <Link to={LIST + doneSearch(0)} aria-current={done ? 'page' : undefined} className={done ? selectedChipClass : chipClass}>
              처리 완료
            </Link>
          </nav>
          {!!counts?.mailFailed && <p className="text-sm font-semibold text-danger tabular-nums">메일 못 보냄 {counts.mailFailed}</p>}
        </div>
      }
      detailLabel="문의 내용"
      selected={inquiryId}
      listTo={LIST + search}
      pick={rows.length > 0 ? '문의를 고르면 여기에 내용이 나옵니다.' : undefined}
      detailRef={detailRef}
      list={
        <div className="space-y-6">
          {error && <LoadError error={error} small />}
          {!data && !error && <p className="min-h-screen text-dim">불러오는 중…</p>}
          {/* 문의자가 탈퇴해 쪽이 줄었으면 남은 마지막 쪽으로 */}
          {done && closed.data && !closed.isPlaceholderData && rows.length === 0 && closed.data.number > 0 && (
            <Navigate to={{ search: doneSearch(Math.max(closed.data.totalPages - 1, 0)) }} replace />
          )}
          {data && rows.length === 0 && <p className="text-dim">{done ? '처리한 문의가 없습니다.' : '답변할 문의가 없습니다.'}</p>}
          {rows.length > 0 && (
            <ul aria-label={done ? '처리한 문의' : '문의'} className="space-y-1.5">
              {rows.map((row) => {
                const failed = row.answer?.mailStatus === 'FAILED'
                const finished = done || isAnswered(row)
                return (
                  <AdminRow
                    key={row.inquiryId}
                    to={`${LIST}/${row.inquiryId}${search}`}
                    rowKey={String(row.inquiryId)}
                    selected={row.inquiryId === selected}
                    title={row.inquiryTitle}
                    status={failed ? '메일 못 보냄' : finished ? '답변 완료' : '미처리'}
                    done={finished}
                    failed={failed}
                  >
                    <InquiryInfo inquiry={row} />
                  </AdminRow>
                )
              })}
            </ul>
          )}
          {done && closed.data && (
            <Pagination
              page={closed.data}
              onChange={(to) => {
                navigate(LIST + doneSearch(to))
                window.scrollTo(0, 0)
              }}
            />
          )}
        </div>
      }
    >
      {inquiry ? (
        <div key={selected} className="space-y-5">
          <header className="space-y-1.5">
            <h2 className="text-2xl font-semibold tracking-tight wrap-anywhere">{inquiry.inquiryTitle}</h2>
            <p className="flex flex-wrap gap-x-3.5 text-sm text-dim tabular-nums wrap-anywhere">
              <InquiryInfo inquiry={inquiry} />
            </p>
          </header>
          <p className="text-[17px] leading-[1.7] whitespace-pre-wrap wrap-anywhere">{inquiry.inquiryContent}</p>
          <div className="space-y-5 border-t pt-5">
            {inquiry.inquiryStatus === 0 ? (
              <AnswerForm
                inquiryId={inquiry.inquiryId}
                onSend={() => setSent((all) => [...all, inquiry.inquiryId])}
                onAnswered={(saved) => {
                  setAnswered((all) => [...all, saved])
                  focusDetail(detailRef, inquiryId!)
                }}
              />
            ) : (
              <>
                {sentHere && (
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <p role="status" className="font-semibold">
                      {isAnswered(inquiry) ? '답변을 등록했습니다.' : '이미 답변한 문의입니다. 방금 쓴 답변은 보내지 않았습니다.'}
                    </p>
                    {next ? (
                      <Link to={`${LIST}/${next.inquiryId}`} state={{ keepScroll: true }} className={outlineButtonClass}>
                        다음 문의 보기
                      </Link>
                    ) : (
                      others && <p className="text-sm text-dim">답변할 문의를 모두 처리했습니다.</p>
                    )}
                  </div>
                )}
                {inquiry.answer && (
                  <SentAnswer inquiryId={inquiry.inquiryId} answer={inquiry.answer} onResent={() => focusDetail(detailRef, inquiryId!)} />
                )}
              </>
            )}
          </div>
        </div>
      ) : inquiryError ? (
        <LoadError error={inquiryError} small />
      ) : (
        <p className="text-dim">불러오는 중…</p>
      )}
    </AdminSplit>
  )
}

const doneSearch = (page: number) => `?tab=done${page ? `&page=${page}` : ''}`

function InquiryInfo({ inquiry }: { inquiry: AdminInquiry }) {
  return (
    <>
      <span>{categoryLabel(inquiry.inquiryCategory)}</span>
      <span>{inquiry.memberEmail}</span>
      <span>{formatDateTime(inquiry.createdAt)}</span>
    </>
  )
}

/** 보낸 답변과 메일이 갔는지. 전에 보낸 답변(mailStatus가 null)은 갔는지 몰라 아무 말도 하지 않는다 */
function SentAnswer({ inquiryId, answer, onResent }: { inquiryId: number; answer: InquiryAnswer; onResent: () => void }) {
  const resend = useResendAnswerMail(inquiryId)
  return (
    <section aria-labelledby="sent-answer" className="space-y-3">
      <h3 id="sent-answer" className="font-semibold">
        보낸 답변
      </h3>
      <div className="space-y-1">
        <p className="font-semibold wrap-anywhere">{answer.title}</p>
        <p className="leading-[1.7] whitespace-pre-wrap wrap-anywhere">{answer.content}</p>
      </div>
      <p className="text-sm text-dim tabular-nums">{formatDateTime(answer.answeredAt)}에 답변</p>
      <div role="status" className="text-sm">
        {answer.mailStatus === 'SENDING' && <p className="text-dim">메일을 보내는 중…</p>}
        {answer.mailStatus === 'SENT' && <p className="text-dim">문의한 사람에게 메일을 보냈습니다.</p>}
        {answer.mailStatus === 'FAILED' && (
          <p>
            <span className="font-semibold text-danger">메일 못 보냄</span> <span className="text-dim">답변이 문의한 사람에게 가지 않았습니다.</span>
          </p>
        )}
      </div>
      {resend.error && <Notice kind="error">{resend.error.message}</Notice>}
      {answer.mailStatus === 'FAILED' && (
        <button
          type="button"
          disabled={resend.isPending}
          className={`${outlineButtonClass} min-w-36`}
          onClick={() => resend.mutate(undefined, { onSuccess: onResent })}
        >
          {resend.isPending ? '보내는 중…' : '메일 다시 보내기'}
        </button>
      )}
    </section>
  )
}

function AnswerForm({ inquiryId, onSend, onAnswered }: { inquiryId: number; onSend: () => void; onAnswered: (saved: AdminInquiry) => void }) {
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
    onSend()
    try {
      const saved = await answer.mutateAsync({ processingTitle: draft.title.trim(), processingContent: draft.content })
      answerDrafts.delete(inquiryId)
      onAnswered(saved)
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
        <button type="submit" disabled={answering} className={`${buttonClass} min-w-32`}>
          {answering ? '보내는 중…' : '답변 보내기'}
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
