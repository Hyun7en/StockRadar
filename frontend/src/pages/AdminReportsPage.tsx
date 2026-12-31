import { useRef, useState } from 'react'
import { Navigate, useNavigate, useParams } from 'react-router'
import { formatDateTime, type WriteKind } from '../api/boards'
import { isAlreadyDone, type ApiError } from '../api/client'
import { REASON_NAMES, useAdminReports, useResolveReport, useResolving, type ReportedPost, type ReportResult } from '../api/reports'
import AdminSplit, { AdminRow } from '../components/AdminSplit'
import { focusDetail } from '../components/focusDetail'
import { linkClass, Notice, outlineButtonClass, solidDangerButtonClass } from '../components/form'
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

/** 관리자: 신고된 글과 댓글 (/admin/reports, /admin/reports/boards/:id, /admin/reports/comments/:id, #267) */
export default function AdminReportsPage() {
  const { kind, id } = useParams()
  const page = usePageParam()
  const navigate = useNavigate()
  const { data, error, isPlaceholderData } = useAdminReports(page)
  // 처리한 신고는 서버 목록에서 빠지지만, 화면을 떠날 때까지 처리한 쪽에 줄을 남긴다
  const [handled, setHandled] = useState<Handled[]>([])
  const detailRef = useRef<HTMLElement>(null)

  if (kind && !(/^(boards|comments)$/.test(kind) && /^\d+$/.test(id ?? ''))) return <NotFoundPage />
  const selected = kind && `${kind}/${id}`
  const search = page ? `?page=${page}` : ''

  const open = data?.content.filter((post) => !handled.some((h) => sameReports(h.post, post))) ?? []
  const done = handled.filter((h) => h.page === data?.number && !open.some((post) => keyOf(post) === keyOf(h.post)))
  const rows: { post: ReportedPost; outcome?: Outcome }[] = [...open.map((post) => ({ post })), ...done.map((h) => ({ post: h.post, outcome: h }))].sort(
    (a, b) => b.post.lastReportedAt.localeCompare(a.post.lastReportedAt),
  )
  const current = rows.find(({ post }) => keyOf(post) === selected)
  const left = data && data.totalElements - (data.content.length - open.length)

  return (
    <AdminSplit
      title="신고 관리"
      left={left === undefined ? undefined : `확인할 글과 댓글 ${left}개`}
      detailLabel="신고 내용"
      selected={selected}
      listTo={LIST + search}
      pick={rows.length > 0 ? '글이나 댓글을 고르면 여기에 신고 내용이 나옵니다.' : undefined}
      detailRef={detailRef}
      list={
        <div className="space-y-6">
          {error && <LoadError error={error} small />}
          {!data && !error && <p className="min-h-screen text-dim">불러오는 중…</p>}
          {/* 다른 곳에서 처리해 쪽이 줄었으면 남은 마지막 쪽으로 */}
          {data && !isPlaceholderData && rows.length === 0 && data.number > 0 && (
            <Navigate to={{ search: data.totalPages > 1 ? `?page=${data.totalPages - 1}` : '' }} replace />
          )}
          {data && rows.length === 0 && <p className="text-dim">확인할 신고가 없습니다.</p>}
          {rows.length > 0 && (
            <ul aria-label="신고" className="space-y-1.5">
              {rows.map(({ post, outcome }) => (
                <AdminRow
                  key={keyOf(post)}
                  to={`${LIST}/${keyOf(post)}${search}`}
                  rowKey={keyOf(post)}
                  selected={keyOf(post) === selected}
                  title={post.boardTitle}
                  status={outcome?.status ?? `신고 ${post.reportCount}건`}
                  done={!!outcome}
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
              onChange={(next) => {
                navigate(LIST + (next ? `?page=${next}` : ''))
                window.scrollTo(0, 0)
              }}
            />
          )}
        </div>
      }
    >
      {current ? (
        <ReportDetail
          key={selected}
          {...current}
          onHandled={(outcome) => {
            const next = { ...outcome, post: current.post, page: data!.number }
            setHandled((all) => [...all.filter((h) => keyOf(h.post) !== keyOf(next.post)), next])
            focusDetail(detailRef, keyOf(current.post))
          }}
        />
      ) : (
        !error && <p className="text-dim">{data && !isPlaceholderData ? '이미 처리했거나 이 쪽에 없는 신고입니다.' : '불러오는 중…'}</p>
      )}
    </AdminSplit>
  )
}

function ReportDetail({ post, outcome, onHandled }: { post: ReportedPost; outcome?: Outcome; onHandled: (outcome: Outcome) => void }) {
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
          {!(outcome?.gone && what === '글') && (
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
            사진 {post.imageCount}장{!outcome?.gone && '이 붙어 있습니다. 원래 글에서 볼 수 있습니다.'}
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
      {outcome ? (
        <p role="status" className="font-semibold">
          {outcome.message}
        </p>
      ) : (
        <ReportActions post={post} onHandled={onHandled} />
      )}
    </>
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
