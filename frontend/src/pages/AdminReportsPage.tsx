import { useRef, useState, type ReactNode } from 'react'
import { Link, Navigate, useNavigate, useParams, useSearchParams } from 'react-router'
import { formatDateTime, type WriteKind } from '../api/boards'
import { isAlreadyDone, type ApiError } from '../api/client'
import { REASON_NAMES, useAdminReports, useHandledReports, useResolveReport, useResolving, type HandledReport, type ReportedPost, type ReportResult } from '../api/reports'
import AdminSplit, { AdminRow } from '../components/AdminSplit'
import { focusDetail } from '../components/focusDetail'
import { chipClass, linkClass, Notice, outlineButtonClass, selectedChipClass, solidDangerButtonClass } from '../components/form'
import { LoadError } from '../components/Guide'
import { usePageParam } from '../components/pageParam'
import Pagination from '../components/Pagination'
import { DeleteButton } from '../components/WriteConfirm'
import NotFoundPage from './NotFoundPage'

const LIST = '/admin/reports'

const targetOf = (post: ReportedPost): { kind: WriteKind; id: number; what: '글' | '댓글' } =>
  post.commentId === null ? { kind: 'boards', id: post.boardId, what: '글' } : { kind: 'comments', id: post.commentId, what: '댓글' }
/** 주소의 뒷부분이자 목록에서 하나를 가리키는 값. 예: comments/12 */
const keyOf = (post: ReportedPost) => `${targetOf(post).kind}/${targetOf(post).id}`

/** 처리한 결과. gone이면 원래 글이 없다 */
type Outcome = { status: '지움' | '문제없음' | '처리됨'; message: string; gone: boolean }
type Handled = Outcome & { post: ReportedPost; page: number }

/** 처리한 뒤 새로 신고되면 다시 처리할 것으로 본다 */
const sameReports = (a: ReportedPost, b: ReportedPost) => keyOf(a) === keyOf(b) && a.lastReportedAt === b.lastReportedAt

const RESULT_NAMES: Record<ReportResult, Outcome['status']> = { DELETED: '지움', KEPT: '문제없음' }

const doneSearch = (page: number) => `?tab=done${page ? `&page=${page}` : ''}`

/**
 * 관리자: 신고된 글과 댓글 (/admin/reports, /admin/reports/boards/:id, /admin/reports/comments/:id, #267).
 * 처리한 신고는 ?tab=done&page= (#352)
 */
export default function AdminReportsPage() {
  const { kind, id } = useParams()
  const page = usePageParam()
  const done = useSearchParams()[0].get('tab') === 'done'
  const navigate = useNavigate()
  const open = useAdminReports(done ? 0 : page) // 처리 완료 탭에서도 미처리 수를 보여 준다
  const closed = useHandledReports(page, done)
  // 처리한 신고는 미처리 목록에서 빠지지만, 화면을 떠날 때까지 처리한 쪽에 줄을 남긴다
  const [handled, setHandled] = useState<Handled[]>([])
  const detailRef = useRef<HTMLElement>(null)

  if (kind && !(/^(boards|comments)$/.test(kind) && /^\d+$/.test(id ?? ''))) return <NotFoundPage />
  const selected = kind && `${kind}/${id}`
  const searchOf = (to: number) => (done ? doneSearch(to) : to ? `?page=${to}` : '')
  const search = searchOf(page)

  const { data, error, isPlaceholderData } = done ? closed : open
  const waiting = open.data?.content.filter((post) => !handled.some((h) => sameReports(h.post, post))) ?? []
  const left = open.data && open.data.totalElements - (open.data.content.length - waiting.length)
  const kept = handled.filter((h) => h.page === open.data?.number && !waiting.some((post) => keyOf(post) === keyOf(h.post)))
  const rows: { post: ReportedPost; outcome?: Outcome; closed?: HandledReport }[] = done
    ? (closed.data?.content ?? []).map((report) => ({ post: report.post, closed: report }))
    : [...waiting.map((post) => ({ post })), ...kept.map((h) => ({ post: h.post, outcome: h }))].sort((a, b) =>
        b.post.lastReportedAt.localeCompare(a.post.lastReportedAt),
      )
  const current = rows.find(({ post }) => keyOf(post) === selected)
  // 보던 신고의 바로 아래 줄. 끝이면 맨 위로 돌아간다
  const next = current && (waiting.find((post) => post.lastReportedAt < current.post.lastReportedAt) ?? waiting[0])

  return (
    <AdminSplit
      title="신고 관리"
      tabs={
        <nav aria-label="처리 상태" className="flex gap-2">
          {/* 현재 탭을 다시 누르면 고른 신고를 닫고 첫 쪽으로 간다 */}
          <Link to={LIST} aria-current={done ? undefined : 'page'} className={done ? chipClass : selectedChipClass}>
            미처리{left !== undefined && ` ${left}`}
          </Link>
          <Link to={LIST + doneSearch(0)} aria-current={done ? 'page' : undefined} className={done ? selectedChipClass : chipClass}>
            처리 완료
          </Link>
        </nav>
      }
      detailLabel="신고 내용"
      selected={selected}
      listTo={LIST + search}
      pick={rows.length > 0 ? '글이나 댓글을 고르면 여기에 신고 내용이 나옵니다.' : undefined}
      detailRef={detailRef}
      list={
        <div className="space-y-6">
          {error && <LoadError error={error} small />}
          {!data && !error && <p className="min-h-screen text-dim">불러오는 중…</p>}
          {/* 다른 곳에서 처리했거나 지운 글이 완전히 없어져 쪽이 줄었으면 남은 마지막 쪽으로 */}
          {data && !isPlaceholderData && rows.length === 0 && data.number > 0 && (
            <Navigate to={{ search: searchOf(Math.max(data.totalPages - 1, 0)) }} replace />
          )}
          {data && rows.length === 0 && <p className="text-dim">{done ? '처리한 신고가 없습니다.' : '확인할 신고가 없습니다.'}</p>}
          {rows.length > 0 && (
            <ul aria-label={done ? '처리한 신고' : '신고'} className="space-y-1.5">
              {rows.map(({ post, outcome, closed }) => (
                <AdminRow
                  key={keyOf(post)}
                  to={`${LIST}/${keyOf(post)}${search}`}
                  rowKey={keyOf(post)}
                  selected={keyOf(post) === selected}
                  title={post.boardTitle}
                  status={closed ? RESULT_NAMES[closed.result] : (outcome?.status ?? `신고 ${post.reportCount}건`)}
                  done={!!(closed ?? outcome)}
                >
                  <span>{targetOf(post).what}</span>
                  <span>{REASON_NAMES[post.reasons[0].reason]}</span>
                  <span>{formatDateTime(post.lastReportedAt)}</span>
                </AdminRow>
              ))}
            </ul>
          )}
          {data && (
            <Pagination
              // 이 쪽의 신고를 모두 처리하면 서버의 쪽 수가 줄어든다. 처리한 줄을 보는 동안에는 앞쪽으로 가는 번호를 남긴다
              page={{ ...data, totalPages: Math.max(data.totalPages, data.number + 1) }}
              onChange={(to) => {
                navigate(LIST + searchOf(to))
                window.scrollTo(0, 0)
              }}
            />
          )}
        </div>
      }
    >
      {current ? (
        <ReportDetail key={selected} post={current.post} boardGone={current.closed?.boardDeleted ?? (current.outcome?.gone === true && current.post.commentId === null)}>
          {current.closed ? (
            <ClosedResult report={current.closed} />
          ) : current.outcome ? (
            <div className="flex flex-wrap items-center justify-between gap-3">
              <p role="status" className="font-semibold">
                {current.outcome.message}
              </p>
              {next ? (
                <Link to={`${LIST}/${keyOf(next)}${search}`} state={{ keepScroll: true }} className={outlineButtonClass}>
                  다음 신고 보기
                </Link>
              ) : left ? (
                // 이 쪽은 끝났지만 다른 쪽에 남아 있다
                <Link to={LIST} className={outlineButtonClass}>
                  남은 신고 보기
                </Link>
              ) : (
                <p className="text-sm text-dim">확인할 신고를 모두 처리했습니다.</p>
              )}
            </div>
          ) : (
            <ReportActions
              post={current.post}
              onHandled={(outcome) => {
                const saved = { ...outcome, post: current.post, page: open.data!.number }
                setHandled((all) => [...all.filter((h) => keyOf(h.post) !== keyOf(saved.post)), saved])
                focusDetail(detailRef, keyOf(current.post))
              }}
            />
          )}
        </ReportDetail>
      ) : (
        !error && (
          <p className="text-dim">
            {!data || isPlaceholderData ? '불러오는 중…' : done ? '이 쪽에 없는 신고입니다.' : '이미 처리했거나 이 쪽에 없는 신고입니다.'}
          </p>
        )
      )}
    </AdminSplit>
  )
}
/** boardGone이면 원래 글이 지워져 볼 수 없다. children은 처리하는 버튼이나 처리한 결과 */
function ReportDetail({ post, boardGone, children }: { post: ReportedPost; boardGone: boolean; children: ReactNode }) {
  const { what } = targetOf(post)
  return (
    <>
      <header className="space-y-1.5">
        <h2 className="text-2xl font-semibold tracking-tight wrap-anywhere">{post.boardTitle}</h2>
        <p className="flex flex-wrap gap-x-3.5 text-sm text-dim">
          <span>신고된 {what}</span>
          <span className="wrap-anywhere">
            쓴 사람 {post.nickname}
            {post.guest && ' (비회원)'}
          </span>
          {!boardGone && (
            <a href={`/boards/${post.boardId}`} target="_blank" rel="noreferrer" className={`text-ink ${linkClass}`}>
              원래 글 보기
              <span className="sr-only"> (새 탭)</span>
            </a>
          )}
        </p>
      </header>
      {/* 신고된 글은 텍스트로만 그린다 (HTML로 해석하지 않음) */}
      <div className="space-y-2">
        <p className="rounded-lg bg-page px-4.5 py-4 leading-[1.7] whitespace-pre-wrap wrap-anywhere">{post.content}</p>
        {post.imageCount > 0 && (
          <p className="text-sm">
            사진 {post.imageCount}장{!boardGone && '이 붙어 있습니다. 원래 글에서 볼 수 있습니다.'}
          </p>
        )}
        {post.editedAfterReport && <p className="text-sm font-semibold">신고된 뒤에 고친 {post.type === 'COMMENT' ? '댓글' : '글'}입니다.</p>}
      </div>
      <section aria-labelledby="report-reasons">
        <h3 id="report-reasons" className="pb-2.5 font-semibold">
          신고 {post.reportCount}건
        </h3>
        <dl className="divide-y border-y">
          {post.reasons.map(({ reason, count }) => {
            const details = post.details.filter((detail) => detail.reason === reason)
            return (
              <div key={reason} className="flex flex-wrap gap-x-5 gap-y-0.5 py-3">
                <dt className="w-35 font-semibold">
                  {REASON_NAMES[reason]} {count}건
                </dt>
                <dd className="min-w-0 flex-[1_1_200px] space-y-2 text-dim">
                  {details.length === 0 && '남긴 내용 없음'}
                  {details.map((detail, i) => (
                    <p key={i} className="whitespace-pre-wrap wrap-anywhere">
                      {detail.text}
                    </p>
                  ))}
                </dd>
              </div>
            )
          })}
        </dl>
      </section>
      {children}
    </>
  )
}

/** 처리 완료 탭의 결과와 때. 누가 지웠는지는 모르므로 "지워졌습니다"라고만 적는다 (ADR 0027) */
function ClosedResult({ report: { post, result, handledAt, deleted, boardDeleted } }: { report: HandledReport }) {
  const gone = deleted ? `${targetOf(post).what}이 지워졌습니다.` : boardDeleted && '글이 지워져 댓글도 함께 보이지 않습니다.'
  return (
    <div>
      <p className="font-semibold">{result === 'KEPT' ? `문제없음으로 처리했습니다.${gone ? ` 그 뒤에 ${gone}` : ''}` : gone}</p>
      <p className="text-sm text-dim tabular-nums">{formatDateTime(handledAt)}에 처리</p>
    </div>
  )
}

function ReportActions({ post, onHandled }: { post: ReportedPost; onHandled: (outcome: Outcome) => void }) {
  const { kind, id, what } = targetOf(post)
  const resolve = useResolveReport(kind, id)
  const resolving = useResolving(kind, id)
  const deleted = useRef<Outcome>(null)
  const [error, setError] = useState<string>()
  // 메일은 처리한 뒤에 따로 보내므로 갔는지는 모른다 (ADR 0027)
  const mail = post.recipientCount > 0 ? `결과를 ${post.recipientCount}명에게 메일로 알립니다.` : ''

  /** 그사이 지워졌거나 다른 창에서 처리했어도 끝난 신고로 본다 */
  const settle = async (result: ReportResult): Promise<Outcome> => {
    try {
      await resolve.mutateAsync(result)
    } catch (e) {
      if (!isAlreadyDone(e)) throw e
      const gone = (e as ApiError).status === 404
      return { status: '처리됨', gone, message: gone ? `그사이 지워진 ${what}입니다.` : '다른 창에서 이미 처리한 신고입니다.' }
    }
    return result === 'DELETED'
      ? { status: '지움', gone: true, message: `${what}을 지웠습니다. ${mail}` }
      : { status: '문제없음', gone: false, message: `문제없음으로 처리했습니다. ${mail}` }
  }
  const keep = async () => {
    setError(undefined)
    try {
      onHandled(await settle('KEPT'))
    } catch (e) {
      setError((e as Error).message)
    }
  }

  return (
    <div className="space-y-3">
      {error && <Notice kind="error">{error}</Notice>}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <span className="text-sm text-dim">{mail || '결과를 받을 이메일을 남긴 사람이 없습니다.'}</span>
        <span className="flex gap-2.5">
          <button type="button" disabled={resolving} className={outlineButtonClass} onClick={keep}>
            문제없음
          </button>
          <DeleteButton
            kind={kind}
            id={id}
            what={what}
            label={`${what} 지우기`}
            className={solidDangerButtonClass}
            disabled={resolving}
            ask={null}
            remove={async () => {
              deleted.current = await settle('DELETED')
            }}
            onRemoved={() => onHandled(deleted.current!)}
            onGone={() => {}} // settle이 지워진 것도 끝난 신고로 바꾼다
          />
        </span>
      </div>
    </div>
  )
}
