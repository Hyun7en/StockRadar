import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { formatDateTime } from '../api/boards'
import { categoryLabel, useAdminInquiries, useAdminInquiry, useAnswerInquiry } from '../api/inquiries'
import { buttonClass, Field, Notice } from '../components/form'
import NotFoundPage from './NotFoundPage'

/** 관리자: 답변하지 않은 문의 목록 (/admin/inquiries) */
export function AdminInquiryListPage() {
  const { data, isPending, error } = useAdminInquiries()

  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-bold">문의 관리</h1>
      {isPending && <p className="text-gray-500">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {data &&
        (data.length === 0 ? (
          <p className="text-gray-600">답변할 문의가 없습니다.</p>
        ) : (
          <table className="w-full border-collapse bg-white text-sm">
            <thead className="border-b bg-gray-100 text-left">
              <tr>
                <th className="p-2">번호</th>
                <th className="p-2">분류</th>
                <th className="p-2">제목</th>
                <th className="p-2">문의자</th>
                <th className="p-2">접수일</th>
              </tr>
            </thead>
            <tbody>
              {data.map((inquiry) => (
                <tr key={inquiry.inquiryId} className="border-b last:border-0">
                  <td className="p-2">{inquiry.inquiryId}</td>
                  <td className="p-2">{categoryLabel(inquiry.inquiryCategory)}</td>
                  <td className="p-2">
                    <Link to={`/admin/inquiries/${inquiry.inquiryId}`} className="hover:text-blue-600 hover:underline">
                      {inquiry.inquiryTitle}
                    </Link>
                  </td>
                  <td className="p-2">{inquiry.memberEmail}</td>
                  <td className="p-2 text-gray-500">{formatDateTime(inquiry.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        ))}
    </section>
  )
}

/** 관리자: 문의 상세와 답변 (/admin/inquiries/:inquiryId) */
export function AdminInquiryDetailPage() {
  const { inquiryId } = useParams()
  if (!inquiryId || !/^\d+$/.test(inquiryId)) return <NotFoundPage />
  return <AdminInquiryDetail inquiryId={Number(inquiryId)} />
}

function AdminInquiryDetail({ inquiryId }: { inquiryId: number }) {
  const { data: inquiry, isPending, error } = useAdminInquiry(inquiryId)
  // 답변하면 폼이 사라지므로 결과(메일 발송 여부)는 여기서 들고 있는다 (#110)
  const answer = useAnswerInquiry(inquiryId)

  return (
    <section className="space-y-6">
      <Link to="/admin/inquiries" className="text-sm text-blue-600 hover:underline">
        ← 문의 목록
      </Link>
      {isPending && <p className="text-gray-500">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {inquiry && (
        <>
          <header className="space-y-2 border-b pb-4">
            <h1 className="text-2xl font-bold">{inquiry.inquiryTitle}</h1>
            <p className="text-sm text-gray-500">
              {categoryLabel(inquiry.inquiryCategory)} · {inquiry.memberEmail} · {formatDateTime(inquiry.createdAt)} ·{' '}
              {inquiry.inquiryStatus === 0 ? '미처리' : '답변 완료'}
            </p>
          </header>
          <p className="whitespace-pre-wrap break-words">{inquiry.inquiryContent}</p>
          {inquiry.inquiryStatus === 0 ? (
            <AnswerForm answer={answer} />
          ) : answer.data?.mailSent === false ? (
            <Notice kind="error">답변은 등록했지만 문의자에게 메일을 보내지 못했습니다. 문의자에게 따로 알려 주세요.</Notice>
          ) : (
            <Notice kind="success">답변한 문의입니다. 답변은 문의자 이메일로 보냈습니다.</Notice>
          )}
        </>
      )}
    </section>
  )
}

function AnswerForm({ answer }: { answer: ReturnType<typeof useAnswerInquiry> }) {
  const [title, setTitle] = useState('')
  const [content, setContent] = useState('')

  return (
    <form
      aria-label="답변"
      onSubmit={(e) => {
        e.preventDefault()
        answer.mutate({ processingTitle: title.trim(), processingContent: content })
      }}
      className="space-y-4 rounded border bg-white p-4"
    >
      <h2 className="font-semibold">답변 (문의자 이메일로 보냅니다)</h2>
      <Field label="답변 제목" required maxLength={255} value={title} onChange={(e) => setTitle(e.target.value)} />
      <label className="block space-y-1">
        <span className="text-sm font-medium">답변 내용</span>
        <textarea
          required
          maxLength={255}
          rows={6}
          value={content}
          onChange={(e) => setContent(e.target.value)}
          className="w-full rounded border px-3 py-2"
        />
      </label>
      {answer.error && <Notice kind="error">{answer.error.message}</Notice>}
      <button type="submit" disabled={answer.isPending} className={buttonClass}>
        답변 보내기
      </button>
    </form>
  )
}
